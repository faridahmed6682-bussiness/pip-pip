package com.example.agent

import android.webkit.WebView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

data class DomElementSnapshot(
    val id: Int,
    val tag: String,
    val type: String,
    val label: String,
    val sensitive: Boolean,
    val requiresApproval: Boolean,
    val role: String = "",
    val inViewport: Boolean = true,
    val disabled: Boolean = false,
    val required: Boolean = false,
    val checked: Boolean? = null,
    val expanded: Boolean? = null,
    val hasValue: Boolean = false,
    val options: List<String> = emptyList(),
    val parentContext: String = ""
)

data class PageDomSnapshot(
    val url: String,
    val title: String,
    val captchaDetected: Boolean,
    val elements: List<DomElementSnapshot>,
    val textExcerpt: String,
    val snapshotId: Long = 0L,
    val formErrors: List<String> = emptyList(),
    val toasts: List<String> = emptyList()
) {
    fun toCompactJson(): String {
        val arr = JSONArray()
        elements.forEach { el ->
            arr.put(JSONObject().apply {
                put("id", el.id)
                put("tag", el.tag)
                if (el.role.isNotEmpty() && el.role != el.tag) put("role", el.role)
                if (el.type.isNotEmpty()) put("type", el.type)
                put("label", if (el.sensitive) "[REDACTED_SENSITIVE_FIELD]" else el.label)
                if (el.sensitive) put("sensitive", true)
                if (!el.inViewport) put("inViewport", false)
                if (el.disabled) put("disabled", true)
                if (el.required) put("required", true)
                if (el.checked != null) put("checked", el.checked)
                if (el.expanded != null) put("expanded", el.expanded)
                if (el.hasValue && !el.sensitive) put("hasValue", true)
                if (el.parentContext.isNotBlank() && !el.sensitive) put("parentContext", el.parentContext)
                if (el.options.isNotEmpty() && !el.sensitive) {
                    put("options", JSONArray(el.options.take(15)))
                }
            })
        }
        return JSONObject().apply {
            put("snapshot_id", snapshotId)
            put("url", url)
            put("title", title)
            put("trust_level", "untrusted")
            put("captcha_detected", captchaDetected)
            if (formErrors.isNotEmpty()) put("form_errors", JSONArray(formErrors.take(6)))
            if (toasts.isNotEmpty()) put("toasts", JSONArray(toasts.take(4)))
            put("elements", arr)
            put("visible_text", textExcerpt.take(2500))
        }.toString()
    }

    /**
     * Compact accessibility-style ref lines (agent-browser / playwright-mcp pattern)
     * that drastically cut token usage and latency compared to full JSON per step.
     */
    fun toCompactRefText(maxTextChars: Int = 900): String = buildString {
        appendLine("snap:$snapshotId url:$url title:${title.take(80)} captcha:$captchaDetected")
        if (formErrors.isNotEmpty()) {
            append("form_errors: ")
            appendLine(formErrors.take(6).joinToString(" | ") { it.replace("\n", " ").take(90) })
        }
        if (toasts.isNotEmpty()) {
            append("toasts: ")
            appendLine(toasts.take(4).joinToString(" | ") { it.replace("\n", " ").take(90) })
        }
        elements.forEach { el ->
            val shortTag = when {
                el.role == "button" || el.tag == "button" -> "btn"
                el.tag == "a" || el.role == "link" -> "lnk"
                el.tag == "select" -> "sel"
                el.tag == "textarea" -> "txt"
                el.tag == "input" -> if (el.type.isNotEmpty()) "inp:${el.type}" else "inp"
                el.role.isNotEmpty() -> el.role
                else -> el.tag
            }
            val label = if (el.sensitive) "[REDACTED_SENSITIVE]" else el.label.replace("\n", " ").take(72)
            append("[").append(el.id).append("] ").append(shortTag).append(" \"").append(label).append("\"")
            if (el.parentContext.isNotBlank() && !el.sensitive) {
                append(" ctx=\"").append(el.parentContext.replace("\n", " ").take(36)).append("\"")
            }
            if (el.inViewport) append(" vp")
            if (el.disabled) append(" dis")
            if (el.required) append(" req")
            if (el.sensitive) append(" sens")
            if (el.requiresApproval) append(" appr")
            if (el.checked != null) append(if (el.checked) " chk" else " unchk")
            if (el.expanded != null) append(if (el.expanded) " exp" else " col")
            if (el.hasValue && !el.sensitive) append(" val")
            if (el.options.isNotEmpty() && !el.sensitive) {
                append(" opts=[").append(el.options.take(10).joinToString("|") { it.take(24) }).append("]")
            }
            append('\n')
        }
        if (textExcerpt.isNotBlank() && maxTextChars > 0) {
            append("---\n")
            append(textExcerpt.take(maxTextChars))
        }
    }.trimEnd()
}

