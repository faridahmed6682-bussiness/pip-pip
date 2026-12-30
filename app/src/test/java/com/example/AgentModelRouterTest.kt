package com.example

import com.example.agent.AgentKeySnapshot
import com.example.agent.AgentModelRouter
import com.example.agent.AgentTaskType
import com.example.agent.AiProvider
import com.example.agent.RoutingPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentModelRouterTest {

    @Test
    fun classifyTask_routesByRoleAndVision() {
        assertEquals(AgentTaskType.FAST_NAVIGATOR, AgentModelRouter.classifyTask("navigator", hasVision = false))
        assertEquals(AgentTaskType.PLANNER, AgentModelRouter.classifyTask("planner", hasVision = false))
        assertEquals(AgentTaskType.VISION, AgentModelRouter.classifyTask("navigator", hasVision = true))
        assertEquals(AgentTaskType.VISION, AgentModelRouter.classifyTask("planner", hasVision = true))
    }

    @Test
    fun buildFallbackChain_includesRequestedGeminiModelsAndFreeFallbacks() {
        val allKeys = AgentKeySnapshot(
            geminiKey = "dummy-gemini-value",
            groqKey = "dummy-groq-value",
            openRouterKey = "dummy-openrouter-value",
            routingPreference = RoutingPreference.AUTO
        )

        val fastChain = AgentModelRouter.buildFallbackChain(AgentTaskType.FAST_NAVIGATOR, allKeys)
        assertEquals(AiProvider.GEMINI, fastChain.first().provider)
        assertEquals("gemini-3.5-flash-lite", fastChain.first().modelId)
        assertTrue(fastChain.any { it.provider == AiProvider.GROQ && it.modelId == "llama-3.1-8b-instant" })
        assertTrue(fastChain.any { it.provider == AiProvider.OPENROUTER && it.modelId == "openrouter/free" })

        val plannerChain = AgentModelRouter.buildFallbackChain(AgentTaskType.PLANNER, allKeys)
        assertEquals("gemini-hydrogen", plannerChain.first().modelId)
        assertTrue(plannerChain.any { it.provider == AiProvider.GEMINI && it.modelId == "gemini-helium" })

        val visionChain = AgentModelRouter.buildFallbackChain(AgentTaskType.VISION, allKeys)
        assertEquals("gemini-helium", visionChain.first().modelId)
        assertTrue(visionChain.any { it.provider == AiProvider.GROQ && it.modelId.contains("llama-4-scout") })
    }

    @Test
    fun buildFallbackChain_respectsProviderPriorityPreference() {
        val keys = AgentKeySnapshot(
            geminiKey = "dummy-g",
            groqKey = "dummy-q",
            openRouterKey = "dummy-o",
            routingPreference = RoutingPreference.GROQ_FIRST
        )
        val groqFirst = AgentModelRouter.buildFallbackChain(AgentTaskType.FAST_NAVIGATOR, keys)
        assertEquals(AiProvider.GROQ, groqFirst.first().provider)

        val orFirst = AgentModelRouter.buildFallbackChain(
            AgentTaskType.FAST_NAVIGATOR,
            keys.copy(routingPreference = RoutingPreference.OPENROUTER_FIRST)
        )
        assertEquals(AiProvider.OPENROUTER, orFirst.first().provider)
        assertEquals("meta/muse-ember-1.1:free", orFirst.first().modelId)

        val orVision = AgentModelRouter.buildFallbackChain(
            AgentTaskType.VISION,
            keys.copy(routingPreference = RoutingPreference.OPENROUTER_FIRST)
        )
        assertEquals("meta/muse-ember-1.1:free", orVision.first().modelId)
    }

    @Test
    fun buildFallbackChain_skipsUnconfiguredProvidersAndAppliesCustomOverrideFirst() {
        val onlyOpenRouter = AgentKeySnapshot(
            openRouterKey = "dummy-o",
            customOpenRouterModel = "google/gemma-3-27b-it:free"
        )
        val chain = AgentModelRouter.buildFallbackChain(AgentTaskType.PLANNER, onlyOpenRouter)
        assertTrue(chain.all { it.provider == AiProvider.OPENROUTER })
        assertEquals("google/gemma-3-27b-it:free", chain.first().modelId)
        assertEquals(chain.map { it.modelId }.distinct().size, chain.size)
    }

    @Test
    fun retryAndAuthFailureClassification_behavesCorrectly() {
        assertTrue(AgentModelRouter.isProviderAuthFailure(401))
        assertTrue(AgentModelRouter.isProviderAuthFailure(403))
        assertFalse(AgentModelRouter.isProviderAuthFailure(429))
        assertFalse(AgentModelRouter.isProviderAuthFailure(404))

        assertTrue(AgentModelRouter.shouldRetryNextCandidate(404))
        assertTrue(AgentModelRouter.shouldRetryNextCandidate(429))
        assertTrue(AgentModelRouter.shouldRetryNextCandidate(500))
        assertTrue(AgentModelRouter.shouldRetryNextCandidate(503))
        assertFalse(AgentModelRouter.shouldRetryNextCandidate(200))
    }

    @Test
    fun maskedKey_redactsSensitiveMiddleCharacters() {
        val snap = AgentKeySnapshot(geminiKey = "AIzaTest1234567890", groqKey = "short")
        assertEquals("AIza••••7890", snap.maskedKey(AiProvider.GEMINI))
        assertEquals("••••", snap.maskedKey(AiProvider.GROQ))
        assertEquals("Not set", snap.maskedKey(AiProvider.OPENROUTER))
        assertEquals(2, snap.configuredCount())
    }
}
