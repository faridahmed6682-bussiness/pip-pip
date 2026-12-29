package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.browserDataStore: DataStore<Preferences> by preferencesDataStore(name = "munsi_browser_prefs")

class BrowserStore(private val context: Context) {

    private object Keys {
        val SETTINGS = stringPreferencesKey("settings_json")
        val BOOKMARKS = stringPreferencesKey("bookmarks_json")
        val HISTORY = stringPreferencesKey("history_json")
        val EXTENSIONS = stringPreferencesKey("extensions_json")
        val FLAGS = stringPreferencesKey("flags_json")
        val AGENT_CHECKPOINT = stringPreferencesKey("agent_checkpoint_json")
        val OFFLINE_QUEUE = stringPreferencesKey("offline_queue_json")
        val DOWNLOADS = stringPreferencesKey("downloads_json")
        val AGENT_RECIPES = stringPreferencesKey("agent_recipes_json")
        val AGENT_AUDIT_LOG = stringPreferencesKey("agent_audit_log_json")
    }

    suspend fun loadSettings(): BrowserSettings {
        val raw = context.browserDataStore.data.map { it[Keys.SETTINGS] }.first() ?: return BrowserSettings()
        return runCatching {
            val o = JSONObject(raw)
            val disabledArr = o.optJSONArray("disabledHosts") ?: JSONArray()
            val disabledSet = buildSet {
                for (i in 0 until disabledArr.length()) {
                    add(disabledArr.getString(i))
                }
            }
            val agentBlockedArr = o.optJSONArray("agentBlockedDomains") ?: JSONArray()
            val agentBlockedSet = buildSet {
                for (i in 0 until agentBlockedArr.length()) {
                    val d = com.example.agent.AgentAutofillLogic.normalizeDomain(agentBlockedArr.getString(i))
                    if (d.isNotBlank()) add(d)
                }
            }
            BrowserSettings(
                themeMode = runCatching { ThemeMode.valueOf(o.optString("themeMode", "DARK")) }.getOrDefault(ThemeMode.DARK),
                searchEngine = runCatching { SearchEngine.valueOf(o.optString("searchEngine", "GOOGLE")) }.getOrDefault(SearchEngine.GOOGLE),
                webRtcPolicy = runCatching { WebRtcPolicy.valueOf(o.optString("webRtcPolicy", "DISABLE_NON_PROXIED_UDP")) }.getOrDefault(WebRtcPolicy.DISABLE_NON_PROXIED_UDP),
                filteringMode = runCatching { FilteringMode.valueOf(o.optString("filteringMode", "OPTIMAL")) }.getOrDefault(FilteringMode.OPTIMAL),
                enhancedDarkMode = o.optBoolean("enhancedDarkMode", false),
                bottomToolbar = o.optBoolean("bottomToolbar", false),
                externalDownloadManager = o.optBoolean("externalDownloadManager", false),
                blockThirdPartyCookies = o.optBoolean("blockThirdPartyCookies", true),
                doNotTrack = o.optBoolean("doNotTrack", true),
                httpsOnly = o.optBoolean("httpsOnly", true),
                javaScriptEnabled = o.optBoolean("javaScriptEnabled", true),
                javaScriptOptimizer = o.optBoolean("javaScriptOptimizer", true),
                developerMode = o.optBoolean("developerMode", false),
                totalBlockedSinceInstall = o.optLong("totalBlockedSinceInstall", 0L),
                disabledHosts = disabledSet,
                pinExtensionsButton = o.optBoolean("pinExtensionsButton", true),
                mascotAnimationMode = runCatching {
                    MascotAnimationMode.valueOf(o.optString("mascotAnimationMode", "ON"))
                }.getOrDefault(MascotAnimationMode.ON),
                blockPopups = o.optBoolean("blockPopups", true),
                autoResumeAfterHandover = o.optBoolean("autoResumeAfterHandover", false),
                agentBlockedDomains = agentBlockedSet,
                dohMode = runCatching {
                    DohMode.valueOf(o.optString("dohMode", DohMode.AUTO_FIRST.name))
                }.getOrDefault(DohMode.AUTO_FIRST),
                dohUri = o.optString("dohUri", DohProvider.CLOUDFLARE.uri).ifBlank { DohProvider.CLOUDFLARE.uri }
            )
        }.getOrDefault(BrowserSettings())
    }

