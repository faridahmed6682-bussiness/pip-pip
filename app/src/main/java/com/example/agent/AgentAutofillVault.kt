package com.example.agent

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Domain-scoped protected entry whose raw value is stored AES-GCM encrypted on-device
 * and NEVER sent to any LLM. The AI only sees `{{VAULT:<key>}}` when the active page
 * matches one of [allowedDomains], and the browser resolves the token locally at type time.
 */
data class ProtectedVaultEntry(
    val id: String = java.util.UUID.randomUUID().toString(),
    val key: String, // e.g. "nid", "passport", "tin"
    val label: String, // e.g. "National ID (NID)"
    val value: String, // encrypted at rest, never sent to LLM
    val allowedDomains: List<String> = emptyList(),
    val enabled: Boolean = true
) {
    val placeholder: String
        get() = "{{VAULT:${key.trim().lowercase()}}}"

    fun maskedValue(): String {
        val clean = value.trim()
        if (clean.isEmpty()) return "Empty"
        if (clean.length <= 4) return "••••"
        return "••••${clean.takeLast(4)}"
    }
}

/**
 * Non-sensitive user profile fields + optional domain-scoped protected vault entries.
 *
 * Security rule: NEVER stores passwords, OTPs, PINs, or payment cards.
 * Protected vault values (e.g. NID/Passport/TIN) are strictly domain-scoped and replaced
 * with `{{VAULT:...}}` placeholders so LLMs never see the raw secret.
 */
data class AutofillProfile(
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val address: String = "",
    val city: String = "",
    val postalCode: String = "",
    val country: String = "",
    val education: String = "",
    val skills: String = "",
    val portfolioUrl: String = "",
    val bio: String = "",
    val shareWithAgent: Boolean = true,
    val vaultEntries: List<ProtectedVaultEntry> = emptyList()
) {
    fun filledFieldCount(): Int = listOf(
        fullName, email, phone, address, city, postalCode,
        country, education, skills, portfolioUrl, bio
    ).count { it.isNotBlank() } + vaultEntries.count { it.enabled && it.key.isNotBlank() && it.value.isNotBlank() }

    fun hasAnyData(): Boolean = filledFieldCount() > 0
}

/**
 * Pure Kotlin logic (unit-tested without Android framework) for:
 *  - Sanitizing non-sensitive autofill hints
 *  - Domain-scoped `{{VAULT:...}}` placeholder exposure, local resolution, and secret redaction
 */
object AgentAutofillLogic {

    private val CONTROL_CHARS_RE = Regex("[\\u0000-\\u001F\\u007F]")
    private val VAULT_TOKEN_RE = Regex("""\{\{\s*VAULT\s*:\s*([a-zA-Z0-9_-]{1,32})\s*\}\}""")
    private val VAULT_KEY_SANITIZE_RE = Regex("""[^a-z0-9_-]""")
    private val FILLABLE_INPUT_TYPES = setOf(
        "", "text", "email", "tel", "url", "search", "number", "date", "month", "datetime-local"
    )

    fun sanitizeField(raw: String, maxLen: Int = 120): String {
        return raw
            .replace(CONTROL_CHARS_RE, " ")
            .replace("</untrusted_page_content", "")
            .replace("<untrusted_page_content", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLen)
    }

    fun normalizeVaultKey(raw: String): String {
        return raw
            .trim()
            .lowercase()
            .replace(Regex("""\s+"""), "_")
            .replace(VAULT_KEY_SANITIZE_RE, "")
            .take(28)
    }

    fun normalizeDomainList(rawDomains: String): List<String> {
        return rawDomains
            .split(',', ';', ' ', '\n')
            .map { normalizeDomain(it) }
            .filter { it.isNotBlank() && it.contains('.') }
            .distinct()
            .take(12)
    }

    fun normalizeDomain(raw: String): String {
        val trimmed = raw.trim().lowercase()
        if (trimmed.isEmpty()) return ""
        val host = if (trimmed.contains("://")) {
            runCatching { URI(trimmed).host.orEmpty() }.getOrDefault("")
        } else {
            trimmed.substringBefore('/').substringBefore(':').trim()
        }
        return host.removePrefix("www.").removePrefix(".")
    }

