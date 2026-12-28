package com.example.engine

import android.content.Context
import android.net.Uri
import com.example.data.BrowserExtension
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

object ExtensionInstaller {

    fun importFromUri(context: Context, uri: Uri): Result<BrowserExtension> {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read selected file.")

            val manifestJson: JSONObject
            var customScript = ""

            val textStart = String(bytes.take(32).toByteArray(), Charsets.UTF_8).trimStart()
            if (textStart.startsWith("{")) {
                manifestJson = JSONObject(String(bytes, Charsets.UTF_8))
            } else {
                val zipBytes = stripCrxHeaderIfNeeded(bytes)
                var foundManifest: JSONObject? = null
                ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name.lowercase()
                        if (!entry.isDirectory && (name == "manifest.json" || name.endsWith("/manifest.json"))) {
                            val content = zis.readBytes().toString(Charsets.UTF_8)
                            foundManifest = JSONObject(content)
                        } else if (!entry.isDirectory && name.endsWith(".js") && customScript.isEmpty() && !name.contains("min.")) {
                            val candidate = zis.readBytes().toString(Charsets.UTF_8)
                            if (candidate.length < 32_000) customScript = candidate
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                manifestJson = foundManifest ?: error("No manifest.json found inside package.")
            }

            val rawName = manifestJson.optString("name", "Unpacked Extension")
                .takeIf { it.isNotBlank() && !it.startsWith("__MSG_") }
                ?: (uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Unpacked Extension")
            val version = manifestJson.optString("version", "1.0.0")
            val description = manifestJson.optString("description", "Locally imported browser extension.")
                .takeIf { it.isNotBlank() && !it.startsWith("__MSG_") }
                ?: "Locally imported browser extension."
            val mv = manifestJson.optInt("manifest_version", 3).coerceIn(2, 3)

            val permsArr = manifestJson.optJSONArray("permissions")
            val permissions = buildList {
                if (permsArr != null) {
                    for (i in 0 until permsArr.length()) {
                        add(permsArr.optString(i))
                    }
                }
                if (isEmpty()) add("activeTab")
            }

            val extId = generateStableId(rawName + version)
            BrowserExtension(
                id = extId,
                name = rawName,
                version = version,
                description = description,
                manifestVersion = mv,
                enabled = true,
                allowInIncognito = false,
                pinnedToToolbar = false,
                isBuiltIn = false,
                permissions = permissions,
                siteAccess = "On all sites",
                inspectTarget = if (mv == 2) "background.html" else "service worker",
                accentHex = 0xFF3F51B5,
                customScript = customScript,
                memoryKb = 28400
            )
        }
    }

    private fun stripCrxHeaderIfNeeded(bytes: ByteArray): ByteArray {
        if (bytes.size < 16) return bytes
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (magic != "Cr24") return bytes
        val version = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val offset = when (version) {
            2 -> {
                val pubKeyLen = ByteBuffer.wrap(bytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val sigLen = ByteBuffer.wrap(bytes, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
                16 + pubKeyLen + sigLen
            }
            3 -> {
                val headerLen = ByteBuffer.wrap(bytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
                12 + headerLen
            }
            else -> return bytes
        }
        return if (offset in 1 until bytes.size) bytes.copyOfRange(offset, bytes.size) else bytes
    }

    private fun generateStableId(seed: String): String {
        val alphabet = "abcdefghijklmnop"
        val hash = seed.hashCode().toLong() and 0xFFFFFFFFL
        return buildString {
            var state = hash xor 0x9E3779B9L
            repeat(32) { i ->
                state = (state * 1664525L + 1013904223L + i) and 0xFFFFFFFFL
                append(alphabet[(state and 0x0F).toInt()])
            }
        }
    }
}
