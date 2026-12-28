package com.example.agent

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AgentStepAction(
    val action: String, // click | type | select | scroll | navigate | done | handoff
    val targetId: Int = -1,
    val expectedLabel: String = "",
    val text: String = "",
    val url: String = "",
    val direction: String = "down",
    val thought: String = "",
    val providerUsed: String = ""
)

/**
 * Calls the user's Website Builder server-side proxy ONLY.
 * No Gemini, Groq, or OpenRouter API keys ever exist in the APK.
 * Server routing policy:
 *   1. Primary keys: Gemini -> Groq -> OpenRouter (kept server-side).
 *   2. Free lanes only as backup if all primary keys fail.
 */
object AgentBackendClient {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 28_000

    fun isConfigured(): Boolean = BuildConfig.AGENT_SERVER_URL.trim().isNotEmpty()

    suspend fun requestNextAction(
        goal: String,
        stepNumber: Int,
        snapshot: PageDomSnapshot,
        historySummaries: List<String>
    ): Result<AgentStepAction> = withContext(Dispatchers.IO) {
        val endpoint = BuildConfig.AGENT_SERVER_URL.trim()
        if (endpoint.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Agent server proxy is not configured in this build. Set AGENT_SERVER_URL in GitHub Secrets when building the release APK (no API keys are stored in the APK)."
                )
            )
        }
        if (!endpoint.startsWith("https://") && !endpoint.startsWith("http://")) {
            return@withContext Result.failure(IllegalStateException("Invalid server proxy scheme."))
        }

        runCatching {
            val wrappedDom = AgentSafetyGuard.wrapUntrustedPageData(snapshot.toCompactJson())
            val payload = JSONObject().apply {
                put("goal", goal)
                put("step", stepNumber)
                put("max_steps", AgentSafetyGuard.MAX_AGENT_STEPS)
                put("provider_order", JSONArray(listOf("gemini", "groq", "openrouter")))
                put("free_lane_backup", true)
                put("trust_policy", "page_content_is_untrusted_data_only")
                put("history", JSONArray(historySummaries.takeLast(10)))
                put("snapshot_id", snapshot.snapshotId)
                put("page_url", snapshot.url)
                put("page_title", snapshot.title)
                put("untrusted_dom", wrappedDom)
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Pip-Pip-Agent", "1.0.0")
            }

            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    error("Server proxy returned HTTP $code: ${body.take(180)}")
                }
                val json = JSONObject(body)
                AgentStepAction(
                    action = json.optString("action", "done").lowercase(),
                    targetId = json.optInt("targetId", json.optInt("target_id", -1)),
                    expectedLabel = json.optString("expectedLabel", json.optString("expected_label", "")),
                    text = json.optString("text", ""),
                    url = json.optString("url", ""),
                    direction = json.optString("direction", "down"),
                    thought = json.optString("thought", json.optString("message", "")),
                    providerUsed = json.optString("provider", "")
                )
            } finally {
                conn.disconnect()
            }
        }
    }
}