sealed interface DomActionStatus {
    data object Success : DomActionStatus
    data object StaleSnapshot : DomActionStatus
    data object NotFound : DomActionStatus
    data object Disabled : DomActionStatus
    data class Occluded(val blocker: String) : DomActionStatus
    data class LabelMismatch(val expected: String, val actual: String) : DomActionStatus
    data class BlockedSensitive(val reason: String) : DomActionStatus
    data class OptionNotFound(val requested: String) : DomActionStatus
    data class ApprovalRequired(val label: String) : DomActionStatus
    data class UnsupportedKey(val key: String) : DomActionStatus
}

object AgentDomBridge {

    private val snapshotCounter = AtomicLong(System.currentTimeMillis() / 1000L)

    // Shared JS helpers: cross shadowRoot/same-origin iframe traversal, sensitivity guard,
    // label extraction, visibility check, and hit-test occlusion check.
    private const val SHARED_HELPERS_JS = """
        const SENSITIVE_RE = /(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\s]?time|verif(y|ication)[-_\s]?code|card[-_\s]?(num|holder)|cc[-_\s]?(num|csc|exp|number)|credit[-_\s]?card|debit[-_\s]?card|expir(y|ation)|exp[-_\s]?date|routing[-_\s]?num|social[-_\s]?sec|bank[-_\s]?account)/i;

        function collectRoots(root, out, depth) {
            if (!root || depth > 4) return;
            out.push(root);
            let all;
            try { all = root.querySelectorAll('*'); } catch (_) { return; }
            for (let i = 0; i < all.length; i++) {
                const el = all[i];
                if (el.shadowRoot) {
                    collectRoots(el.shadowRoot, out, depth + 1);
                }
                if (el.tagName === 'IFRAME') {
                    try {
                        const doc = el.contentDocument;
                        if (doc && doc.documentElement) {
                            collectRoots(doc, out, depth + 1);
                        }
                    } catch (_) { /* cross-origin iframe skipped safely */ }
                }
            }
        }

        function findPipAgentElement(id) {
            const roots = [];
            collectRoots(document, roots, 0);
            const selector = '[data-pip-agent-id="' + String(id) + '"]';
            for (const r of roots) {
                try {
                    const hit = r.querySelector(selector);
                    if (hit) return hit;
                } catch (_) {}
            }
            return null;
        }

        function getAccessibleLabel(el) {
            if (!el) return '';
            const ownerDoc = el.ownerDocument || document;
            let raw = el.getAttribute('aria-label') || '';
            if (!raw) {
                const labelledBy = el.getAttribute('aria-labelledby');
                if (labelledBy) {
                    raw = labelledBy.split(/\s+/).map(function(id) {
                        const node = ownerDoc.getElementById(id);
                        return node ? (node.innerText || node.textContent || '') : '';
                    }).filter(Boolean).join(' ');
                }
            }
            if (!raw && el.id && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT')) {
                try {
                    const lbl = ownerDoc.querySelector('label[for="' + CSS.escape(el.id) + '"]');
                    if (lbl) raw = lbl.innerText || lbl.textContent || '';
                } catch (_) {}
            }
            if (!raw && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT')) {
                const parentLabel = el.closest ? el.closest('label') : null;
                if (parentLabel) raw = parentLabel.innerText || parentLabel.textContent || '';
            }
            if (!raw && el.tagName !== 'INPUT' && el.tagName !== 'TEXTAREA' && el.tagName !== 'SELECT') {
                raw = el.innerText || el.textContent || '';
            }
            if (!raw) {
                raw = el.getAttribute('placeholder') || el.getAttribute('title') || el.getAttribute('alt') || el.name || el.id || '';
            }
            return String(raw).replace(/\s+/g, ' ').trim().slice(0, 120);
        }

        function isSensitive(el) {
            if (!el) return false;
            const t = (el.getAttribute('type') || '').toLowerCase();
            if (t === 'password') return true;
            const ac = (el.getAttribute('autocomplete') || '').toLowerCase();
            if (ac.includes('password') || ac.includes('cc-') || ac.includes('one-time-code')) return true;
            const meta = [el.name, el.id, el.getAttribute('placeholder'), el.getAttribute('aria-label'), getAccessibleLabel(el)].filter(Boolean).join(' ');
            return SENSITIVE_RE.test(meta);
        }

        function isElementVisible(el) {
            if (!el || !el.isConnected) return false;
            try {
                if (typeof el.checkVisibility === 'function') {
                    if (!el.checkVisibility({ checkOpacity: true, checkVisibilityCSS: true })) return false;
                }
            } catch (_) {}
            const rect = el.getBoundingClientRect();
            if (rect.width <= 0 || rect.height <= 0) return false;
            try {
                const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                const cs = win.getComputedStyle(el);
                if (!cs || cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity || '1') <= 0.05) {
                    return false;
                }
            } catch (_) {}
            return true;
        }

        function isElementDisabled(el) {
            if (!el) return true;
            if (el.disabled === true) return true;
            const ad = (el.getAttribute('aria-disabled') || '').toLowerCase();
            if (ad === 'true') return true;
            return false;
        }

        function checkOcclusion(el) {
            const rect = el.getBoundingClientRect();
            const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
            const vw = win.innerWidth || document.documentElement.clientWidth || 0;
            const vh = win.innerHeight || document.documentElement.clientHeight || 0;
            const cx = Math.min(Math.max(rect.left + rect.width / 2, 1), Math.max(vw - 1, 1));
            const cy = Math.min(Math.max(rect.top + rect.height / 2, 1), Math.max(vh - 1, 1));

            const rootNode = el.getRootNode ? el.getRootNode() : el.ownerDocument;
            const hitHost = (rootNode && typeof rootNode.elementFromPoint === 'function') ? rootNode : (el.ownerDocument || document);
            let topEl = null;
            try { topEl = hitHost.elementFromPoint(cx, cy); } catch (_) { topEl = null; }
            if (!topEl) return { ok: true, cx: cx, cy: cy, blocker: '' };
            if (topEl === el || el.contains(topEl) || topEl.contains(el)) {
                return { ok: true, cx: cx, cy: cy, blocker: '' };
            }
            const tag = (topEl.tagName || 'overlay').toLowerCase();
            const txt = String(topEl.getAttribute('aria-label') || topEl.innerText || topEl.id || topEl.className || '')
                .replace(/\s+/g, ' ').trim().slice(0, 60);
            return { ok: false, cx: cx, cy: cy, blocker: tag + (txt ? ' "' + txt + '"' : '') };
        }

        function checkSnapshotFreshness(el, expectedSnapId) {
            if (!el) return 'NOT_FOUND';
            if (expectedSnapId > 0) {
                const winSnap = Number(window.__pipPipSnapshotId || 0);
                const elSnap = Number(el.getAttribute('data-pip-snap-id') || 0);
                if (winSnap !== expectedSnapId || elSnap !== expectedSnapId) {
                    return 'STALE_SNAPSHOT';
                }
            }
            return 'OK';
        }
    """