    fun sanitizeVaultEntry(entry: ProtectedVaultEntry): ProtectedVaultEntry {
        val key = normalizeVaultKey(entry.key)
        val label = sanitizeField(entry.label, 64).ifBlank { key.uppercase() }
        val value = entry.value.replace(CONTROL_CHARS_RE, "").trim().take(160)
        val domains = entry.allowedDomains
            .map { normalizeDomain(it) }
            .filter { it.isNotBlank() && it.contains('.') }
            .distinct()
            .take(12)
        return entry.copy(
            key = key,
            label = label,
            value = value,
            allowedDomains = domains
        )
    }

    fun sanitizeProfile(profile: AutofillProfile): AutofillProfile {
        return AutofillProfile(
            fullName = sanitizeField(profile.fullName, 80),
            email = sanitizeField(profile.email, 100),
            phone = sanitizeField(profile.phone, 32),
            address = sanitizeField(profile.address, 140),
            city = sanitizeField(profile.city, 60),
            postalCode = sanitizeField(profile.postalCode, 24),
            country = sanitizeField(profile.country, 60),
            education = sanitizeField(profile.education, 140),
            skills = sanitizeField(profile.skills, 180),
            portfolioUrl = sanitizeField(profile.portfolioUrl, 160),
            bio = sanitizeField(profile.bio, 240),
            shareWithAgent = profile.shareWithAgent,
            vaultEntries = profile.vaultEntries
                .map { sanitizeVaultEntry(it) }
                .filter { it.key.isNotBlank() && it.value.isNotBlank() }
                .distinctBy { it.key }
                .take(16)
        )
    }

    /**
     * Strict domain scope check: exact host match or subdomain match (e.g. `apply.police.gov.bd`
     * matches allowed domain `gov.bd` or `police.gov.bd`). Empty allowlist matches NOTHING.
     */
    fun matchesAllowedDomain(pageUrl: String, allowedDomains: List<String>): Boolean {
        if (allowedDomains.isEmpty()) return false
        val host = normalizeDomain(pageUrl)
        if (host.isEmpty()) return false
        return allowedDomains.any { allowed ->
            val clean = normalizeDomain(allowed)
            clean.isNotEmpty() && (host == clean || host.endsWith(".$clean"))
        }
    }

    fun vaultPlaceholdersForUrl(profile: AutofillProfile, pageUrl: String): List<ProtectedVaultEntry> {
        if (!profile.shareWithAgent) return emptyList()
        return profile.vaultEntries.filter { entry ->
            entry.enabled &&
                entry.key.isNotBlank() &&
                entry.value.isNotBlank() &&
                matchesAllowedDomain(pageUrl, entry.allowedDomains)
        }
    }

    fun containsVaultPlaceholder(text: String): Boolean = VAULT_TOKEN_RE.containsMatchIn(text)

    sealed interface VaultResolution {
        data class Resolved(
            val valueToType: String,
            val displayMasked: String,
            val keysUsed: List<String>
        ) : VaultResolution

        data class Blocked(val reason: String) : VaultResolution
    }

    /**
     * Resolves `{{VAULT:key}}` placeholders locally on-device ONLY if the page URL
     * matches the entry's domain allowlist. Never reveals real values in [displayMasked].
     */
    fun resolveVaultPlaceholders(
        rawText: String,
        pageUrl: String,
        profile: AutofillProfile
    ): VaultResolution {
        val matches = VAULT_TOKEN_RE.findAll(rawText).toList()
        if (matches.isEmpty()) {
            return VaultResolution.Resolved(
                valueToType = rawText,
                displayMasked = rawText,
                keysUsed = emptyList()
            )
        }
        if (!profile.shareWithAgent) {
            return VaultResolution.Blocked("Autofill sharing is disabled in Autofill Profile Vault.")
        }

        val usedKeys = mutableListOf<String>()
        val resolvedBuilder = StringBuilder()
        val maskedBuilder = StringBuilder()
        var lastIdx = 0

        for (m in matches) {
            val key = m.groupValues[1].trim().lowercase()
            val entry = profile.vaultEntries.firstOrNull {
                it.enabled && it.key.equals(key, ignoreCase = true) && it.value.isNotBlank()
            } ?: return VaultResolution.Blocked("Vault key '{{VAULT:$key}}' is not configured or disabled.")

            if (!matchesAllowedDomain(pageUrl, entry.allowedDomains)) {
                val host = normalizeDomain(pageUrl).ifBlank { "this page" }
                return VaultResolution.Blocked(
                    "Blocked '{{VAULT:$key}}': domain '$host' is outside allowed scope (${entry.allowedDomains.joinToString(", ")})."
                )
            }

            resolvedBuilder.append(rawText, lastIdx, m.range.first)
            resolvedBuilder.append(entry.value)
            maskedBuilder.append(rawText, lastIdx, m.range.first)
            maskedBuilder.append("{{VAULT:$key}}")
            usedKeys.add(key)
            lastIdx = m.range.last + 1
        }
        resolvedBuilder.append(rawText, lastIdx, rawText.length)
        maskedBuilder.append(rawText, lastIdx, rawText.length)

        return VaultResolution.Resolved(
            valueToType = resolvedBuilder.toString(),
            displayMasked = maskedBuilder.toString(),
            keysUsed = usedKeys.distinct()
        )
    }

