package com.example.agent

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Non-sensitive user profile fields used optionally to autofill registration, contact,
 * shipping, or job application forms.
 *
 * Security rule: NEVER stores passwords, OTPs, PINs, NID/SSN numbers, or payment cards.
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
    val shareWithAgent: Boolean = true
) {
    fun filledFieldCount(): Int = listOf(
        fullName, email, phone, address, city, postalCode,
        country, education, skills, portfolioUrl, bio
    ).count { it.isNotBlank() }

    fun hasAnyData(): Boolean = filledFieldCount() > 0
}

/**
 * Pure Kotlin logic (unit-tested without Android framework or org.json) for sanitizing
 * non-sensitive autofill hints and deciding when to pass them to the AI navigator.
 */
object AgentAutofillLogic {

    private val CONTROL_CHARS_RE = Regex("[\\u0000-\\u001F\\u007F]")
    private val FILLABLE_INPUT_TYPES = setOf(
        "", "text", "email", "tel", "url", "search", "number", "date"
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
            shareWithAgent = profile.shareWithAgent
        )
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
                    (el.tag == "input" && el.type.lowercase() in FILLABLE_INPUT_TYPES)
                )
        }
    }

    fun toCompactPromptHint(profile: AutofillProfile, maxChars: Int = 620): String {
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
        return sb.toString().trimEnd(' ', ';')
    }
}

/**
 * Hardware/Keystore-backed AES-GCM vault for non-sensitive Autofill Profile fields.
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
    private const val K_SHARE = "share_with_agent"

    @Volatile
    private var cachedProfile: AutofillProfile? = null

    fun load(context: Context): AutofillProfile {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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
            shareWithAgent = prefs.getBoolean(K_SHARE, true)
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

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey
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
        return gen.generateKey()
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
