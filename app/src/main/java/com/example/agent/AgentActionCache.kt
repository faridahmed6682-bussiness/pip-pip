package com.example.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

data class CachedAgentAction(
    val host: String,
    val goalKey: String,
    val action: String, // click only (never stores typed text or sensitive inputs)
    val expectedLabel: String,
    val tag: String = "",
    val hitCount: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Pure-Kotlin Stagehand-style local action cache, self-healing element matcher,
 * and long-task history compressor. Contains zero Android/org.json dependencies
 * so it is fully unit-testable on the plain JVM.
 */
object AgentActionCacheLogic {

    const val MAX_CACHE_ENTRIES = 100

    fun normalizeHost(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val host = URI(trimmed).host ?: return@runCatching ""
            host.lowercase().removePrefix("www.")
        }.getOrDefault("")
    }

    fun normalizeGoal(goal: String): String {
        return goal
            .lowercase()
            .replace(Regex("""[^\p{L}\p{M}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(120)
    }

    fun cacheKey(url: String, goal: String): String {
        val host = normalizeHost(url)
        val g = normalizeGoal(goal)
        if (host.isEmpty() || g.isEmpty()) return ""
        return "$host|$g"
    }

    fun put(
        entries: List<CachedAgentAction>,
        item: CachedAgentAction,
        maxEntries: Int = MAX_CACHE_ENTRIES
    ): List<CachedAgentAction> {
        if (item.host.isBlank() || item.goalKey.isBlank() || item.expectedLabel.isBlank()) return entries
        if (item.action != "click") return entries
        val key = "${item.host}|${item.goalKey}"
        val existing = entries.firstOrNull { "${it.host}|${it.goalKey}" == key }
        val updated = if (existing != null && existing.expectedLabel.equals(item.expectedLabel, ignoreCase = true)) {
            item.copy(hitCount = existing.hitCount + 1)
        } else {
            item
        }
        val filtered = entries.filterNot { "${it.host}|${it.goalKey}" == key }
        return (listOf(updated) + filtered)
            .sortedByDescending { it.updatedAt }
            .take(maxEntries)
    }

    fun lookup(
        entries: List<CachedAgentAction>,
        url: String,
        goal: String
    ): CachedAgentAction? {
        val key = cacheKey(url, goal)
        if (key.isEmpty()) return null
        return entries.firstOrNull { "${it.host}|${it.goalKey}" == key }
    }

    fun evict(
        entries: List<CachedAgentAction>,
        url: String,
        goal: String
    ): List<CachedAgentAction> {
        val key = cacheKey(url, goal)
        if (key.isEmpty()) return entries
        return entries.filterNot { "${it.host}|${it.goalKey}" == key }
    }

    /**
     * Resolves a cached safe click against the live DOM snapshot.
     * Never matches sensitive, disabled, or approval-gated controls.
     */
    fun resolveCachedElement(
        entry: CachedAgentAction,
        snapshot: PageDomSnapshot
    ): DomElementSnapshot? {
        val targetLabel = normalizeGoal(entry.expectedLabel)
        if (targetLabel.isEmpty()) return null
        return snapshot.elements.firstOrNull { el ->
            !el.sensitive &&
                !el.requiresApproval &&
                !el.disabled &&
                (entry.tag.isEmpty() || el.tag.equals(entry.tag, ignoreCase = true)) &&
                normalizeGoal(el.label) == targetLabel
        }
    }

    data class SelfHealMatch(
        val element: DomElementSnapshot,
        val score: Int,
        val reason: String
    )

    /**
     * Self-healing local re-matcher for stale refs after SPA re-renders.
     * Matches on normalized label + tag/role/type + parentContext while strictly
     * refusing sensitive, disabled, or approval-gated elements.
     */
    fun findSelfHealElement(
        snapshot: PageDomSnapshot,
        expectedLabel: String,
        expectedTag: String = "",
        expectedRole: String = "",
        expectedType: String = "",
        expectedParentContext: String = ""
    ): SelfHealMatch? {
        val expNorm = normalizeGoal(expectedLabel)
        if (expNorm.isEmpty() || expNorm == "redacted sensitive field") return null
        val expCtxNorm = normalizeGoal(expectedParentContext)
        val expTokens = expNorm.split(' ').filter { it.length >= 2 }.toSet()

        val scored = snapshot.elements.mapNotNull { el ->
            if (el.sensitive || el.disabled || el.requiresApproval) return@mapNotNull null
            val candNorm = normalizeGoal(el.label)
            if (candNorm.isEmpty()) return@mapNotNull null

            var score = when {
                candNorm == expNorm -> 60
                candNorm.contains(expNorm) || expNorm.contains(candNorm) -> 36
                else -> {
                    val candTokens = candNorm.split(' ').filter { it.length >= 2 }.toSet()
                    if (expTokens.isEmpty() || candTokens.isEmpty()) return@mapNotNull null
                    val overlap = expTokens.intersect(candTokens).size
                    val ratio = overlap.toFloat() / expTokens.size.coerceAtMost(candTokens.size)
                    if (ratio >= 0.6f) 26 else return@mapNotNull null
                }
            }

            if (expectedTag.isNotBlank() && el.tag.equals(expectedTag, ignoreCase = true)) {
                score += 15
            }
            if (expectedRole.isNotBlank() && el.role.equals(expectedRole, ignoreCase = true)) {
                score += 10
            }
            if (expectedType.isNotBlank() && el.type.equals(expectedType, ignoreCase = true)) {
                score += 10
            }

            val candCtxNorm = normalizeGoal(el.parentContext)
            if (expCtxNorm.isNotEmpty() && candCtxNorm.isNotEmpty()) {
                score += when {
                    candCtxNorm == expCtxNorm -> 28
                    candCtxNorm.contains(expCtxNorm) || expCtxNorm.contains(candCtxNorm) -> 18
                    else -> -18
                }
            }
            if (el.inViewport) score += 4

            SelfHealMatch(
                element = el,
                score = score,
                reason = if (expCtxNorm.isNotEmpty() && candCtxNorm == expCtxNorm) {
                    "matched label + parent context"
                } else {
                    "matched label + element type"
                }
            )
        }.sortedByDescending { it.score }

        val best = scored.firstOrNull() ?: return null
        if (best.score < 55) return null
        val second = scored.getOrNull(1)
        if (second != null && (best.score - second.score) < 12) return null
        return best
    }

    /**
     * Two-tier history compression for long 15-25 step agent runs:
     * keeps the most recent [maxRecent] detailed steps verbatim and folds older
     * steps into one compact summary line to avoid context bloat.
     */
    fun compressHistory(history: List<String>, maxRecent: Int = 8): List<String> {
        val safeRecent = maxRecent.coerceAtLeast(1)
        if (history.size <= safeRecent) return history
        val older = history.dropLast(safeRecent)
        val recent = history.takeLast(safeRecent)
        val okCount = older.count { it.contains("-> OK") || it.contains("OK (") }
        val noChangeCount = older.count { it.contains("NO_CHANGE") }
        val summary = "Earlier (${older.size} steps: $okCount ok, $noChangeCount no_change): " +
            older.takeLast(3).joinToString(" | ") { it.take(45) }
        return listOf(summary) + recent
    }
}

/**
 * Private on-device persistence for [CachedAgentAction] entries.
 * Only non-sensitive public button labels are stored (never form values, passwords, or cookies).
 */
object AgentActionCacheStore {

    private const val PREFS_NAME = "pip_pip_action_cache"
    private const val KEY_ENTRIES = "entries_json"

    @Volatile
    private var cached: List<CachedAgentAction> = emptyList()

    fun getCached(): List<CachedAgentAction> = cached

    fun load(context: Context): List<CachedAgentAction> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ENTRIES, null).orEmpty()
        if (raw.isBlank()) {
            cached = emptyList()
            return cached
        }
        val parsed = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val host = o.optString("host")
                    val goalKey = o.optString("goalKey")
                    val label = o.optString("expectedLabel")
                    if (host.isBlank() || goalKey.isBlank() || label.isBlank()) continue
                    add(
                        CachedAgentAction(
                            host = host,
                            goalKey = goalKey,
                            action = o.optString("action", "click"),
                            expectedLabel = label,
                            tag = o.optString("tag"),
                            hitCount = o.optInt("hitCount", 1),
                            updatedAt = o.optLong("updatedAt", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        cached = parsed
        return parsed
    }

    fun save(context: Context, entries: List<CachedAgentAction>) {
        val trimmed = entries.take(AgentActionCacheLogic.MAX_CACHE_ENTRIES)
        cached = trimmed
        val arr = JSONArray().apply {
            trimmed.forEach { e ->
                put(
                    JSONObject()
                        .put("host", e.host)
                        .put("goalKey", e.goalKey)
                        .put("action", e.action)
                        .put("expectedLabel", e.expectedLabel)
                        .put("tag", e.tag)
                        .put("hitCount", e.hitCount)
                        .put("updatedAt", e.updatedAt)
                )
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, arr.toString())
            .apply()
    }

    fun clear(context: Context) {
        cached = emptyList()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ENTRIES)
            .apply()
    }
}
