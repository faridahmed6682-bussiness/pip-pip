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
 * Hardware/Keystore-backed AES-GCM vault for user-entered (BYOK) AI provider API keys.
 * Keys remain strictly on the user's device, never logged, never placed in BuildConfig,
 * and never committed to git.
 */
object AgentKeyVault {

    private const val PREFS_NAME = "pip_pip_ai_vault"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "pip_pip_ai_vault_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private const val K_GEMINI = "enc_gemini"
    private const val K_GROQ = "enc_groq"
    private const val K_OPENROUTER = "enc_openrouter"
    private const val K_PROXY = "enc_proxy"
    private const val K_ROUTING = "routing_pref"
    private const val K_FREE_ONLY = "free_only"
    private const val K_M_GEMINI = "custom_model_gemini"
    private const val K_M_GROQ = "custom_model_groq"
    private const val K_M_OPENROUTER = "custom_model_openrouter"

    @Volatile
    private var cachedSnapshot: AgentKeySnapshot? = null

    fun load(context: Context): AgentKeySnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val snap = AgentKeySnapshot(
            geminiKey = decrypt(prefs.getString(K_GEMINI, null)),
            groqKey = decrypt(prefs.getString(K_GROQ, null)),
            openRouterKey = decrypt(prefs.getString(K_OPENROUTER, null)),
            customProxyUrl = decrypt(prefs.getString(K_PROXY, null)),
            routingPreference = runCatching {
                RoutingPreference.valueOf(prefs.getString(K_ROUTING, RoutingPreference.AUTO.name) ?: RoutingPreference.AUTO.name)
            }.getOrDefault(RoutingPreference.AUTO),
            freeModelsOnly = prefs.getBoolean(K_FREE_ONLY, true),
            customGeminiModel = prefs.getString(K_M_GEMINI, "").orEmpty(),
            customGroqModel = prefs.getString(K_M_GROQ, "").orEmpty(),
            customOpenRouterModel = prefs.getString(K_M_OPENROUTER, "").orEmpty()
        )
        cachedSnapshot = snap
        return snap
    }

    fun getCached(): AgentKeySnapshot = cachedSnapshot ?: AgentKeySnapshot()

    fun save(context: Context, snapshot: AgentKeySnapshot) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(K_GEMINI, encrypt(snapshot.geminiKey.trim()))
            .putString(K_GROQ, encrypt(snapshot.groqKey.trim()))
            .putString(K_OPENROUTER, encrypt(snapshot.openRouterKey.trim()))
            .putString(K_PROXY, encrypt(snapshot.customProxyUrl.trim()))
            .putString(K_ROUTING, snapshot.routingPreference.name)
            .putBoolean(K_FREE_ONLY, snapshot.freeModelsOnly)
            .putString(K_M_GEMINI, snapshot.customGeminiModel.trim())
            .putString(K_M_GROQ, snapshot.customGroqModel.trim())
            .putString(K_M_OPENROUTER, snapshot.customOpenRouterModel.trim())
            .apply()
        cachedSnapshot = snapshot
    }

    fun clearAll(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        cachedSnapshot = AgentKeySnapshot()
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
