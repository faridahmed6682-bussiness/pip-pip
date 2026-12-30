package com.example.agent

enum class AiProvider(val id: String, val label: String, val keyHint: String, val docsUrl: String) {
    GEMINI(
        id = "gemini",
        label = "Gemini",
        keyHint = "Google AI Studio key (AIza...)",
        docsUrl = "https://aistudio.google.com/apikey"
    ),
    GROQ(
        id = "groq",
        label = "Groq",
        keyHint = "Groq Cloud free key (gsk_...)",
        docsUrl = "https://console.groq.com/keys"
    ),
    OPENROUTER(
        id = "openrouter",
        label = "OpenRouter",
        keyHint = "OpenRouter key (sk-or-v1-...)",
        docsUrl = "https://openrouter.ai/keys"
    )
}

enum class AgentTaskType(val label: String) {
    FAST_NAVIGATOR("Fast Navigator"),
    PLANNER("Planner / Reasoning"),
    VISION("Vision / Screenshot")
}

enum class RoutingPreference(val label: String, val description: String) {
    AUTO("Auto (By Task)", "Picks the best free model per task with full provider & model fallback."),
    GEMINI_FIRST("Gemini First", "Prefers Gemini models first, then Groq & OpenRouter."),
    GROQ_FIRST("Groq First", "Prefers ultra-fast Groq models first, then Gemini & OpenRouter."),
    OPENROUTER_FIRST("OpenRouter First", "Prefers OpenRouter :free models first, then Gemini & Groq.")
}

data class AgentKeySnapshot(
    val geminiKey: String = "",
    val groqKey: String = "",
    val openRouterKey: String = "",
    val customProxyUrl: String = "",
    val routingPreference: RoutingPreference = RoutingPreference.AUTO,
    val freeModelsOnly: Boolean = true,
    val customGeminiModel: String = "",
    val customGroqModel: String = "",
    val customOpenRouterModel: String = ""
) {
    fun keyFor(provider: AiProvider): String = when (provider) {
        AiProvider.GEMINI -> geminiKey.trim()
        AiProvider.GROQ -> groqKey.trim()
        AiProvider.OPENROUTER -> openRouterKey.trim()
    }

    fun hasKey(provider: AiProvider): Boolean = keyFor(provider).isNotEmpty()

    fun hasAnyDirectKey(): Boolean =
        geminiKey.isNotBlank() || groqKey.isNotBlank() || openRouterKey.isNotBlank()

    fun configuredCount(): Int =
        listOf(geminiKey, groqKey, openRouterKey).count { it.isNotBlank() }

    fun customModelFor(provider: AiProvider): String = when (provider) {
        AiProvider.GEMINI -> customGeminiModel.trim()
        AiProvider.GROQ -> customGroqModel.trim()
        AiProvider.OPENROUTER -> customOpenRouterModel.trim()
    }

    fun maskedKey(provider: AiProvider): String {
        val raw = keyFor(provider)
        if (raw.isEmpty()) return "Not set"
        if (raw.length <= 8) return "••••"
        return "${raw.take(4)}••••${raw.takeLast(4)}"
    }
}

data class ModelCandidate(
    val provider: AiProvider,
    val modelId: String,
    val label: String,
    val isFreeTier: Boolean = true
)

/**
 * Task-based routing & multi-provider / multi-model fallback planner.
 * Includes user-requested Gemini 3.5 Flash Lite, Gemini Hydrogen, Gemini Helium,
 * plus free-tier Gemini, Groq, and OpenRouter fallback chains.
 */
object AgentModelRouter {

