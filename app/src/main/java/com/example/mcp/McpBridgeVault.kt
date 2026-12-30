package com.example.mcp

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
 * Hardware/Keystore-backed AES-GCM storage for the Remote MCP Bridge endpoint and
 * bearer pairing token. Mirrors [com.example.agent.AgentKeyVault] so bridge tokens
 * are never stored in plaintext preferences or logged.
 */
object McpBridgeVault {

    private const val PREFS_NAME = "pip_pip_mcp_bridge_vault"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "pip_pip_mcp_bridge_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private const val K_ENDPOINT = "enc_endpoint"
    private const val K_TOKEN = "enc_token"
    private const val K_AUTO_READ = "auto_allow_read"
    private const val K_ASK_WRITE = "strict_ask_all_writes"
    private const val K_VAULT_MASK = "vault_masking"
    private const val K_ALLOW_BG = "allow_background"
    private const val K_AUTO_WAKE = "auto_wake_on_launch"
    private const val K_MUSE_URL = "muse_web_url"

    fun load(context: Context): McpBridgeConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var token = decrypt(prefs.getString(K_TOKEN, null))
        if (token.isBlank()) {
            token = McpBridgeLogic.generateSecureToken()
            prefs.edit().putString(K_TOKEN, encrypt(token)).apply()
        }
        return McpBridgeConfig(
            endpointUrl = decrypt(prefs.getString(K_ENDPOINT, null)),
            token = token,
            autoAllowReadTools = prefs.getBoolean(K_AUTO_READ, true),
            alwaysAskWriteActions = prefs.getBoolean(K_ASK_WRITE, false),
            vaultMaskingEnabled = prefs.getBoolean(K_VAULT_MASK, true),
            allowBackgroundBridge = prefs.getBoolean(K_ALLOW_BG, false),
            autoWakeOnLaunch = prefs.getBoolean(K_AUTO_WAKE, true),
            museWebUrl = McpBridgeLogic.normalizeMuseWebUrl(
                prefs.getString(K_MUSE_URL, McpBridgeLogic.DEFAULT_MUSE_WEB_URL).orEmpty()
            )
        )
    }

    fun save(context: Context, config: McpBridgeConfig) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(K_ENDPOINT, encrypt(config.endpointUrl.trim()))
            .putString(K_TOKEN, encrypt(config.token.trim()))
            .putBoolean(K_AUTO_READ, config.autoAllowReadTools)
            .putBoolean(K_ASK_WRITE, config.alwaysAskWriteActions)
            .putBoolean(K_VAULT_MASK, config.vaultMaskingEnabled)
            .putBoolean(K_ALLOW_BG, config.allowBackgroundBridge)
            .putBoolean(K_AUTO_WAKE, config.autoWakeOnLaunch)
            .putString(K_MUSE_URL, McpBridgeLogic.normalizeMuseWebUrl(config.museWebUrl))
            .apply()
    }

    fun rotateToken(context: Context, current: McpBridgeConfig): McpBridgeConfig {
        val fresh = current.copy(token = McpBridgeLogic.generateSecureToken())
        save(context, fresh)
        return fresh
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
            val ct = Base64.encodeToString(
                cipher.doFinal(plainText.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP
            )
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
