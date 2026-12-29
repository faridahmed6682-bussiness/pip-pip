package com.example.agent

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Reusable one-tap workflow macro shown inside the Agent panel.
 */
data class AgentRecipe(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val mode: AgentExecutionMode = AgentExecutionMode.AUTO,
    val isBuiltIn: Boolean = false
)

/**
 * Compact, secret-free audit record for every finished, paused, or blocked agent run.
 */
data class AgentAuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val goal: String,
    val mode: String,
    val status: String, // DONE | HANDOVER | BLOCKED | STOPPED | ERROR
    val steps: Int,
    val host: String = "",
    val providerModel: String = "",
    val summary: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Tabular data extracted locally from live HTML tables or repeated card lists.
 */
data class ExtractedTableData(
    val title: String,
    val sourceUrl: String,
    val headers: List<String>,
    val rows: List<List<String>>
) {
    val totalRows: Int get() = rows.size
}

/**
 * Pure Kotlin helpers for recipes, audit log serialization, CSV export, and domain blocklist checks.
 * Zero Android framework dependencies so JVM unit tests run directly.
 */
object AgentWorkflowTools {

    const val MAX_RECIPES = 24
    const val MAX_AUDIT_ENTRIES = 60

    val DEFAULT_RECIPES: List<AgentRecipe> = listOf(
        AgentRecipe(
            id = "builtin_summarize",
            title = "সারাংশ",
            prompt = "Summarize this page in concise Bengali bullet points",
            mode = AgentExecutionMode.NAVIGATE,
            isBuiltIn = true
        ),
        AgentRecipe(
            id = "builtin_jobs_bd",
            title = "জব খুঁজুন",
            prompt = "টেলিটকে সর্বশেষ চাকরির সার্কুলার খোলো এবং তালিকা দেখাও",
            mode = AgentExecutionMode.NAVIGATE,
            isBuiltIn = true
        ),
        AgentRecipe(
            id = "builtin_fill_form",
            title = "ফর্ম পূরণ",
            prompt = "Fill matching non-sensitive fields on this form using my saved profile and wait before final submit",
            mode = AgentExecutionMode.NAVIGATE,
            isBuiltIn = true
        ),
        AgentRecipe(
            id = "builtin_compare",
            title = "তুলনা রিসার্চ",
            prompt = "Compare top budget Android phones in Bangladesh under 20000 BDT",
            mode = AgentExecutionMode.CHAT_RESEARCH,
            isBuiltIn = true
        )
    )

    fun sanitizeRecipe(title: String, prompt: String, mode: AgentExecutionMode): AgentRecipe? {
        val cleanTitle = title.replace(Regex("\\s+"), " ").trim().take(28)
        val cleanPrompt = prompt.replace(Regex("\\s+"), " ").trim().take(300)
        if (cleanTitle.isEmpty() || cleanPrompt.isEmpty()) return null
        return AgentRecipe(
            title = cleanTitle,
            prompt = cleanPrompt,
            mode = mode,
            isBuiltIn = false
        )
    }