    /**
     * Scrubs any stored vault secret values from untrusted page text / errors / logs
     * before sending context to an external LLM so echoed values never leak out.
     */
    fun redactVaultSecrets(rawText: String, profile: AutofillProfile): String {
        if (rawText.isEmpty() || profile.vaultEntries.isEmpty()) return rawText
        var result = rawText
        for (entry in profile.vaultEntries) {
            val secret = entry.value.trim()
            if (secret.length >= 4 && result.contains(secret)) {
                result = result.replace(secret, entry.placeholder)
            }
        }
        return result
    }

    /**
     * Attach profile hints only when sharing is enabled, profile has data, AND the live page
     * currently contains at least one enabled, non-sensitive fillable form element.
     */
    fun shouldAttachToSnapshot(profile: AutofillProfile, snapshot: PageDomSnapshot): Boolean {
        if (!profile.shareWithAgent || !profile.hasAnyData()) return false
        return snapshot.elements.any { el ->
            !el.sensitive && !el.disabled && (
                el.tag == "textarea" ||
                    el.tag == "select" ||
                    el.role == "textbox" ||
                    el.role == "combobox" ||
                    (el.tag == "input" && el.type.lowercase() in FILLABLE_INPUT_TYPES)
                )
        }
    }

    fun toCompactPromptHint(
        profile: AutofillProfile,
        pageUrl: String = "",
        maxChars: Int = 620
    ): String {
        val clean = sanitizeProfile(profile)
        if (!clean.shareWithAgent || !clean.hasAnyData()) return ""
        val entries = listOf(
            "name" to clean.fullName,
            "email" to clean.email,
            "phone" to clean.phone,
            "address" to clean.address,
            "city" to clean.city,
            "postal_code" to clean.postalCode,
            "country" to clean.country,
            "education" to clean.education,
            "skills" to clean.skills,
            "portfolio_url" to clean.portfolioUrl,
            "bio" to clean.bio
        ).filter { it.second.isNotBlank() }

        val sb = StringBuilder("Non-sensitive user profile (use ONLY to fill matching form fields if requested): ")
        for ((k, v) in entries) {
            val part = "$k=$v; "
            if (sb.length + part.length > maxChars) break
            sb.append(part)
        }

        val scopedVault = vaultPlaceholdersForUrl(clean, pageUrl)
        if (scopedVault.isNotEmpty()) {
            val header = " | Domain-scoped encrypted placeholders (type the EXACT {{VAULT:...}} token; browser injects real value locally): "
            if (sb.length + header.length < maxChars + 220) {
                sb.append(header)
                for (v in scopedVault) {
                    val tokenPart = "${v.placeholder} (${v.label}); "
                    if (sb.length + tokenPart.length > maxChars + 240) break
                    sb.append(tokenPart)
                }
            }
        }
        return sb.toString().trimEnd(' ', ';')
    }
}

/**
 * Hardware/Keystore-backed AES-GCM vault for non-sensitive Autofill Profile fields
 * and domain-scoped encrypted `{{VAULT:...}}` entries.
 * Same AndroidKeyStore + AES/GCM/NoPadding protection as [AgentKeyVault].
 */
object AgentAutofillVault {

    private const val PREFS_NAME = "pip_pip_autofill_vault"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "pip_pip_autofill_vault_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private const val K_NAME = "enc_name"
    private const val K_EMAIL = "enc_email"
    private const val K_PHONE = "enc_phone"
    private const val K_ADDRESS = "enc_address"
    private const val K_CITY = "enc_city"
    private const val K_POSTAL = "enc_postal"
    private const val K_COUNTRY = "enc_country"
    private const val K_EDU = "enc_edu"
    private const val K_SKILLS = "enc_skills"
    private const val K_PORTFOLIO = "enc_portfolio"
    private const val K_BIO = "enc_bio"
    private const val K_VAULT_ENTRIES = "enc_vault_entries"
    private const val K_SHARE = "share_with_agent"

