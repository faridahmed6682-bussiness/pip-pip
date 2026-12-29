package com.example.data

import java.net.URLEncoder
import java.util.UUID

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System default")
}

enum class SearchEngine(val label: String, val queryTemplate: String, val homeUrl: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s", "https://www.google.com"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s", "https://duckduckgo.com"),
    BING("Bing", "https://www.bing.com/search?q=%s", "https://www.bing.com");

    fun buildSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return queryTemplate.replace("%s", encoded)
    }
}

enum class WebRtcPolicy(val label: String, val description: String) {
    DISABLE_NON_PROXIED_UDP(
        "Disable non-proxied UDP",
        "Shields your local and public IP addresses from WebRTC leaks (Default)."
    ),
    DEFAULT_PUBLIC_INTERFACE_ONLY(
        "Default public interface only",
        "Use only the default public route. Recommended if voice apps like Discord fail."
    ),
    DEFAULT(
        "Default",
        "Allow WebRTC to enumerate interfaces freely for lowest latency."
    )
}

enum class DohMode(val label: String, val description: String) {
    OFF(
        "Off (System DNS)",
        "Uses your mobile network or Wi-Fi DNS resolver."
    ),
    AUTO_FIRST(
        "Automatic (TRR First)",
        "Encrypts DNS over HTTPS and falls back to system DNS if blocked."
    ),
    STRICT_ONLY(
        "Strict (DoH Only)",
        "Always requires encrypted DNS-over-HTTPS; never falls back to plain DNS."
    )
}

enum class DohProvider(val label: String, val uri: String) {
    CLOUDFLARE("Cloudflare", "https://mozilla.cloudflare-dns.com/dns-query"),
    QUAD9("Quad9", "https://dns.quad9.net/dns-query"),
    ADGUARD("AdGuard DNS", "https://dns.adguard-dns.com/dns-query")
}

enum class FilteringMode(val level: Int, val label: String, val description: String) {
    OFF(0, "No filtering", "Content blocking is disabled."),
    BASIC(1, "Basic", "Blocks known ad networks and cryptominers."),
    OPTIMAL(2, "Optimal", "Blocks ads, trackers, telemetry, and pop-up pixels."),
    COMPLETE(3, "Complete", "Aggressive blocking of third-party scripts and beacons.")
}

enum class MascotAnimationMode(val label: String, val description: String) {
    ON("On", "Full smooth breathing, blinking, wave, and signal animations."),
    REDUCED("Reduced", "Subtle low-frequency motion to save battery."),
    OFF("Off", "Static companion pose with zero background animation overhead.");

    companion object {
        /**
         * Resolves the effective animation mode respecting lifecycle visibility and
         * the Android system reduced-motion setting (animator_duration_scale == 0).
         */
        fun resolveEffective(
            userMode: MascotAnimationMode,
            isLifecycleStarted: Boolean,
            systemReducedMotion: Boolean
        ): MascotAnimationMode {
            if (!isLifecycleStarted || userMode == OFF) return OFF
            if (systemReducedMotion && userMode == ON) return REDUCED
            return userMode
        }
    }
}