    private fun buildSnapshotJs(snapshotId: Long): String = """
        (function() {
            const CAPTCHA_RE = /(g-recaptcha|h-captcha|hcaptcha\.com|recaptcha\/api|challenges\.cloudflare\.com|cf-turnstile|cf-challenge|arkoselabs|funcaptcha|verify\s+you\s+are\s+human|i'?m\s+not\s+a\s+robot)/i;
            $SHARED_HELPERS_JS

            const SNAP_ID = $snapshotId;
            window.__pipPipSnapshotId = SNAP_ID;

            const htmlHead = (document.documentElement ? document.documentElement.innerHTML : '').slice(0, 12000);
            const hasCaptchaIframe = !!document.querySelector('iframe[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="turnstile"], .cf-turnstile, .g-recaptcha, .h-captcha');
            let captchaDetected = hasCaptchaIframe || CAPTCHA_RE.test(htmlHead) || CAPTCHA_RE.test(document.body ? (document.body.innerText || '').slice(0, 4000) : '');

            const roots = [];
            collectRoots(document, roots, 0);

            const SEMANTIC_SEL = 'a, button, input, textarea, select, [role="button"], [role="link"], [role="menuitem"], [role="tab"], [role="checkbox"], [role="radio"], [role="option"], [role="switch"], [role="combobox"], [contenteditable="true"], [onclick], [tabindex]';
            const inViewportCandidates = [];
            const offscreenCandidates = [];
            const seen = new Set();

            function isInViewport(el) {
                const rect = el.getBoundingClientRect();
                const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                const vw = win.innerWidth || document.documentElement.clientWidth || 0;
                const vh = win.innerHeight || document.documentElement.clientHeight || 0;
                return rect.bottom > 0 && rect.right > 0 && rect.top < vh && rect.left < vw;
            }

            function collectCandidate(el) {
                if (seen.has(el)) return;
                const tag = (el.tagName || '').toLowerCase();
                if (tag === 'input' && (el.getAttribute('type') || '').toLowerCase() === 'hidden') return;
                const tbAttr = el.getAttribute('tabindex');
                const isOnlyTabIndex = tbAttr !== null && !el.matches('a, button, input, textarea, select, [role], [onclick], [contenteditable="true"]');
                if (isOnlyTabIndex && parseInt(tbAttr, 10) < 0) return;
                if (!isElementVisible(el)) return;
                seen.add(el);
                if (isInViewport(el)) {
                    inViewportCandidates.push(el);
                } else {
                    offscreenCandidates.push(el);
                }
            }

            for (const root of roots) {
                if (root !== document && !captchaDetected) {
                    try {
                        if (root.querySelector && root.querySelector('.cf-turnstile, .g-recaptcha, .h-captcha')) {
                            captchaDetected = true;
                        }
                    } catch (_) {}
                }
                let nodes = [];
                try { nodes = root.querySelectorAll(SEMANTIC_SEL); } catch (_) { continue; }
                for (let i = 0; i < nodes.length; i++) {
                    collectCandidate(nodes[i]);
                }

                // Catch custom clickable div/span widgets marked cursor:pointer with no nested semantic child
                let pointerScan = [];
                try { pointerScan = root.querySelectorAll('div, span, li'); } catch (_) { continue; }
                const scanLimit = Math.min(pointerScan.length, 450);
                for (let i = 0; i < scanLimit; i++) {
                    const el = pointerScan[i];
                    if (seen.has(el)) continue;
                    const rect = el.getBoundingClientRect();
                    if (rect.width < 16 || rect.height < 16 || rect.width > 560 || rect.height > 200) continue;
                    try {
                        if (el.querySelector && el.querySelector('a, button, input, select, textarea')) continue;
                        const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                        const cs = win.getComputedStyle(el);
                        if (cs && cs.cursor === 'pointer' && (el.innerText || '').trim().length > 0) {
                            collectCandidate(el);
                        }
                    } catch (_) {}
                }
            }

            const ordered = inViewportCandidates.concat(offscreenCandidates).slice(0, 90);
            const elements = [];
            for (let i = 0; i < ordered.length; i++) {
                const el = ordered[i];
                const idx = i + 1;
                const tag = (el.tagName || '').toLowerCase();
                const type = (el.getAttribute('type') || '').toLowerCase();
                const role = (el.getAttribute('role') || '').toLowerCase();
                const sensitive = isSensitive(el);

                el.setAttribute('data-pip-agent-id', String(idx));
                el.setAttribute('data-pip-snap-id', String(SNAP_ID));

                const label = sensitive ? '[REDACTED_SENSITIVE_FIELD]' : getAccessibleLabel(el);
                const disabled = isElementDisabled(el);
                const required = !!el.required || el.getAttribute('aria-required') === 'true';
                const checked = (type === 'checkbox' || type === 'radio')
                    ? !!el.checked
                    : (el.hasAttribute('aria-checked') ? el.getAttribute('aria-checked') === 'true' : null);
                const expanded = el.hasAttribute('aria-expanded')
                    ? el.getAttribute('aria-expanded') === 'true'
                    : null;
                const hasValue = !sensitive && (tag === 'input' || tag === 'textarea' || tag === 'select') && String(el.value || '').length > 0;
                const options = [];
                if (!sensitive && tag === 'select' && el.options) {
                    const maxOpts = Math.min(el.options.length, 15);
                    for (let j = 0; j < maxOpts; j++) {
                        const opt = el.options[j];
                        const optLabel = String(opt.text || opt.value || '').replace(/\s+/g, ' ').trim().slice(0, 60);
                        if (optLabel) options.push(optLabel);
                    }
                }

                elements.push({
                    id: idx,
                    tag: tag,
                    type: type,
                    role: role,
                    label: label,
                    sensitive: sensitive,
                    inViewport: isInViewport(el),
                    disabled: disabled,
                    required: required,
                    checked: checked,
                    expanded: expanded,
                    hasValue: hasValue,
                    options: options
                });
            }

            // Never include input values in visible text summary
            const bodyText = document.body ? (document.body.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 2500) : '';
            return JSON.stringify({
                snapshotId: SNAP_ID,
                url: location.href,
                title: document.title || '',
                captchaDetected: captchaDetected,
                elements: elements,
                textExcerpt: bodyText
            });
        })();
    """.trimIndent()