    @Volatile
    private var cachedProfile: AutofillProfile? = null

    fun load(context: Context): AutofillProfile {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawVaultJson = decrypt(prefs.getString(K_VAULT_ENTRIES, null))
        val vaultEntries = decodeVaultEntries(rawVaultJson)
        val profile = AutofillProfile(
            fullName = decrypt(prefs.getString(K_NAME, null)),
            email = decrypt(prefs.getString(K_EMAIL, null)),
            phone = decrypt(prefs.getString(K_PHONE, null)),
            address = decrypt(prefs.getString(K_ADDRESS, null)),
            city = decrypt(prefs.getString(K_CITY, null)),
            postalCode = decrypt(prefs.getString(K_POSTAL, null)),
            country = decrypt(prefs.getString(K_COUNTRY, null)),
            education = decrypt(prefs.getString(K_EDU, null)),
            skills = decrypt(prefs.getString(K_SKILLS, null)),
            portfolioUrl = decrypt(prefs.getString(K_PORTFOLIO, null)),
            bio = decrypt(prefs.getString(K_BIO, null)),
            shareWithAgent = prefs.getBoolean(K_SHARE, true),
            vaultEntries = vaultEntries
        )
        cachedProfile = profile
        return profile
    }

    fun getCached(): AutofillProfile = cachedProfile ?: AutofillProfile()

    fun save(context: Context, profile: AutofillProfile): AutofillProfile {
        val clean = AgentAutofillLogic.sanitizeProfile(profile)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(K_NAME, encrypt(clean.fullName))
            .putString(K_EMAIL, encrypt(clean.email))
            .putString(K_PHONE, encrypt(clean.phone))
            .putString(K_ADDRESS, encrypt(clean.address))
            .putString(K_CITY, encrypt(clean.city))
            .putString(K_POSTAL, encrypt(clean.postalCode))
            .putString(K_COUNTRY, encrypt(clean.country))
            .putString(K_EDU, encrypt(clean.education))
            .putString(K_SKILLS, encrypt(clean.skills))
            .putString(K_PORTFOLIO, encrypt(clean.portfolioUrl))
            .putString(K_BIO, encrypt(clean.bio))
            .putString(K_VAULT_ENTRIES, encrypt(encodeVaultEntries(clean.vaultEntries)))
            .putBoolean(K_SHARE, clean.shareWithAgent)
            .apply()
        cachedProfile = clean
        return clean
    }

    fun clearAll(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        cachedProfile = AutofillProfile()
    }

    private fun encodeVaultEntries(entries: List<ProtectedVaultEntry>): String {
        if (entries.isEmpty()) return ""
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("key", e.key)
                    put("label", e.label)
                    put("value", e.value)
                    put("allowedDomains", JSONArray(e.allowedDomains))
                    put("enabled", e.enabled)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeVaultEntries(raw: String): List<ProtectedVaultEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val key = AgentAutofillLogic.normalizeVaultKey(o.optString("key"))
                    val value = o.optString("value")
                    if (key.isBlank() || value.isBlank()) continue
                    val domArr = o.optJSONArray("allowedDomains") ?: JSONArray()
                    val domains = buildList {
                        for (j in 0 until domArr.length()) {
                            val d = AgentAutofillLogic.normalizeDomain(domArr.optString(j))
                            if (d.isNotBlank()) add(d)
                        }
                    }
                    add(
                        ProtectedVaultEntry(
                            id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                            key = key,
                            label = o.optString("label", key.uppercase()),
                            value = value,
                            allowedDomains = domains,
                            enabled = o.optBoolean("enabled", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Volatile
    private var cachedSecretKey: SecretKey? = null

    private fun getOrCreateSecretKey(): SecretKey {
        cachedSecretKey?.let { return it }
        return synchronized(this) {
            cachedSecretKey?.let { return@synchronized it }
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            val key = if (existing != null) {
                existing.secretKey
            } else {
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                gen.init(spec)
                gen.generateKey()
            }
            cachedSecretKey = key
            key
        }
    }

    private fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val ct = Base64.encodeToString(cipher.doFinal(plainText.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            "$iv:$ct"
        }.getOrDefault("")
    }

    private fun decrypt(encoded: String?): String {
        if (encoded.isNullOrBlank()) return ""
        val parts = encoded.split(":", limit = 2)
        if (parts.size != 2) return ""
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrDefault("")
    }
}