    fun encodeRecipes(recipes: List<AgentRecipe>): String {
        val arr = JSONArray()
        recipes.filterNot { it.isBuiltIn }.take(MAX_RECIPES).forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("prompt", r.prompt)
                    put("mode", r.mode.name)
                }
            )
        }
        return arr.toString()
    }

    fun decodeCustomRecipes(raw: String?): List<AgentRecipe> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optString("title").trim()
                    val prompt = o.optString("prompt").trim()
                    if (title.isEmpty() || prompt.isEmpty()) continue
                    val mode = runCatching {
                        AgentExecutionMode.valueOf(o.optString("mode", "AUTO"))
                    }.getOrDefault(AgentExecutionMode.AUTO)
                    add(
                        AgentRecipe(
                            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                            title = title.take(28),
                            prompt = prompt.take(300),
                            mode = mode,
                            isBuiltIn = false
                        )
                    )
                }
            }.take(MAX_RECIPES)
        }.getOrDefault(emptyList())
    }

    fun encodeAuditLog(entries: List<AgentAuditEntry>): String {
        val arr = JSONArray()
        entries.take(MAX_AUDIT_ENTRIES).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("goal", e.goal.take(180))
                    put("mode", e.mode.take(24))
                    put("status", e.status.take(24))
                    put("steps", e.steps)
                    put("host", e.host.take(80))
                    put("providerModel", e.providerModel.take(80))
                    put("summary", e.summary.take(240))
                    put("timestampMs", e.timestampMs)
                }
            )
        }
        return arr.toString()
    }

    fun decodeAuditLog(raw: String?): List<AgentAuditEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val goal = o.optString("goal").trim()
                    if (goal.isEmpty()) continue
                    add(
                        AgentAuditEntry(
                            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                            goal = goal,
                            mode = o.optString("mode", "AUTO"),
                            status = o.optString("status", "DONE"),
                            steps = o.optInt("steps", 0),
                            host = o.optString("host", ""),
                            providerModel = o.optString("providerModel", ""),
                            summary = o.optString("summary", ""),
                            timestampMs = o.optLong("timestampMs", 0L)
                        )
                    )
                }
            }.take(MAX_AUDIT_ENTRIES)
        }.getOrDefault(emptyList())
    }

    /**
     * Escapes a cell according to RFC 4180 CSV rules (quotes cells containing comma, quote, or newline).
     */
    fun escapeCsvCell(raw: String): String {
        val normalized = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim()
        // Neutralize CSV formula injection when pasted into Excel / Google Sheets
        val safe = if (normalized.isNotEmpty() && normalized.first() in charArrayOf('=', '+', '-', '@')) {
            "'$normalized"
        } else {
            normalized
        }
        return if (safe.contains(',') || safe.contains('"')) {
            "\"${safe.replace("\"", "\"\"")}\""
        } else {
            safe
        }
    }

    fun toCsv(table: ExtractedTableData): String = buildString {
        if (table.headers.isNotEmpty()) {
            appendLine(table.headers.joinToString(",") { escapeCsvCell(it) })
        }
        table.rows.forEach { row ->
            appendLine(row.joinToString(",") { escapeCsvCell(it) })
        }
    }.trimEnd()

    fun toCompactPreview(table: ExtractedTableData, maxPreviewRows: Int = 8): String = buildString {
        appendLine("${table.title.ifBlank { "Extracted Data" }} (${table.rows.size} rows)")
        if (table.headers.isNotEmpty()) {
            appendLine(table.headers.joinToString(" | "))
        }
        table.rows.take(maxPreviewRows).forEach { row ->
            appendLine("• ${row.joinToString(" | ") { it.take(40) }}")
        }
        if (table.rows.size > maxPreviewRows) {
            append("… +${table.rows.size - maxPreviewRows} more rows (tap CSV / Share)")
        }
    }.trimEnd()

    /**
     * Strict user-managed "Never Run Agent Here" domain blocklist check (exact host or subdomain).
     */
    fun isDomainBlockedByUser(pageUrl: String, blockedDomains: Set<String>): Boolean {
        if (blockedDomains.isEmpty() || pageUrl.isBlank()) return false
        val host = AgentAutofillLogic.normalizeDomain(pageUrl)
        if (host.isEmpty()) return false
        return blockedDomains.any { raw ->
            val blocked = AgentAutofillLogic.normalizeDomain(raw)
            blocked.isNotEmpty() && (host == blocked || host.endsWith(".$blocked"))
        }
    }

    /**
     * Returns true when text likely contains Bengali Unicode characters so TTS selects `bn-BD`.
     */
    fun looksBengali(text: String): Boolean {
        var bnCount = 0
        for (ch in text) {
            if (ch in '\u0980'..'\u09FF') {
                bnCount++
                if (bnCount >= 3) return true
            }
        }
        return false
    }
}