    // Gemini models (user requested + proven free-tier fallbacks)
    val GEMINI_FAST_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash-lite",
        "gemini-2.5-flash"
    )

    val GEMINI_PLANNER_MODELS = listOf(
        "gemini-hydrogen",
        "gemini-helium",
        "gemini-2.5-flash",
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash-lite"
    )

    val GEMINI_VISION_MODELS = listOf(
        "gemini-helium",
        "gemini-hydrogen",
        "gemini-2.5-flash",
        "gemini-2.0-flash"
    )

    // Groq free models
    val GROQ_FAST_MODELS = listOf(
        "llama-3.1-8b-instant",
        "llama-3.3-70b-versatile",
        "qwen/qwen3-32b"
    )

    val GROQ_PLANNER_MODELS = listOf(
        "llama-3.3-70b-versatile",
        "qwen/qwen3-32b",
        "llama-3.1-8b-instant"
    )

    val GROQ_VISION_MODELS = listOf(
        "meta-llama/llama-4-scout-17b-16e-instruct"
    )

    // OpenRouter :free models (includes Meta Muse Ember 1.1 free tier with vision & tool-calling)
    val OPENROUTER_FAST_MODELS = listOf(
        "meta/muse-ember-1.1:free",
        "openrouter/free",
        "google/gemma-3-27b-it:free",
        "meta-llama/llama-3.3-70b-instruct:free",
        "mistralai/mistral-small-3.1-24b-instruct:free"
    )

    val OPENROUTER_PLANNER_MODELS = listOf(
        "meta/muse-ember-1.1:free",
        "meta-llama/llama-3.3-70b-instruct:free",
        "qwen/qwen3-next-80b-a3b-instruct:free",
        "google/gemma-3-27b-it:free",
        "openrouter/free"
    )

    val OPENROUTER_VISION_MODELS = listOf(
        "meta/muse-ember-1.1:free",
        "google/gemma-3-27b-it:free",
        "mistralai/mistral-small-3.1-24b-instruct:free",
        "openrouter/free"
    )

    fun classifyTask(roleMode: String, hasVision: Boolean): AgentTaskType = when {
        hasVision -> AgentTaskType.VISION
        roleMode.equals("planner", ignoreCase = true) -> AgentTaskType.PLANNER
        else -> AgentTaskType.FAST_NAVIGATOR
    }

    fun providerOrderFor(
        task: AgentTaskType,
        preference: RoutingPreference,
        availableProviders: Set<AiProvider>
    ): List<AiProvider> {
        val base = when (preference) {
            RoutingPreference.GEMINI_FIRST -> listOf(AiProvider.GEMINI, AiProvider.GROQ, AiProvider.OPENROUTER)
            RoutingPreference.GROQ_FIRST -> listOf(AiProvider.GROQ, AiProvider.GEMINI, AiProvider.OPENROUTER)
            RoutingPreference.OPENROUTER_FIRST -> listOf(AiProvider.OPENROUTER, AiProvider.GEMINI, AiProvider.GROQ)
            RoutingPreference.AUTO -> when (task) {
                AgentTaskType.VISION -> listOf(AiProvider.GEMINI, AiProvider.GROQ, AiProvider.OPENROUTER)
                AgentTaskType.PLANNER -> listOf(AiProvider.GEMINI, AiProvider.GROQ, AiProvider.OPENROUTER)
                AgentTaskType.FAST_NAVIGATOR -> listOf(AiProvider.GEMINI, AiProvider.GROQ, AiProvider.OPENROUTER)
            }
        }
        return base.filter { it in availableProviders }
    }

    fun modelsFor(
        provider: AiProvider,
        task: AgentTaskType,
        customOverride: String = ""
    ): List<String> {
        val chain = when (provider) {
            AiProvider.GEMINI -> when (task) {
                AgentTaskType.FAST_NAVIGATOR -> GEMINI_FAST_MODELS
                AgentTaskType.PLANNER -> GEMINI_PLANNER_MODELS
                AgentTaskType.VISION -> GEMINI_VISION_MODELS
            }
            AiProvider.GROQ -> when (task) {
                AgentTaskType.FAST_NAVIGATOR -> GROQ_FAST_MODELS
                AgentTaskType.PLANNER -> GROQ_PLANNER_MODELS
                AgentTaskType.VISION -> GROQ_VISION_MODELS
            }
            AiProvider.OPENROUTER -> when (task) {
                AgentTaskType.FAST_NAVIGATOR -> OPENROUTER_FAST_MODELS
                AgentTaskType.PLANNER -> OPENROUTER_PLANNER_MODELS
                AgentTaskType.VISION -> OPENROUTER_VISION_MODELS
            }
        }
        val cleanOverride = customOverride.trim()
        return if (cleanOverride.isNotEmpty()) {
            (listOf(cleanOverride) + chain).distinct()
        } else {
            chain
        }
    }

    fun buildFallbackChain(
        task: AgentTaskType,
        config: AgentKeySnapshot
    ): List<ModelCandidate> {
        val available = AiProvider.entries.filter { config.hasKey(it) }.toSet()
        val orderedProviders = providerOrderFor(task, config.routingPreference, available)
        return buildList {
            for (provider in orderedProviders) {
                val models = modelsFor(provider, task, config.customModelFor(provider))
                for (modelId in models) {
                    add(
                        ModelCandidate(
                            provider = provider,
                            modelId = modelId,
                            label = "${provider.label} · $modelId",
                            isFreeTier = true
                        )
                    )
                }
            }
        }
    }

    /**
     * Returns true when a failed HTTP response should trigger trying the next model/provider.
     */
    fun shouldRetryNextCandidate(httpStatus: Int): Boolean {
        return httpStatus == 400 ||
            httpStatus == 401 ||
            httpStatus == 403 ||
            httpStatus == 404 ||
            httpStatus == 408 ||
            httpStatus == 429 ||
            httpStatus in 500..599
    }

    /**
     * Returns true when the error is likely a provider-wide auth failure (skip remaining models on same provider).
     */
    fun isProviderAuthFailure(httpStatus: Int): Boolean = httpStatus == 401 || httpStatus == 403

    fun allFreeModelsSummary(): Map<AiProvider, List<String>> = mapOf(
        AiProvider.GEMINI to (GEMINI_FAST_MODELS + GEMINI_PLANNER_MODELS + GEMINI_VISION_MODELS).distinct(),
        AiProvider.GROQ to (GROQ_FAST_MODELS + GROQ_PLANNER_MODELS + GROQ_VISION_MODELS).distinct(),
        AiProvider.OPENROUTER to (OPENROUTER_FAST_MODELS + OPENROUTER_PLANNER_MODELS + OPENROUTER_VISION_MODELS).distinct()
    )
}