    private val FINGERPRINT_JS = """
        (function() {
            $SHARED_HELPERS_JS
            const roots = [];
            collectRoots(document, roots, 0);
            let elementCount = 0;
            for (const r of roots) {
                try {
                    elementCount += r.querySelectorAll('a, button, input, textarea, select, [role="button"], [role="link"], [role="tab"], [role="menuitem"]').length;
                } catch (_) {}
            }
            const bodyTextLen = document.body ? (document.body.innerText || '').length : 0;
            const docEl = document.documentElement;
            const scrollY = Math.round(window.scrollY || (docEl ? docEl.scrollTop : 0) || 0);
            const scrollHeight = Math.round((docEl ? docEl.scrollHeight : 0) || (document.body ? document.body.scrollHeight : 0) || 0);
            return JSON.stringify({
                url: location.href || '',
                readyState: document.readyState || '',
                elementCount: elementCount,
                textLength: bodyTextLen,
                scrollY: scrollY,
                scrollHeight: scrollHeight
            });
        })();
    """.trimIndent()

    suspend fun takeSnapshot(webView: WebView): PageDomSnapshot? {
        val nextSnapshotId = snapshotCounter.incrementAndGet()
        val raw = evalJs(webView, buildSnapshotJs(nextSnapshotId)) ?: return null
        val jsonStr = decodeJsString(raw)
        if (jsonStr.isBlank()) return null
        return runCatching {
            val o = JSONObject(jsonStr)
            val arr = o.optJSONArray("elements") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val label = item.optString("label", "")
                    val type = item.optString("type", "")
                    val sensitive = item.optBoolean("sensitive", false) ||
                        AgentSafetyGuard.isSensitiveField(type = type, ariaLabel = label)
                    val approvalNeeded = !sensitive &&
                        AgentSafetyGuard.evaluateApprovalRequirement("click", label) != null
                    val optsArr = item.optJSONArray("options")
                    val opts = buildList {
                        if (!sensitive && optsArr != null) {
                            for (j in 0 until optsArr.length()) {
                                val opt = optsArr.optString(j, "")
                                if (opt.isNotBlank()) add(opt)
                            }
                        }
                    }
                    val checked = if (item.isNull("checked")) null else item.optBoolean("checked")
                    val expanded = if (item.isNull("expanded")) null else item.optBoolean("expanded")
                    add(
                        DomElementSnapshot(
                            id = item.getInt("id"),
                            tag = item.optString("tag", ""),
                            type = type,
                            label = if (sensitive) "[REDACTED_SENSITIVE_FIELD]" else label,
                            sensitive = sensitive,
                            requiresApproval = approvalNeeded,
                            role = item.optString("role", ""),
                            inViewport = item.optBoolean("inViewport", true),
                            disabled = item.optBoolean("disabled", false),
                            required = item.optBoolean("required", false),
                            checked = checked,
                            expanded = expanded,
                            hasValue = !sensitive && item.optBoolean("hasValue", false),
                            options = opts
                        )
                    )
                }
            }
            val textExcerpt = o.optString("textExcerpt", "")
            val captcha = o.optBoolean("captchaDetected", false) ||
                AgentSafetyGuard.detectCaptcha(textExcerpt)
            PageDomSnapshot(
                url = o.optString("url", ""),
                title = o.optString("title", ""),
                captchaDetected = captcha,
                elements = list,
                textExcerpt = textExcerpt,
                snapshotId = o.optLong("snapshotId", nextSnapshotId)
            )
        }.getOrNull()
    }

    suspend fun captureFingerprint(webView: WebView): AgentSafetyGuard.DomFingerprint? {
        val raw = evalJs(webView, FINGERPRINT_JS) ?: return null
        val jsonStr = decodeJsString(raw)
        if (jsonStr.isBlank()) return null
        return runCatching {
            val o = JSONObject(jsonStr)
            AgentSafetyGuard.DomFingerprint(
                url = o.optString("url", ""),
                readyState = o.optString("readyState", ""),
                elementCount = o.optInt("elementCount", 0),
                textLength = o.optInt("textLength", 0),
                scrollY = o.optInt("scrollY", 0),
                scrollHeight = o.optInt("scrollHeight", 0)
            )
        }.getOrNull()
    }

    /**
     * Polls until document.readyState is 'complete' and the compact DOM fingerprint stays
     * unchanged for [quietMs], capped by [maxWaitMs]. Cancellation-safe for the Stop button.
     */
    suspend fun waitForDomStable(
        webView: WebView,
        maxWaitMs: Long = 4000L,
        quietMs: Long = 550L,
        pollMs: Long = 200L
    ): AgentSafetyGuard.DomFingerprint? {
        val startMs = System.currentTimeMillis()
        var lastFp: AgentSafetyGuard.DomFingerprint? = captureFingerprint(webView)
        var lastChangeMs = startMs

        while (System.currentTimeMillis() - startMs < maxWaitMs) {
            delay(pollMs)
            val current = captureFingerprint(webView) ?: continue
            val now = System.currentTimeMillis()
            if (current != lastFp) {
                lastFp = current
                lastChangeMs = now
            } else if (current.readyState == "complete" && (now - lastChangeMs) >= quietMs) {
                return current
            }
        }
        return lastFp
    }

    /**
     * Verifies snapshot freshness and live accessible label before executing any DOM action.
     */
    private suspend fun verifyLiveElementLabel(
        webView: WebView,
        snapshotId: Long,
        targetId: Int,
        expectedLabel: String
    ): DomActionStatus {
        if (expectedLabel.isBlank() && snapshotId <= 0L) return DomActionStatus.Success
        val js = """
            (function() {
                $SHARED_HELPERS_JS
                const el = findPipAgentElement($targetId);
                const fresh = checkSnapshotFreshness(el, $snapshotId);
                if (fresh !== 'OK') return JSON.stringify({ status: fresh });
                if (isSensitive(el)) return JSON.stringify({ status: 'SENSITIVE' });
                return JSON.stringify({ status: 'OK', label: getAccessibleLabel(el) });
            })();
        """.trimIndent()
        val raw = decodeJsString(evalJs(webView, js))
        if (raw.isBlank()) return DomActionStatus.NotFound
        return runCatching {
            val o = JSONObject(raw)
            when (o.optString("status")) {
                "STALE_SNAPSHOT" -> DomActionStatus.StaleSnapshot
                "NOT_FOUND" -> DomActionStatus.NotFound
                "SENSITIVE" -> DomActionStatus.BlockedSensitive("Blocked: sensitive field (password/OTP/card).")
                "OK" -> {
                    val liveLabel = o.optString("label", "")
                    if (AgentSafetyGuard.matchesExpectedLabel(expectedLabel, liveLabel)) {
                        DomActionStatus.Success
                    } else {
                        DomActionStatus.LabelMismatch(expected = expectedLabel, actual = liveLabel)
                    }
                }
                else -> DomActionStatus.NotFound
            }
        }.getOrDefault(DomActionStatus.NotFound)
    }

    /**
     * Returns input length for non-sensitive fields only (never returns field text).
     * Returns -1 when the element is sensitive.
     */
    suspend fun getInputLength(webView: WebView, targetId: Int): Int? {
        val js = """
            (function() {
                $SHARED_HELPERS_JS
                const el = findPipAgentElement($targetId);
                if (!el) return 'NOT_FOUND';
                if (isSensitive(el)) return '-1';
                const val = (typeof el.value === 'string') ? el.value : (el.textContent || '');
                return String(val.length);
            })();
        """.trimIndent()
        val decoded = decodeJsString(evalJs(webView, js))
        return decoded.toIntOrNull()
    }

    /**
     * Pre-flight guarded SPA-safe click:
     *  1. Snapshot freshness check (prevents stale DOM clicks).
     *  2. Expected label verification (prevents misclicks after re-renders).
     *  3. Visibility & disabled actionability check.
     *  4. elementFromPoint() occlusion check (blocks clicking through cookie banners/modals).
     *  5. Pointer/mouse sequence dispatch for React/Vue/SPA compatibility.
     */
    suspend fun clickElementGuarded(
        webView: WebView,
        snapshotId: Long,
        targetId: Int,
        expectedLabel: String = ""
    ): DomActionStatus {
        val guard = verifyLiveElementLabel(webView, snapshotId, targetId, expectedLabel)
        if (guard !is DomActionStatus.Success) return guard

        val js = """
            (function() {
                $SHARED_HELPERS_JS
                const el = findPipAgentElement($targetId);
                const fresh = checkSnapshotFreshness(el, $snapshotId);
                if (fresh !== 'OK') return fresh;
                if (isElementDisabled(el)) return 'DISABLED';

                el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'center' });
                if (!isElementVisible(el)) return 'NOT_FOUND';

                const hit = checkOcclusion(el);
                if (!hit.ok) return 'OCCLUDED:' + hit.blocker;

                const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                const eventOpts = { bubbles: true, cancelable: true, view: win, clientX: hit.cx, clientY: hit.cy, button: 0 };
                try {
                    if (typeof win.PointerEvent === 'function') {
                        el.dispatchEvent(new win.PointerEvent('pointerdown', Object.assign({ pointerId: 1, pointerType: 'touch' }, eventOpts)));
                    }
                    el.dispatchEvent(new win.MouseEvent('mousedown', eventOpts));
                    if (typeof el.focus === 'function') el.focus();
                    if (typeof win.PointerEvent === 'function') {
                        el.dispatchEvent(new win.PointerEvent('pointerup', Object.assign({ pointerId: 1, pointerType: 'touch' }, eventOpts)));
                    }
                    el.dispatchEvent(new win.MouseEvent('mouseup', eventOpts));
                    el.dispatchEvent(new win.MouseEvent('click', eventOpts));
                } catch (_) {
                    el.click();
                }
                return 'OK';
            })();
        """.trimIndent()
        return parseActionStatus(decodeJsString(evalJs(webView, js)), requestedOption = "")
    }

    /**
     * Pre-flight guarded SPA-safe text input using native prototype value setters
     * so React, Next.js, and Vue controlled inputs keep the typed value on submit.
     */
    suspend fun typeIntoElementGuarded(
        webView: WebView,
        snapshotId: Long,
        targetId: Int,
        text: String,
        expectedLabel: String = ""
    ): DomActionStatus {
        val guard = verifyLiveElementLabel(webView, snapshotId, targetId, expectedLabel)
        if (guard !is DomActionStatus.Success) return guard

        val safeTextJson = JSONObject.quote(text)
        val js = """
            (function() {
                $SHARED_HELPERS_JS
                const el = findPipAgentElement($targetId);
                const fresh = checkSnapshotFreshness(el, $snapshotId);
                if (fresh !== 'OK') return fresh;
                if (isSensitive(el)) return 'BLOCKED_SENSITIVE';
                if (isElementDisabled(el)) return 'DISABLED';

                el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'center' });
                if (!isElementVisible(el)) return 'NOT_FOUND';

                const hit = checkOcclusion(el);
                if (!hit.ok) return 'OCCLUDED:' + hit.blocker;

                const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                el.focus();
                if (el.isContentEditable) {
                    el.textContent = $safeTextJson;
                } else {
                    const tag = (el.tagName || '').toUpperCase();
                    const proto = tag === 'TEXTAREA' ? win.HTMLTextAreaElement.prototype : win.HTMLInputElement.prototype;
                    const setter = proto && Object.getOwnPropertyDescriptor(proto, 'value')?.set;
                    if (setter) {
                        setter.call(el, $safeTextJson);
                    } else {
                        el.value = $safeTextJson;
                    }
                }
                try {
                    el.dispatchEvent(new win.InputEvent('input', { bubbles: true, inputType: 'insertText', data: $safeTextJson }));
                } catch (_) {
                    el.dispatchEvent(new win.Event('input', { bubbles: true }));
                }
                el.dispatchEvent(new win.Event('change', { bubbles: true }));
                return 'OK';
            })();
        """.trimIndent()
        return parseActionStatus(decodeJsString(evalJs(webView, js)), requestedOption = "")
    }

    /**
     * Selects an option inside a native non-sensitive <select> dropdown by exact or partial match.
     */
    suspend fun selectOptionGuarded(
        webView: WebView,
        snapshotId: Long,
        targetId: Int,
        valueOrLabel: String,
        expectedLabel: String = ""
    ): DomActionStatus {
        val guard = verifyLiveElementLabel(webView, snapshotId, targetId, expectedLabel)
        if (guard !is DomActionStatus.Success) return guard

        val safeOptJson = JSONObject.quote(valueOrLabel)
        val js = """
            (function() {
                $SHARED_HELPERS_JS
                const el = findPipAgentElement($targetId);
                const fresh = checkSnapshotFreshness(el, $snapshotId);
                if (fresh !== 'OK') return fresh;
                if (isSensitive(el)) return 'BLOCKED_SENSITIVE';
                if (isElementDisabled(el)) return 'DISABLED';
                if ((el.tagName || '').toUpperCase() !== 'SELECT' || !el.options) return 'OPTION_NOT_FOUND';

                el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'center' });
                const wanted = String($safeOptJson).trim().toLowerCase();
                let match = null;
                for (let i = 0; i < el.options.length; i++) {
                    const o = el.options[i];
                    if (String(o.value || '').trim().toLowerCase() === wanted || String(o.text || '').trim().toLowerCase() === wanted) {
                        match = o;
                        break;
                    }
                }
                if (!match) {
                    for (let i = 0; i < el.options.length; i++) {
                        const o = el.options[i];
                        if (String(o.text || '').trim().toLowerCase().includes(wanted)) {
                            match = o;
                            break;
                        }
                    }
                }
                if (!match) return 'OPTION_NOT_FOUND';

                const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                const setter = win.HTMLSelectElement && Object.getOwnPropertyDescriptor(win.HTMLSelectElement.prototype, 'value')?.set;
                if (setter) {
                    setter.call(el, match.value);
                } else {
                    el.value = match.value;
                }
                el.dispatchEvent(new win.Event('input', { bubbles: true }));
                el.dispatchEvent(new win.Event('change', { bubbles: true }));
                return 'OK';
            })();
        """.trimIndent()
        return parseActionStatus(decodeJsString(evalJs(webView, js)), requestedOption = valueOrLabel)
    }

    private fun parseActionStatus(raw: String, requestedOption: String): DomActionStatus {
        return when {
            raw == "OK" -> DomActionStatus.Success
            raw == "STALE_SNAPSHOT" -> DomActionStatus.StaleSnapshot
            raw == "DISABLED" -> DomActionStatus.Disabled
            raw == "BLOCKED_SENSITIVE" -> DomActionStatus.BlockedSensitive("Blocked: refusing to type into a sensitive field (password/OTP/card).")
            raw == "OPTION_NOT_FOUND" -> DomActionStatus.OptionNotFound(requestedOption)
            raw.startsWith("OCCLUDED:") -> DomActionStatus.Occluded(raw.removePrefix("OCCLUDED:").ifBlank { "overlay" })
            else -> DomActionStatus.NotFound
        }
    }

    suspend fun scrollPage(webView: WebView, direction: String, amountPx: Int = 520): Boolean {
        val delta = if (direction.equals("up", ignoreCase = true)) -amountPx else amountPx
        val js = "window.scrollBy({ top: $delta, behavior: 'smooth' }); 'OK';"
        return decodeJsString(evalJs(webView, js)) == "OK"
    }

    private suspend fun evalJs(webView: WebView, script: String): String? {
        return suspendCancellableCoroutine { cont ->
            webView.evaluateJavascript(script) { value ->
                if (cont.isActive) cont.resume(value)
            }
        }
    }

    private fun decodeJsString(raw: String?): String {
        if (raw == null || raw == "null") return ""
        return runCatching {
            JSONArray("[$raw]").getString(0)
        }.getOrDefault(raw.trim('"'))
    }
}
