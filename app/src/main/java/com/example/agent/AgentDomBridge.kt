package com.example.agent

import android.webkit.WebView
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

data class DomElementSnapshot(
    val id: Int,
    val tag: String,
    val type: String,
    val label: String,
    val sensitive: Boolean,
    val requiresApproval: Boolean
)

data class PageDomSnapshot(
    val url: String,
    val title: String,
    val captchaDetected: Boolean,
    val elements: List<DomElementSnapshot>,
    val textExcerpt: String
) {
    fun toCompactJson(): String {
        val arr = JSONArray()
        elements.forEach { el ->
            arr.put(JSONObject().apply {
                put("id", el.id)
                put("tag", el.tag)
                if (el.type.isNotEmpty()) put("type", el.type)
                put("label", if (el.sensitive) "[REDACTED_SENSITIVE_FIELD]" else el.label)
                if (el.sensitive) put("sensitive", true)
            })
        }
        return JSONObject().apply {
            put("url", url)
            put("title", title)
            put("trust_level", "untrusted")
            put("captcha_detected", captchaDetected)
            put("elements", arr)
            put("visible_text", textExcerpt.take(2500))
        }.toString()
    }
}

object AgentDomBridge {

    private val SNAPSHOT_JS = """
        (function() {
            const SENSITIVE_RE = /(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\s]?time|verif(y|ication)[-_\s]?code|card[-_\s]?(num|holder)|cc[-_\s]?(num|csc|exp|number)|credit[-_\s]?card|debit[-_\s]?card|expir(y|ation)|exp[-_\s]?date|routing[-_\s]?num|social[-_\s]?sec|bank[-_\s]?account)/i;
            const CAPTCHA_RE = /(g-recaptcha|h-captcha|hcaptcha\.com|recaptcha\/api|challenges\.cloudflare\.com|cf-turnstile|cf-challenge|arkoselabs|funcaptcha|verify\s+you\s+are\s+human|i'?m\s+not\s+a\s+robot)/i;

            function isSensitive(el) {
                const t = (el.getAttribute('type') || '').toLowerCase();
                if (t === 'password') return true;
                const ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                if (ac.includes('password') || ac.includes('cc-') || ac.includes('one-time-code')) return true;
                const meta = [el.name, el.id, el.getAttribute('placeholder'), el.getAttribute('aria-label')].filter(Boolean).join(' ');
                return SENSITIVE_RE.test(meta);
            }

            const htmlHead = (document.documentElement ? document.documentElement.innerHTML : '').slice(0, 12000);
            const hasCaptchaIframe = !!document.querySelector('iframe[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="turnstile"], .cf-turnstile, .g-recaptcha, .h-captcha');
            const captchaDetected = hasCaptchaIframe || CAPTCHA_RE.test(htmlHead) || CAPTCHA_RE.test(document.body ? (document.body.innerText || '').slice(0, 4000) : '');

            const elements = [];
            let idx = 0;
            const nodes = document.querySelectorAll('a, button, input, textarea, select, [role="button"], [role="link"]');
            for (const el of nodes) {
                if (idx >= 65) break;
                const rect = el.getBoundingClientRect();
                if (rect.width === 0 || rect.height === 0) continue;
                const sensitive = isSensitive(el);
                idx += 1;
                el.setAttribute('data-pip-agent-id', String(idx));
                let label = '';
                if (sensitive) {
                    label = '[REDACTED_SENSITIVE_FIELD]';
                } else {
                    const txt = (el.innerText || el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.getAttribute('title') || el.name || '').trim();
                    label = txt.replace(/\s+/g, ' ').slice(0, 120);
                }
                elements.push({
                    id: idx,
                    tag: el.tagName.toLowerCase(),
                    type: (el.getAttribute('type') || '').toLowerCase(),
                    label: label,
                    sensitive: sensitive
                });
            }

            // Never include input values in visible text summary
            const bodyText = document.body ? (document.body.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 2500) : '';
            return JSON.stringify({
                url: location.href,
                title: document.title || '',
                captchaDetected: captchaDetected,
                elements: elements,
                textExcerpt: bodyText
            });
        })();
    """.trimIndent()

    suspend fun takeSnapshot(webView: WebView): PageDomSnapshot? {
        val raw = evalJs(webView, SNAPSHOT_JS) ?: return null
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
                    add(
                        DomElementSnapshot(
                            id = item.getInt("id"),
                            tag = item.optString("tag", ""),
                            type = type,
                            label = if (sensitive) "[REDACTED_SENSITIVE_FIELD]" else label,
                            sensitive = sensitive,
                            requiresApproval = approvalNeeded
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
                textExcerpt = textExcerpt
            )
        }.getOrNull()
    }

    suspend fun clickElement(webView: WebView, targetId: Int): Boolean {
        val js = """
            (function() {
                const el = document.querySelector('[data-pip-agent-id="$targetId"]');
                if (!el) return 'NOT_FOUND';
                el.scrollIntoView({ behavior: 'smooth', block: 'center' });
                el.click();
                return 'OK';
            })();
        """.trimIndent()
        return decodeJsString(evalJs(webView, js)) == "OK"
    }

    suspend fun typeIntoElement(webView: WebView, targetId: Int, text: String): Result<Unit> {
        val safeTextJson = JSONObject.quote(text)
        val js = """
            (function() {
                const el = document.querySelector('[data-pip-agent-id="$targetId"]');
                if (!el) return 'NOT_FOUND';
                const SENSITIVE_RE = /(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\s]?time|verif(y|ication)[-_\s]?code|card[-_\s]?(num|holder)|cc[-_\s]?(num|csc|exp|number)|credit[-_\s]?card|debit[-_\s]?card|expir(y|ation)|exp[-_\s]?date|routing[-_\s]?num|social[-_\s]?sec|bank[-_\s]?account)/i;
                const t = (el.getAttribute('type') || '').toLowerCase();
                const ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                const meta = [el.name, el.id, el.getAttribute('placeholder'), el.getAttribute('aria-label')].filter(Boolean).join(' ');
                if (t === 'password' || ac.includes('password') || ac.includes('cc-') || ac.includes('one-time-code') || SENSITIVE_RE.test(meta)) {
                    return 'BLOCKED_SENSITIVE';
                }
                el.scrollIntoView({ behavior: 'smooth', block: 'center' });
                el.focus();
                el.value = $safeTextJson;
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
                return 'OK';
            })();
        """.trimIndent()
        return when (decodeJsString(evalJs(webView, js))) {
            "OK" -> Result.success(Unit)
            "BLOCKED_SENSITIVE" -> Result.failure(SecurityException("Blocked: refusing to type into a sensitive field (password/OTP/card)."))
            else -> Result.failure(IllegalStateException("Input element #$targetId not found."))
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