    suspend fun saveSettings(settings: BrowserSettings) {
        val o = JSONObject().apply {
            put("themeMode", settings.themeMode.name)
            put("searchEngine", settings.searchEngine.name)
            put("webRtcPolicy", settings.webRtcPolicy.name)
            put("filteringMode", settings.filteringMode.name)
            put("enhancedDarkMode", settings.enhancedDarkMode)
            put("bottomToolbar", settings.bottomToolbar)
            put("externalDownloadManager", settings.externalDownloadManager)
            put("blockThirdPartyCookies", settings.blockThirdPartyCookies)
            put("doNotTrack", settings.doNotTrack)
            put("httpsOnly", settings.httpsOnly)
            put("javaScriptEnabled", settings.javaScriptEnabled)
            put("javaScriptOptimizer", settings.javaScriptOptimizer)
            put("developerMode", settings.developerMode)
            put("totalBlockedSinceInstall", settings.totalBlockedSinceInstall)
            put("disabledHosts", JSONArray(settings.disabledHosts.toList()))
            put("pinExtensionsButton", settings.pinExtensionsButton)
            put("mascotAnimationMode", settings.mascotAnimationMode.name)
            put("blockPopups", settings.blockPopups)
            put("autoResumeAfterHandover", settings.autoResumeAfterHandover)
            put("agentBlockedDomains", JSONArray(settings.agentBlockedDomains.toList()))
            put("dohMode", settings.dohMode.name)
            put("dohUri", settings.dohUri)
        }
        context.browserDataStore.edit { it[Keys.SETTINGS] = o.toString() }
    }

