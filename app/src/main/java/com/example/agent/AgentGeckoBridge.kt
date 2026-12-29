package com.example.agent

import com.example.engine.GeckoEngine
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession
import java.util.concurrent.atomic.AtomicLong

data class DomStabilityOutcome(
    val fingerprint: AgentSafetyGuard.DomFingerprint?,
    val formErrors: List<String> = emptyList(),
    val toasts: List<String> = emptyList()
)

/**
 * CSP-safe GeckoView bridge for Pip Pip Agent. Communicates over the built-in
 * pip_pip_gecko_bridge WebExtension native messaging port rather than eval().
 */
object AgentGeckoBridge {

    private val snapshotCounter = AtomicLong(System.currentTimeMillis() / 1000L)

    private fun parseStringArray(arr: JSONArray?, limit: Int = 6): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length().coerceAtMost(limit)) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    suspend fun takeSnapshot(session: GeckoSession): PageDomSnapshot? {
        val snapId = snapshotCounter.incrementAndGet()
        val obj = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "snapshot",
            args = JSONObject().put("snapshotId", snapId)
        ) ?: return null

        val arr = obj.optJSONArray("elements") ?: JSONArray()
        val elements = buildList {
            for (i in 0 until arr.length()) {
                val el = arr.optJSONObject(i) ?: continue
                val optsArr = el.optJSONArray("options")
                val options = if (optsArr != null) {
                    buildList {
                        for (k in 0 until optsArr.length()) {
                            add(optsArr.optString(k))
                        }
                    }
                } else emptyList()
                val checked = if (el.has("checked")) el.optBoolean("checked") else null
                val expanded = if (el.has("expanded")) el.optBoolean("expanded") else null
                val sensitive = el.optBoolean("sensitive")
                add(
                    DomElementSnapshot(
                        id = el.optInt("id"),
                        tag = el.optString("tag"),
                        type = el.optString("type"),
                        label = el.optString("label"),
                        sensitive = sensitive,
                        requiresApproval = el.optBoolean("requiresApproval"),
                        role = el.optString("role"),
                        inViewport = el.optBoolean("inViewport", true),
                        disabled = el.optBoolean("disabled"),
                        required = el.optBoolean("required"),
                        checked = checked,
                        expanded = expanded,
                        hasValue = el.optBoolean("hasValue"),
                        options = options,
                        parentContext = if (sensitive) "" else el.optString("parentContext", "")
                    )
                )
            }
        }
        return PageDomSnapshot(
            url = obj.optString("url"),
            title = obj.optString("title"),
            captchaDetected = obj.optBoolean("captcha_detected"),
            elements = elements,
            textExcerpt = obj.optString("visible_text"),
            snapshotId = obj.optLong("snapshot_id", snapId),
            formErrors = parseStringArray(obj.optJSONArray("form_errors"), limit = 6),
            toasts = parseStringArray(obj.optJSONArray("toasts"), limit = 4)
        )
    }

    suspend fun captureFingerprint(session: GeckoSession): AgentSafetyGuard.DomFingerprint? {
        val obj = GeckoEngine.sendBridgeCommand(session, "fingerprint") ?: return null
        if (!obj.has("url")) return null
        return AgentSafetyGuard.DomFingerprint(
            url = obj.optString("url"),
            readyState = obj.optString("readyState", "complete"),
            elementCount = obj.optInt("elementCount"),
            textLength = obj.optInt("textLength"),
            scrollY = obj.optInt("scrollY"),
            scrollHeight = obj.optInt("scrollHeight")
        )
    }

    suspend fun waitForDomStable(
        session: GeckoSession,
        maxWaitMs: Long = 3500L,
        quietMs: Long = 450L
    ): AgentSafetyGuard.DomFingerprint? = waitForDomStableWithFeedback(session, maxWaitMs, quietMs).fingerprint

    suspend fun waitForDomStableWithFeedback(
        session: GeckoSession,
        maxWaitMs: Long = 3500L,
        quietMs: Long = 450L
    ): DomStabilityOutcome {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "wait_stable",
            args = JSONObject()
                .put("maxWaitMs", maxWaitMs)
                .put("quietMs", quietMs),
            timeoutMs = (maxWaitMs + 1500L).coerceAtMost(7500L)
        )
        if (res != null && res.has("url")) {
            return DomStabilityOutcome(
                fingerprint = AgentSafetyGuard.DomFingerprint(
                    url = res.optString("url"),
                    readyState = res.optString("readyState", "complete"),
                    elementCount = res.optInt("elementCount"),
                    textLength = res.optInt("textLength"),
                    scrollY = res.optInt("scrollY"),
                    scrollHeight = res.optInt("scrollHeight")
                ),
                formErrors = parseStringArray(res.optJSONArray("formErrors"), limit = 6),
                toasts = parseStringArray(res.optJSONArray("toasts"), limit = 4)
            )
        }
        // Fallback fingerprint capture if bridge timed out
        delay(220L)
        return DomStabilityOutcome(fingerprint = captureFingerprint(session))
    }

    suspend fun readPageClean(session: GeckoSession): ReadablePageContent? {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "read_page",
            timeoutMs = 5000L
        ) ?: return null
        val text = res.optString("text")
        if (text.isBlank()) return null
        return ReadablePageContent(
            url = res.optString("url"),
            title = res.optString("title"),
            text = text,
            chars = res.optInt("chars", text.length)
        )
    }

    suspend fun extractTables(session: GeckoSession): ExtractedTableData? {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "extract_tables",
            timeoutMs = 4500L
        ) ?: return null
        if (!res.optBoolean("found", false)) return null
        val headers = parseStringArray(res.optJSONArray("headers"), limit = 8)
        val rowsArr = res.optJSONArray("rows") ?: return null
        val rows = buildList {
            for (i in 0 until rowsArr.length().coerceAtMost(40)) {
                val r = rowsArr.optJSONArray(i) ?: continue
                val cells = buildList {
                    for (j in 0 until r.length().coerceAtMost(8)) {
                        add(r.optString(j, "").trim())
                    }
                }
                if (cells.any { it.isNotEmpty() }) add(cells)
            }
        }
        if (rows.isEmpty()) return null
        return ExtractedTableData(
            title = res.optString("title", "Extracted Data").ifBlank { "Extracted Data" },
            sourceUrl = res.optString("url", ""),
            headers = headers,
            rows = rows
        )
    }

    suspend fun setOverlayMarks(session: GeckoSession, visible: Boolean): Boolean {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "overlay_marks",
            args = JSONObject().put("visible", visible),
            timeoutMs = 2000L
        )
        return res?.optBoolean("ok", false) == true
    }

    suspend fun pressKey(
        session: GeckoSession,
        key: String,
        allowApprovedSubmit: Boolean = false
    ): DomActionStatus {
        if (!AgentSafetyGuard.isSafeKey(key)) return DomActionStatus.UnsupportedKey(key)
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "press_key",
            args = JSONObject()
                .put("key", key.trim().lowercase())
                .put("allowApprovedSubmit", allowApprovedSubmit)
        ) ?: return DomActionStatus.NotFound
        return parseStatus(res, requestedOption = key)
    }

    suspend fun scrollPage(session: GeckoSession, direction: String): Boolean {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "scroll",
            args = JSONObject().put("direction", direction.ifBlank { "down" })
        )
        return res?.optBoolean("ok", false) == true
    }

    suspend fun getInputLength(session: GeckoSession, targetId: Int): Int {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "input_length",
            args = JSONObject().put("targetId", targetId)
        ) ?: return -1
        return res.optInt("length", -1)
    }

    suspend fun dismissOverlays(session: GeckoSession): String? {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "dismiss_overlays",
            timeoutMs = 2000L
        ) ?: return null
        return if (res.optBoolean("dismissed", false)) {
            res.optString("label").ifBlank { "cookie banner" }
        } else {
            null
        }
    }

    suspend fun clickAtPoint(
        session: GeckoSession,
        normalizedX: Float,
        normalizedY: Float
    ): DomActionStatus {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "click_xy",
            args = JSONObject()
                .put("x", normalizedX.coerceIn(0f, 1f).toDouble())
                .put("y", normalizedY.coerceIn(0f, 1f).toDouble())
        ) ?: return DomActionStatus.NotFound
        return parseStatus(res, requestedOption = "")
    }

    suspend fun clickElementGuarded(
        session: GeckoSession,
        snapshotId: Long,
        targetId: Int,
        expectedLabel: String
    ): DomActionStatus {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "click",
            args = JSONObject()
                .put("snapshotId", snapshotId)
                .put("targetId", targetId)
                .put("expectedLabel", expectedLabel)
        ) ?: return DomActionStatus.NotFound
        return parseStatus(res, requestedOption = "")
    }

    suspend fun typeIntoElementGuarded(
        session: GeckoSession,
        snapshotId: Long,
        targetId: Int,
        text: String,
        expectedLabel: String
    ): DomActionStatus {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "type",
            args = JSONObject()
                .put("snapshotId", snapshotId)
                .put("targetId", targetId)
                .put("text", text)
                .put("expectedLabel", expectedLabel)
        ) ?: return DomActionStatus.NotFound
        return parseStatus(res, requestedOption = "")
    }

    suspend fun selectOptionGuarded(
        session: GeckoSession,
        snapshotId: Long,
        targetId: Int,
        valueOrLabel: String,
        expectedLabel: String
    ): DomActionStatus {
        val res = GeckoEngine.sendBridgeCommand(
            session = session,
            cmd = "select",
            args = JSONObject()
                .put("snapshotId", snapshotId)
                .put("targetId", targetId)
                .put("value", valueOrLabel)
                .put("expectedLabel", expectedLabel)
        ) ?: return DomActionStatus.NotFound
        return parseStatus(res, requestedOption = valueOrLabel)
    }

    private fun parseStatus(res: JSONObject, requestedOption: String): DomActionStatus {
        return when (res.optString("status")) {
            "OK" -> DomActionStatus.Success
            "STALE_SNAPSHOT" -> DomActionStatus.StaleSnapshot
            "DISABLED" -> DomActionStatus.Disabled
            "BLOCKED_SENSITIVE" -> DomActionStatus.BlockedSensitive(
                res.optString("reason", "Blocked: refusing to interact with a sensitive field.")
            )
            "APPROVAL_REQUIRED" -> DomActionStatus.ApprovalRequired(
                res.optString("label", "Submit")
            )
            "UNSUPPORTED_KEY" -> DomActionStatus.UnsupportedKey(requestedOption)
            "LABEL_MISMATCH" -> DomActionStatus.LabelMismatch(
                expected = res.optString("expected"),
                actual = res.optString("actual")
            )
            "OCCLUDED" -> DomActionStatus.Occluded(res.optString("blocker", "overlay"))
            "OPTION_NOT_FOUND" -> DomActionStatus.OptionNotFound(
                res.optString("requested", requestedOption)
            )
            else -> DomActionStatus.NotFound
        }
    }
}