enum class DownloadStatus(val label: String) {
    QUEUED("Downloading"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

data class OfflineQueueItem(
    val id: String = UUID.randomUUID().toString(),
    val input: String,
    val resolvedUrl: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class DownloadRecord(
    val id: String = UUID.randomUUID().toString(),
    val downloadManagerId: Long = -1L,
    val fileName: String,
    val url: String,
    val mimeType: String = "application/octet-stream",
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val timestamp: Long = System.currentTimeMillis()
)

object CompanionLogic {
    fun addOfflineItem(
        queue: List<OfflineQueueItem>,
        input: String,
        resolvedUrl: String,
        title: String,
        maxItems: Int = 30
    ): List<OfflineQueueItem> {
        val cleanInput = input.trim()
        if (cleanInput.isEmpty() || resolvedUrl.isBlank()) return queue
        val deduped = queue.filterNot { it.resolvedUrl.equals(resolvedUrl, ignoreCase = true) }
        val newItem = OfflineQueueItem(
            input = cleanInput,
            resolvedUrl = resolvedUrl,
            title = title.ifBlank { cleanInput }
        )
        return (listOf(newItem) + deduped).take(maxItems)
    }

    fun popNextOfflineItem(
        queue: List<OfflineQueueItem>
    ): Pair<OfflineQueueItem?, List<OfflineQueueItem>> {
        val next = queue.firstOrNull() ?: return null to emptyList()
        return next to queue.drop(1)
    }

    fun updateDownloadStatus(
        records: List<DownloadRecord>,
        downloadManagerId: Long,
        succeeded: Boolean
    ): Pair<DownloadRecord?, List<DownloadRecord>> {
        var matched: DownloadRecord? = null
        val targetStatus = if (succeeded) DownloadStatus.COMPLETED else DownloadStatus.FAILED
        val updated = records.map { rec ->
            if (downloadManagerId > 0L && rec.downloadManagerId == downloadManagerId) {
                val copy = rec.copy(status = targetStatus)
                matched = copy
                copy
            } else {
                rec
            }
        }
        return matched to updated
    }
}

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = InternalUrls.NEW_TAB,
    val title: String = "New tab",
    val isIncognito: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopSite: Boolean = false,
    val blockedCount: Int = 0,
    val connectedDomains: Set<String> = emptySet(),
    val estimatedMemoryKb: Int = 75252,
    val processId: Int = (26000..31000).random(),
    val isHibernated: Boolean = false,
    val lastActiveAt: Long = System.currentTimeMillis()
)

data class BookmarkItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class HistoryItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class BrowserExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val manifestVersion: Int,
    val enabled: Boolean,
    val allowInIncognito: Boolean,
    val pinnedToToolbar: Boolean,
    val isBuiltIn: Boolean,
    val permissions: List<String>,
    val siteAccess: String = "On all sites",
    val inspectTarget: String = "background.html",
    val accentHex: Long = 0xFFC62828,
    val customScript: String = "",
    val memoryKb: Int = 108884,
    val processId: Int = (27000..30999).random()
)

data class BrowserFlag(
    val id: String,
    val title: String,
    val description: String,
    val enabled: Boolean,
    val category: String
)

data class ConsoleLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val level: String,
    val message: String,
    val source: String,
    val lineNumber: Int,
    val timestamp: Long = System.currentTimeMillis()
)

data class NetworkLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val host: String,
    val method: String = "GET",
    val blocked: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class BrowserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val webRtcPolicy: WebRtcPolicy = WebRtcPolicy.DEFAULT_PUBLIC_INTERFACE_ONLY,
    val filteringMode: FilteringMode = FilteringMode.OPTIMAL,
    val enhancedDarkMode: Boolean = false,
    val bottomToolbar: Boolean = false,
    val externalDownloadManager: Boolean = false,
    val blockThirdPartyCookies: Boolean = true,
    val doNotTrack: Boolean = true,
    val httpsOnly: Boolean = true,
    val javaScriptEnabled: Boolean = true,
    val javaScriptOptimizer: Boolean = true,
    val developerMode: Boolean = false,
    val totalBlockedSinceInstall: Long = 0L,
    val disabledHosts: Set<String> = emptySet(),
    val pinExtensionsButton: Boolean = true,
    val mascotAnimationMode: MascotAnimationMode = MascotAnimationMode.ON,
    val blockPopups: Boolean = true,
    val autoResumeAfterHandover: Boolean = false,
    val agentBlockedDomains: Set<String> = emptySet(),
    val dohMode: DohMode = DohMode.AUTO_FIRST,
    val dohUri: String = DohProvider.CLOUDFLARE.uri
)

data class QuickShortcut(
    val title: String,
    val url: String,
    val badge: String
)

object InternalUrls {
    const val NEW_TAB = "chrome://newtab"
    const val EXTENSIONS = "chrome://extensions"
    const val CHROME_URLS = "chrome://chrome-urls"
    const val FLAGS = "chrome://flags"
    const val SETTINGS = "chrome://settings"
    const val AI_PROVIDERS = "chrome://ai-providers"
    const val AUTOFILL = "chrome://autofill"
    const val MCP_BRIDGE = "chrome://mcp-bridge"
    const val BOOKMARKS = "chrome://bookmarks"
    const val HISTORY = "chrome://history"
    const val DOWNLOADS = "chrome://downloads"
    const val TASK_MANAGER = "chrome://task-manager"
    const val DEVTOOLS = "devtools://devtools"

