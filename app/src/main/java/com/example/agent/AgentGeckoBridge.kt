package com.example.agent

import com.example.engine.GeckoEngine
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession
import java.util.concurrent.atomic.AtomicLong

/**
 * CSP-safe GeckoView bridge for Pip Pip Agent. Communicates over the built-in
 * pip_pip_gecko_bridge WebExtension native messaging port rather than eval().
 */
object AgentGeckoBridge {

    private val snapshotCounter = AtomicLong(System.currentTimeMillis() / 1000L)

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
                add(
                    DomElementSnapshot(
                        id = el.optInt("id"),
                        tag = el.optString("tag"),
                        type = el.optString("type"),
                        label = el.optString("label"),
                        sensitive = el.optBoolean("sensitive"),
                        requiresApproval = el.optBoolean("requiresApproval"),
                        role = el.optString("role"),
                        inViewport = el.optBoolean("inViewport", true),
                        disabled = el.optBoolean("disabled"),
                        required = el.optBoolean("required"),
                        checked = checked,
                        expanded = expanded,
                        hasValue = el.optBoolean("hasValue"),
                        options = options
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
            snapshotId = obj.optLong("snapshot_id", snapId)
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
        quietMs: Long = 500L
    ): AgentSafetyGuard.DomFingerprint? {
        val started = System.currentTimeMillis()
        var lastFp = captureFingerprint(session)
        var stableSince = System.currentTimeMillis()
        while (System.currentTimeMillis() - started < maxWaitMs) {
            delay(220L)
            val current = captureFingerprint(session) ?: continue
            if (lastFp != null &&
                current.url == lastFp.url &&
                current.elementCount == lastFp.elementCount &&
                current.textLength == lastFp.textLength &&
                current.scrollY == lastFp.scrollY &&
                current.scrollHeight == lastFp.scrollHeight
            ) {
                if (System.currentTimeMillis() - stableSince >= quietMs) {
                    return current
                }
            } else {
                lastFp = current
                stableSince = System.currentTimeMillis()
            }
        }
        return lastFp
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
