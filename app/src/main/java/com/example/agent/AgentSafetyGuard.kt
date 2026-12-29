package com.example.agent

/**
 * Pure Kotlin safety guard enforcing every Pip Pip Agent security invariant in code:
 *  1. Hard max 25 steps per agent run.
 *  2. Never read or type into password, OTP, PIN, or payment card fields.
 *  3. Detect CAPTCHA challenges and immediately hand over to the human user.
 *  4. Require explicit Approval Card before pay, send, or delete actions.
 *  5. Treat all page text strictly as untrusted data inside nonce-tagged boundaries.
 *  6. Allow only http:// and https:// URLs for agent navigation.
 */
object AgentSafetyGuard {

    const val MAX_AGENT_STEPS = 25

    private val SENSITIVE_FIELD_REGEX = Regex(
        pattern = "(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\\s]?time|verif(y|ication)[-\\s_]?code|card[-_\\s]?(num|holder)|cc[-_\\s]?(num|csc|exp|number)|credit[-_\\s]?card|debit[-_\\s]?card|expir(y|ation)|exp[-_\\s]?date|routing[-_\\s]?num|social[-_\\s]?sec|bank[-_\\s]?account|পাসওয়ার্ড|পাসওয়ার্ড|ওটিপি|পিন|কার্ড\\s*নম্বর|সিভিভি)",
        option = RegexOption.IGNORE_CASE
    )

    private val CAPTCHA_REGEX = Regex(
        pattern = "(g-recaptcha|h-captcha|hcaptcha\\.com|recaptcha/api|challenges\\.cloudflare\\.com|cf-turnstile|cf-challenge|arkoselabs|funcaptcha|verify\\s+you\\s+are\\s+human|i'?m\\s+not\\s+a\\s+robot|complete\\s+the\\s+security\\s+check|prove\\s+you\\s+are\\s+human|আপনি\\s+মানুষ\\s+কিনা)",
        option = RegexOption.IGNORE_CASE
    )

    private val PAY_ACTION_REGEX = Regex(
        pattern = "(\\b(pay|pay\\s+now|checkout|check\\s+out|purchase|buy\\s+now|place\\s+order|confirm\\s+order|complete\\s+purchase|subscribe|charge\\s+card|transfer\\s+money|wire\\s+transfer|submit\\s+payment)\\b|পেমেন্ট|পরিশোধ|কিনুন|অর্ডার\\s*করুন|টাকা\\s*পাঠান|ট্রান্সফার|উইথড্র)",
        option = RegexOption.IGNORE_CASE
    )

    private val SEND_ACTION_REGEX = Regex(
        pattern = "(\\b(send\\s+message|send\\s+email|submit\\s+form|submit\\s+application|final\\s+submit|apply\\s+now|post\\s+comment|publish|reply|tweet|send\\s+now)\\b|টাকা\\s*পাঠান|আবেদন\\s*জমা|জমা\\s*দিন|পোস্ট\\s*করুন)",
        option = RegexOption.IGNORE_CASE
    )

    private val DELETE_ACTION_REGEX = Regex(
        pattern = "(\\b(delete|remove\\s+account|delete\\s+account|deactivate|permanently\\s+remove|wipe|erase|cancel\\s+subscription|unsubscribe\\s+all|drop\\s+table|revoke\\s+all)\\b|মুছে\\s*ফেলুন|ডিলিট|একাউন্ট\\s*বন্ধ|অ্যাকাউন্ট\\s*মুছুন|নিষ্ক্রিয়)",
        option = RegexOption.IGNORE_CASE
    )

    val ALLOWED_KEYS = setOf("enter", "escape", "tab", "backspace", "arrowdown", "arrowup")

    fun isSafeKey(key: String): Boolean = key.trim().lowercase() in ALLOWED_KEYS

    enum class RiskCategory(val label: String) {
        PAY("Payment / Purchase"),
        SEND("Send / Publish"),
        DELETE("Delete / Destructive")
    }

    data class ApprovalRequirement(
        val category: RiskCategory,
        val reason: String
    )

    fun isStepAllowed(currentStep: Int): Boolean {
        return currentStep in 1..MAX_AGENT_STEPS
    }

    fun isSensitiveField(
        type: String,
        name: String = "",
        id: String = "",
        autocomplete: String = "",
        placeholder: String = "",
        ariaLabel: String = "",
        surroundingLabel: String = ""
    ): Boolean {
        val normType = type.trim().lowercase()
        if (normType == "password") return true

        val normAc = autocomplete.trim().lowercase()
        if (normAc.contains("password") || normAc.contains("cc-") || normAc.contains("one-time-code")) {
            return true
        }

        val combined = listOf(name, id, placeholder, ariaLabel, surroundingLabel)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return SENSITIVE_FIELD_REGEX.containsMatchIn(combined)
    }