    val ALL_URLS = listOf(
        NEW_TAB to "New Tab Page",
        EXTENSIONS to "Manage Extensions (MV2 & MV3)",
        CHROME_URLS to "List of Internal URLs",
        FLAGS to "Experiments & Feature Overrides",
        SETTINGS to "Privacy, Security & WebRTC Settings",
        AI_PROVIDERS to "AI Providers, API Keys & Free Fallback Models",
        AUTOFILL to "Autofill Profile Vault (Encrypted Non-Sensitive)",
        MCP_BRIDGE to "Remote MCP Bridge Control & Approvals",
        BOOKMARKS to "Saved Bookmarks",
        HISTORY to "Browsing History",
        DOWNLOADS to "Download Manager",
        TASK_MANAGER to "Live Process & Memory Monitor",
        DEVTOOLS to "DOM, Console & Network Inspector"
    )

    fun isInternal(url: String): Boolean {
        return url.startsWith("chrome://") || url.startsWith("devtools://") || url.startsWith("about:")
    }
}

object ExtensionStoreUrls {
    const val CHROME_WEB_STORE = "https://chromewebstore.google.com/"
    const val OPERA_ADDONS = "https://addons.opera.com/"
    const val EDGE_ADDONS = "https://microsoftedge.microsoft.com/addons/"
}

object DefaultData {
    const val PIP_PIP_AGENT_EXT_ID = "pippipagentmv3extension000000001"
    const val SHIELD_EXT_ID = "cjpalhdlnbpafiamejdnhcphjbkeiagm"
    const val COMPANION_EXT_ID = "pippipcompanionext00000000000001"

    val defaultExtensions = listOf(
        BrowserExtension(
            id = PIP_PIP_AGENT_EXT_ID,
            name = "Pip Pip Agent",
            version = "1.0.0",
            description = "Bundled MV3 browser agent with chat panel, sanitized DOM snapshot, click, type, scroll, and navigate. Max 25 steps, Stop always visible, safety guards enforced in code.",
            manifestVersion = 3,
            enabled = true,
            allowInIncognito = false,
            pinnedToToolbar = true,
            isBuiltIn = true,
            permissions = listOf("activeTab", "scripting", "tabs", "sidePanel"),
            siteAccess = "On active tab",
            inspectTarget = "service worker",
            accentHex = 0xFF174EA6,
            memoryKb = 52400
        ),
        BrowserExtension(
            id = SHIELD_EXT_ID,
            name = "uBlock Shield",
            version = "1.71.0",
            description = "An efficient content blocker. Blocks ads, trackers, miners, and telemetry directly in the request pipeline.",
            manifestVersion = 2,
            enabled = true,
            allowInIncognito = true,
            pinnedToToolbar = true,
            isBuiltIn = true,
            permissions = listOf("webRequest", "webRequestBlocking", "storage", "<all_urls>"),
            siteAccess = "On all sites",
            inspectTarget = "background.html",
            accentHex = 0xFFB83232,
            memoryKb = 108884
        ),
        BrowserExtension(
            id = COMPANION_EXT_ID,
            name = "Pip Pip Companion",
            version = "1.4.2",
            description = "Built-in companion extension for enhanced dark mode CSS injection, external download manager routing, and extra privacy controls.",
            manifestVersion = 3,
            enabled = true,
            allowInIncognito = false,
            pinnedToToolbar = false,
            isBuiltIn = true,
            permissions = listOf("downloads", "activeTab", "scripting", "storage"),
            siteAccess = "On all sites",
            inspectTarget = "service worker",
            accentHex = 0xFF4C5568,
            memoryKb = 46200
        )
    )