    suspend fun loadBookmarks(): List<BookmarkItem> {
        val raw = context.browserDataStore.data.map { it[Keys.BOOKMARKS] }.first() ?: return DefaultData.defaultBookmarks
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        BookmarkItem(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            url = o.getString("url"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(DefaultData.defaultBookmarks)
    }

    suspend fun saveBookmarks(bookmarks: List<BookmarkItem>) {
        val arr = JSONArray()
        bookmarks.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("title", b.title)
                put("url", b.url)
                put("createdAt", b.createdAt)
            })
        }
        context.browserDataStore.edit { it[Keys.BOOKMARKS] = arr.toString() }
    }

    suspend fun loadHistory(): List<HistoryItem> {
        val raw = context.browserDataStore.data.map { it[Keys.HISTORY] }.first() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        HistoryItem(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            url = o.getString("url"),
                            visitedAt = o.optLong("visitedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveHistory(history: List<HistoryItem>) {
        val arr = JSONArray()
        history.take(250).forEach { h ->
            arr.put(JSONObject().apply {
                put("id", h.id)
                put("title", h.title)
                put("url", h.url)
                put("visitedAt", h.visitedAt)
            })
        }
        context.browserDataStore.edit { it[Keys.HISTORY] = arr.toString() }
    }

    suspend fun loadExtensions(): List<BrowserExtension> {
        val raw = context.browserDataStore.data.map { it[Keys.EXTENSIONS] }.first() ?: return DefaultData.defaultExtensions
        return runCatching {
            val arr = JSONArray(raw)
            if (arr.length() == 0) return DefaultData.defaultExtensions
            val loaded = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val permsArr = o.optJSONArray("permissions") ?: JSONArray()
                    val perms = buildList {
                        for (j in 0 until permsArr.length()) add(permsArr.getString(j))
                    }
                    add(
                        BrowserExtension(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            version = o.optString("version", "1.0.0"),
                            description = o.optString("description", ""),
                            manifestVersion = o.optInt("manifestVersion", 3),
                            enabled = o.optBoolean("enabled", true),
                            allowInIncognito = o.optBoolean("allowInIncognito", false),
                            pinnedToToolbar = o.optBoolean("pinnedToToolbar", false),
                            isBuiltIn = o.optBoolean("isBuiltIn", false),
                            permissions = perms,
                            siteAccess = o.optString("siteAccess", "On all sites"),
                            inspectTarget = o.optString("inspectTarget", "service worker"),
                            accentHex = o.optLong("accentHex", 0xFF50507A),
                            customScript = o.optString("customScript", ""),
                            memoryKb = o.optInt("memoryKb", 32000)
                        )
                    )
                }
            }
            val missingBuiltIns = DefaultData.defaultExtensions.filter { def ->
                loaded.none { it.id == def.id }
            }
            missingBuiltIns + loaded
        }.getOrDefault(DefaultData.defaultExtensions)
    }

    suspend fun saveExtensions(extensions: List<BrowserExtension>) {
        val arr = JSONArray()
        extensions.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("name", e.name)
                put("version", e.version)
                put("description", e.description)
                put("manifestVersion", e.manifestVersion)
                put("enabled", e.enabled)
                put("allowInIncognito", e.allowInIncognito)
                put("pinnedToToolbar", e.pinnedToToolbar)
                put("isBuiltIn", e.isBuiltIn)
                put("permissions", JSONArray(e.permissions))
                put("siteAccess", e.siteAccess)
                put("inspectTarget", e.inspectTarget)
                put("accentHex", e.accentHex)
                put("customScript", e.customScript)
                put("memoryKb", e.memoryKb)
            })
        }
        context.browserDataStore.edit { it[Keys.EXTENSIONS] = arr.toString() }
    }

    suspend fun loadFlags(): List<BrowserFlag> {
        val raw = context.browserDataStore.data.map { it[Keys.FLAGS] }.first() ?: return DefaultData.defaultFlags
        return runCatching {
            val arr = JSONArray(raw)
            val savedStates = mutableMapOf<String, Boolean>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                savedStates[o.getString("id")] = o.getBoolean("enabled")
            }
            DefaultData.defaultFlags.map { flag ->
                flag.copy(enabled = savedStates[flag.id] ?: flag.enabled)
            }
        }.getOrDefault(DefaultData.defaultFlags)
    }

    suspend fun saveFlags(flags: List<BrowserFlag>) {
        val arr = JSONArray()
        flags.forEach { f ->
            arr.put(JSONObject().apply {
                put("id", f.id)
                put("enabled", f.enabled)
            })
        }
        context.browserDataStore.edit { it[Keys.FLAGS] = arr.toString() }
    }

    suspend fun loadAgentCheckpoint(): com.example.agent.AgentTaskCheckpoint? {
        val raw = context.browserDataStore.data.map { it[Keys.AGENT_CHECKPOINT] }.first()
        return com.example.agent.AgentTaskCheckpoint.fromJsonString(raw)
    }

    suspend fun saveAgentCheckpoint(checkpoint: com.example.agent.AgentTaskCheckpoint) {
        context.browserDataStore.edit { it[Keys.AGENT_CHECKPOINT] = checkpoint.toJsonString() }
    }

    suspend fun clearAgentCheckpoint() {
        context.browserDataStore.edit { it.remove(Keys.AGENT_CHECKPOINT) }
    }

    suspend fun loadOfflineQueue(): List<OfflineQueueItem> {
        val raw = context.browserDataStore.data.map { it[Keys.OFFLINE_QUEUE] }.first() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        OfflineQueueItem(
                            id = o.getString("id"),
                            input = o.getString("input"),
                            resolvedUrl = o.getString("resolvedUrl"),
                            title = o.optString("title", o.getString("input")),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveOfflineQueue(items: List<OfflineQueueItem>) {
        val arr = JSONArray()
        items.take(30).forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("input", item.input)
                put("resolvedUrl", item.resolvedUrl)
                put("title", item.title)
                put("createdAt", item.createdAt)
            })
        }
        context.browserDataStore.edit { it[Keys.OFFLINE_QUEUE] = arr.toString() }
    }

    suspend fun loadDownloads(): List<DownloadRecord> {
        val raw = context.browserDataStore.data.map { it[Keys.DOWNLOADS] }.first() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        DownloadRecord(
                            id = o.getString("id"),
                            downloadManagerId = o.optLong("downloadManagerId", -1L),
                            fileName = o.getString("fileName"),
                            url = o.getString("url"),
                            mimeType = o.optString("mimeType", "application/octet-stream"),
                            status = runCatching {
                                DownloadStatus.valueOf(o.optString("status", "QUEUED"))
                            }.getOrDefault(DownloadStatus.QUEUED),
                            timestamp = o.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveDownloads(records: List<DownloadRecord>) {
        val arr = JSONArray()
        records.take(100).forEach { rec ->
            arr.put(JSONObject().apply {
                put("id", rec.id)
                put("downloadManagerId", rec.downloadManagerId)
                put("fileName", rec.fileName)
                put("url", rec.url)
                put("mimeType", rec.mimeType)
                put("status", rec.status.name)
                put("timestamp", rec.timestamp)
            })
        }
        context.browserDataStore.edit { it[Keys.DOWNLOADS] = arr.toString() }
    }

    suspend fun loadAgentRecipes(): List<com.example.agent.AgentRecipe> {
        val raw = context.browserDataStore.data.map { it[Keys.AGENT_RECIPES] }.first()
        val custom = com.example.agent.AgentWorkflowTools.decodeCustomRecipes(raw)
        return com.example.agent.AgentWorkflowTools.DEFAULT_RECIPES + custom
    }

    suspend fun saveAgentRecipes(recipes: List<com.example.agent.AgentRecipe>) {
        context.browserDataStore.edit {
            it[Keys.AGENT_RECIPES] = com.example.agent.AgentWorkflowTools.encodeRecipes(recipes)
        }
    }

    suspend fun loadAgentAuditLog(): List<com.example.agent.AgentAuditEntry> {
        val raw = context.browserDataStore.data.map { it[Keys.AGENT_AUDIT_LOG] }.first()
        return com.example.agent.AgentWorkflowTools.decodeAuditLog(raw)
    }

    suspend fun saveAgentAuditLog(entries: List<com.example.agent.AgentAuditEntry>) {
        context.browserDataStore.edit {
            it[Keys.AGENT_AUDIT_LOG] = com.example.agent.AgentWorkflowTools.encodeAuditLog(entries)
        }
    }
}