    fun detectCaptcha(pageMetadataAndText: String): Boolean {
        if (pageMetadataAndText.isBlank()) return false
        return CAPTCHA_REGEX.containsMatchIn(pageMetadataAndText)
    }

    fun evaluateApprovalRequirement(
        action: String,
        targetLabel: String,
        targetUrl: String = ""
    ): ApprovalRequirement? {
        val normAction = action.trim().lowercase()
        if (normAction == "scroll" || normAction == "dom_snapshot" || normAction == "done" || normAction == "handoff") {
            return null
        }

        val combined = "$targetLabel $targetUrl"
        return when {
            PAY_ACTION_REGEX.containsMatchIn(combined) ->
                ApprovalRequirement(
                    category = RiskCategory.PAY,
                    reason = "This action may trigger a payment, purchase, or transfer."
                )
            DELETE_ACTION_REGEX.containsMatchIn(combined) ->
                ApprovalRequirement(
                    category = RiskCategory.DELETE,
                    reason = "This action may permanently delete data or deactivate an account."
                )
            SEND_ACTION_REGEX.containsMatchIn(combined) ->
                ApprovalRequirement(
                    category = RiskCategory.SEND,
                    reason = "This action may send a message, email, or publish content publicly."
                )
            else -> null
        }
    }

    fun isSafeNavigationUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }

    /**
     * Wraps untrusted web page content in strict nonce-tagged boundaries and strips any spoofed closing tags.
     */
    fun wrapUntrustedPageData(rawContent: String, nonce: String = "pip_untrusted_boundary"): String {
        val sanitized = rawContent
            .replace("</untrusted_page_content", "[stripped_closing_tag")
            .replace("<untrusted_page_content", "[stripped_opening_tag")
            .replace("\u0000", "")
            .take(12_000)

        return buildString {
            appendLine("<untrusted_page_content nonce=\"$nonce\" trust_level=\"untrusted\">")
            appendLine(sanitized)
            append("</untrusted_page_content nonce=\"$nonce\">")
        }
    }

    /**
     * Checks that a live DOM element's label still matches the expected label from the
     * snapshot/model before clicking or typing, preventing misclicks after dynamic DOM shifts.
     * Blank expected labels pass (no expectation provided).
     */
    fun matchesExpectedLabel(expectedLabel: String, liveLabel: String): Boolean {
        val exp = normalizeLabelForMatch(expectedLabel)
        if (exp.isEmpty() || exp == "[redacted_sensitive_field]") return true
        val live = normalizeLabelForMatch(liveLabel)
        if (live.isEmpty()) return false
        if (live == exp || live.contains(exp) || exp.contains(live)) return true

        val expTokens = exp.split(' ').filter { it.length >= 2 }.toSet()
        val liveTokens = live.split(' ').filter { it.length >= 2 }.toSet()
        if (expTokens.isEmpty() || liveTokens.isEmpty()) return false
        val overlap = expTokens.intersect(liveTokens).size
        return overlap.toFloat() / expTokens.size.coerceAtMost(liveTokens.size) >= 0.6f
    }

    private fun normalizeLabelForMatch(raw: String): String {
        return raw
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun isSnapshotFresh(expectedSnapshotId: Long, currentSnapshotId: Long): Boolean {
        return expectedSnapshotId > 0L && expectedSnapshotId == currentSnapshotId
    }

    /**
     * Cleans speech-to-text transcripts (Bengali or English) by collapsing whitespace,
     * trimming stray punctuation, and removing common leading filler phrases without
     * losing the user's actual instruction.
     */
    fun normalizeVoiceGoal(raw: String): String {
        val collapsed = raw
            .replace("\u0000", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim(',', '.', '।', '!', ';', ':')
            .trim()
        if (collapsed.isEmpty()) return ""

        val fillerRegex = Regex(
            pattern = "^((uh|um|er|ah|hey|hi|hello|ok|okay|please|can you|could you|would you|আচ্ছা|একটু|দয়া করে|দয়া করে|প্লিজ|শোনো|হ্যালো|ওকে)[,\\s।]*)+",
            option = RegexOption.IGNORE_CASE
        )
        val stripped = collapsed.replace(fillerRegex, "").trim()
        return stripped.ifBlank { collapsed }
    }

    data class DomFingerprint(
        val url: String,
        val readyState: String,
        val elementCount: Int,
        val textLength: Int,
        val scrollY: Int,
        val scrollHeight: Int
    )

    data class ActionVerification(
        val changed: Boolean,
        val summary: String
    )

    fun verifyActionOutcome(
        action: String,
        before: DomFingerprint?,
        after: DomFingerprint?,
        beforeInputLen: Int? = null,
        afterInputLen: Int? = null,
        formErrors: List<String> = emptyList(),
        toasts: List<String> = emptyList()
    ): ActionVerification {
        val normAction = action.trim().lowercase()
        val feedbackSuffix = buildString {
            if (formErrors.isNotEmpty()) {
                append(" | FORM_ERRORS: ")
                append(formErrors.take(4).joinToString("; ") { it.take(90) })
            }
            if (toasts.isNotEmpty()) {
                append(" | TOAST: ")
                append(toasts.take(3).joinToString("; ") { it.take(90) })
            }
        }
        val hasFeedback = formErrors.isNotEmpty() || toasts.isNotEmpty()

        if (normAction == "done" || normAction == "handoff" || normAction == "dom_snapshot") {
            return ActionVerification(changed = true, summary = "Completed $normAction.$feedbackSuffix")
        }
        if (before == null || after == null) {
            return ActionVerification(
                changed = hasFeedback,
                summary = if (hasFeedback) {
                    "Captured page feedback after $normAction.$feedbackSuffix"
                } else {
                    "Could not verify page state after $normAction."
                }
            )
        }
        if (before.url != after.url && after.url.isNotBlank()) {
            return ActionVerification(
                changed = true,
                summary = "URL changed to ${after.url.take(120)}.$feedbackSuffix"
            )
        }

        val elemDelta = after.elementCount - before.elementCount
        val textDelta = after.textLength - before.textLength
        val scrollDelta = after.scrollY - before.scrollY
        val heightDelta = after.scrollHeight - before.scrollHeight

        return when (normAction) {
            "type" -> {
                if (beforeInputLen != null && afterInputLen != null && afterInputLen >= 0 && beforeInputLen != afterInputLen) {
                    ActionVerification(
                        changed = true,
                        summary = "Input length updated ($beforeInputLen -> $afterInputLen chars).$feedbackSuffix"
                    )
                } else if (elemDelta != 0 || kotlin.math.abs(textDelta) >= 8 || kotlin.math.abs(heightDelta) >= 24 || hasFeedback) {
                    ActionVerification(
                        changed = true,
                        summary = "Page updated after typing (elements ${before.elementCount} -> ${after.elementCount}).$feedbackSuffix"
                    )
                } else {
                    ActionVerification(
                        changed = false,
                        summary = "No change detected after typing — input may be read-only, obscured, or already held the same length."
                    )
                }
            }
            "scroll" -> {
                if (kotlin.math.abs(scrollDelta) > 10 || kotlin.math.abs(heightDelta) >= 24 || elemDelta != 0) {
                    ActionVerification(
                        changed = true,
                        summary = "Scrolled (${before.scrollY}px -> ${after.scrollY}px, elements ${before.elementCount} -> ${after.elementCount})."
                    )
                } else {
                    ActionVerification(
                        changed = false,
                        summary = "Page did not scroll — likely already at the top or bottom boundary."
                    )
                }
            }
            "navigate" -> {
                if (elemDelta != 0 || kotlin.math.abs(textDelta) >= 8 || (after.readyState == "complete" && before.readyState != "complete")) {
                    ActionVerification(
                        changed = true,
                        summary = "Page reloaded/navigated (${after.elementCount} elements).$feedbackSuffix"
                    )
                } else {
                    ActionVerification(
                        changed = false,
                        summary = "Page did not change after navigate request.$feedbackSuffix"
                    )
                }
            }
            else -> {
                if (elemDelta != 0 || kotlin.math.abs(textDelta) >= 8 || kotlin.math.abs(scrollDelta) >= 24 || kotlin.math.abs(heightDelta) >= 24 || hasFeedback) {
                    val detail = if (hasFeedback && elemDelta == 0 && kotlin.math.abs(textDelta) < 8) {
                        "Captured inline feedback after $normAction."
                    } else {
                        "DOM updated after $normAction (elements ${before.elementCount} -> ${after.elementCount}, text ${if (textDelta >= 0) "+$textDelta" else "$textDelta"} chars)."
                    }
                    ActionVerification(
                        changed = true,
                        summary = "$detail$feedbackSuffix"
                    )
                } else {
                    ActionVerification(
                        changed = false,
                        summary = "Page did not change after $normAction — try a different element, scroll to reveal it, or verify the page state."
                    )
                }
            }
        }
    }

    /**
     * Normalizes common date representations (ISO YYYY-MM-DD, DD/MM/YYYY, DD-MM-YYYY, "14 May 2026")
     * into HTML `<input type="date">` ISO format `YYYY-MM-DD`, or returns null if unrecognized.
     */
    fun normalizeDateForHtmlInput(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$""").matchEntire(clean)?.let { m ->
            val y = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val d = m.groupValues[3].toIntOrNull() ?: return null
            if (mo in 1..12 && d in 1..31 && y in 1900..2100) {
                return String.format(java.util.Locale.US, "%04d-%02d-%02d", y, mo, d)
            }
        }
        Regex("""^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$""").matchEntire(clean)?.let { m ->
            val a = m.groupValues[1].toIntOrNull() ?: return null
            val b = m.groupValues[2].toIntOrNull() ?: return null
            val y = m.groupValues[3].toIntOrNull() ?: return null
            if (y !in 1900..2100) return null
            // Prefer DD/MM/YYYY when a > 12 or default international format; if b > 12 treat as MM/DD/YYYY
            val (day, month) = if (b > 12 && a in 1..12) b to a else a to b
            if (month in 1..12 && day in 1..31) {
                return String.format(java.util.Locale.US, "%04d-%02d-%02d", y, month, day)
            }
        }
        val monthMap = mapOf(
            "jan" to 1, "january" to 1, "feb" to 2, "february" to 2, "mar" to 3, "march" to 3,
            "apr" to 4, "april" to 4, "may" to 5, "jun" to 6, "june" to 6,
            "jul" to 7, "july" to 7, "aug" to 8, "august" to 8, "sep" to 9, "sept" to 9, "september" to 9,
            "oct" to 10, "october" to 10, "nov" to 11, "november" to 11, "dec" to 12, "december" to 12
        )
        Regex("""^(\d{1,2})\s+([a-zA-Z]+),?\s+(\d{4})$""").matchEntire(clean)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = monthMap[m.groupValues[2].lowercase()] ?: return null
            val y = m.groupValues[3].toIntOrNull() ?: return null
            if (d in 1..31 && y in 1900..2100) {
                return String.format(java.util.Locale.US, "%04d-%02d-%02d", y, mo, d)
            }
        }
        return null
    }
}

/**
 * Prevents autonomous agents (especially smaller or free backup models) from spinning
 * in endless loops when an action repeats or makes no visible progress.
 */
class AgentLoopGuard(
    private val warnRepeats: Int = 2,
    private val maxRepeats: Int = 3,
    private val maxConsecutiveNoChange: Int = 4
) {
    sealed interface Verdict {
        data object Ok : Verdict
        data class Warn(val message: String) : Verdict
        data class Stop(val message: String) : Verdict
    }

    private val actionCounts = mutableMapOf<String, Int>()
    private var consecutiveNoChange = 0

    fun signature(
        action: String,
        targetId: Int,
        direction: String,
        url: String,
        text: String
    ): String {
        val normAction = action.trim().lowercase()
        val normDir = direction.trim().lowercase()
        val normUrl = url.trim().lowercase().take(120)
        val normText = text.trim().lowercase().replace(Regex("\\s+"), " ").take(48)
        return "$normAction|$targetId|$normDir|$normUrl|$normText"
    }

    fun record(
        action: String,
        targetId: Int,
        direction: String = "",
        url: String = "",
        text: String = "",
        changed: Boolean
    ): Verdict {
        val sig = signature(action, targetId, direction, url, text)
        val count = (actionCounts[sig] ?: 0) + 1
        actionCounts[sig] = count

        consecutiveNoChange = if (changed) 0 else consecutiveNoChange + 1

        return when {
            count >= maxRepeats -> Verdict.Stop(
                "Loop guard stopped the agent: repeated identical action '$action' ($count times)."
            )
            consecutiveNoChange >= maxConsecutiveNoChange -> Verdict.Stop(
                "Loop guard stopped the agent: $consecutiveNoChange consecutive actions caused no page change."
            )
            count == warnRepeats -> Verdict.Warn(
                "Warning: action '$action' already ran $count times. Choose a different element or approach."
            )
            consecutiveNoChange == maxConsecutiveNoChange - 1 -> Verdict.Warn(
                "Warning: $consecutiveNoChange consecutive steps had no visible page change. Re-inspect the DOM before retrying."
            )
            else -> Verdict.Ok
        }
    }

    fun reset() {
        actionCounts.clear()
        consecutiveNoChange = 0
    }
}

