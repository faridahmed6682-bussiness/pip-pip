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
        pattern = "(pass(word|code)?|pwd|(^|[^a-z0-9])(pin|otp|2fa|mfa|totp|cvv|cvc|csc|iban|ssn)([^a-z0-9]|$)|one[-_\\s]?time|verif(y|ication)[-\\s_]?code|card[-_\\s]?(num|holder)|cc[-_\\s]?(num|csc|exp|number)|credit[-_\\s]?card|debit[-_\\s]?card|expir(y|ation)|exp[-_\\s]?date|routing[-_\\s]?num|social[-_\\s]?sec|bank[-_\\s]?account)",
        option = RegexOption.IGNORE_CASE
    )

    private val CAPTCHA_REGEX = Regex(
        pattern = "(g-recaptcha|h-captcha|hcaptcha\\.com|recaptcha/api|challenges\\.cloudflare\\.com|cf-turnstile|cf-challenge|arkoselabs|funcaptcha|verify\\s+you\\s+are\\s+human|i'?m\\s+not\\s+a\\s+robot|complete\\s+the\\s+security\\s+check|prove\\s+you\\s+are\\s+human)",
        option = RegexOption.IGNORE_CASE
    )

    private val PAY_ACTION_REGEX = Regex(
        pattern = "\\b(pay|pay\\s+now|checkout|check\\s+out|purchase|buy\\s+now|place\\s+order|confirm\\s+order|complete\\s+purchase|subscribe|charge\\s+card|transfer\\s+money|wire\\s+transfer|submit\\s+payment)\\b",
        option = RegexOption.IGNORE_CASE
    )

    private val SEND_ACTION_REGEX = Regex(
        pattern = "\\b(send|send\\s+message|send\\s+email|submit\\s+form|post\\s+comment|publish|reply|tweet|send\\s+now)\\b",
        option = RegexOption.IGNORE_CASE
    )

    private val DELETE_ACTION_REGEX = Regex(
        pattern = "\\b(delete|remove\\s+account|delete\\s+account|deactivate|permanently\\s+remove|wipe|erase|cancel\\s+subscription|unsubscribe\\s+all|drop\\s+table|revoke\\s+all)\\b",
        option = RegexOption.IGNORE_CASE
    )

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
}