    val defaultFlags = listOf(
        BrowserFlag(
            id = "android-bottom-bar",
            title = "Android bottom toolbar",
            description = "Moves the omnibox and navigation controls to the bottom of the screen for one-handed reach.",
            enabled = false,
            category = "UI Overrides"
        ),
        BrowserFlag(
            id = "darken-websites-checkbox-in-themes-setting",
            title = "Enhanced dark mode for web contents",
            description = "Applies smart dark CSS styling to light web pages via the Titanium Extension injector.",
            enabled = false,
            category = "UI Overrides"
        ),
        BrowserFlag(
            id = "enforce-incognito-isolation",
            title = "Enforce Incognito isolation",
            description = "Strictly separates Incognito (OTR) storage, cookies, and history from regular tabs.",
            enabled = true,
            category = "Privacy"
        ),
        BrowserFlag(
            id = "omnibox-site-search",
            title = "Omnibox site search",
            description = "Enables instant URL autocomplete and privacy search suggestions from the address bar.",
            enabled = true,
            category = "Omnibox"
        ),
        BrowserFlag(
            id = "inline-pdf-v2",
            title = "Inline PDF viewer v2",
            description = "Opens PDF links seamlessly inside the browser tab instead of forcing immediate download.",
            enabled = true,
            category = "Feature Overrides"
        ),
        BrowserFlag(
            id = "use-fullscreen-insets-api",
            title = "Fullscreen edge-to-edge insets API",
            description = "Aligns browser chrome cleanly with modern Android display cutouts and gesture bars.",
            enabled = true,
            category = "UI Overrides"
        ),
        BrowserFlag(
            id = "offline-auto-fetch",
            title = "Offline page recovery",
            description = "Preserves tab URLs and retry controls when connectivity drops temporarily.",
            enabled = true,
            category = "Feature Overrides"
        ),
        BrowserFlag(
            id = "task-manager-clank",
            title = "Task Manager for Android",
            description = "Enables chrome://task-manager with live memory, process ID, and end-process controls.",
            enabled = true,
            category = "Developer"
        ),
        BrowserFlag(
            id = "devtools-frontend",
            title = "DevTools frontend inspector",
            description = "Enables live DOM, Console, Network, and Storage inspection via devtools://devtools.",
            enabled = true,
            category = "Developer"
        ),
        BrowserFlag(
            id = "allow-mv2-extensions",
            title = "Manifest V2 extension support",
            description = "Keeps Manifest V2 extensions enabled alongside MV3 and supports local ZIP/CRX manifest import.",
            enabled = true,
            category = "Extensions"
        )
    )

    val defaultBookmarks = listOf(
        BookmarkItem(id = "bm_duck", title = "DuckDuckGo", url = "https://duckduckgo.com"),
        BookmarkItem(id = "bm_wiki", title = "Wikipedia", url = "https://www.wikipedia.org"),
        BookmarkItem(id = "bm_cws", title = "Chrome Web Store", url = ExtensionStoreUrls.CHROME_WEB_STORE),
        BookmarkItem(id = "bm_opera", title = "Opera Add-ons", url = ExtensionStoreUrls.OPERA_ADDONS),
        BookmarkItem(id = "bm_edge", title = "Edge Add-ons", url = ExtensionStoreUrls.EDGE_ADDONS),
        BookmarkItem(id = "bm_gh", title = "Titanium Browser", url = "https://github.com/jqssun/android-titanium-browser")
    )

    val defaultShortcuts = listOf(
        QuickShortcut("DuckDuckGo", "https://duckduckgo.com", "DDG"),
        QuickShortcut("Wikipedia", "https://www.wikipedia.org", "W"),
        QuickShortcut("Extensions", InternalUrls.EXTENSIONS, "EXT"),
        QuickShortcut("Web Store", ExtensionStoreUrls.CHROME_WEB_STORE, "CWS"),
        QuickShortcut("Task Mgr", InternalUrls.TASK_MANAGER, "SYS"),
        QuickShortcut("DevTools", InternalUrls.DEVTOOLS, "</>"),
        QuickShortcut("Flags", InternalUrls.FLAGS, "EXP"),
        QuickShortcut("Settings", InternalUrls.SETTINGS, "SET")
    )
}
