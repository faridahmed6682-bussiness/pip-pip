package com.example.agent

import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared Planner-Navigator-Validator (Nanobrowser) and durable task checkpoint (Hayate) models.
 * Pure Kotlin + org.json so unit tests run directly on the JVM without Android dependencies.
 */
data class AgentPlanStep(
    val index: Int,
    val title: String,
    val status: Status = Status.PENDING
) {
    enum class Status { PENDING, ACTIVE, DONE, SKIPPED }
}

data class AgentBatchItem(
    val action: String, // click | type | select | press_key | scroll
    val targetId: Int = -1,
    val expectedLabel: String = "",
    val text: String = "",
    val key: String = "",
    val direction: String = "down",
    val parentContext: String = ""
)

data class ReadablePageContent(
    val url: String,
    val title: String,
    val text: String,
    val chars: Int
)

data class AgentTaskCheckpoint(
    val goal: String,
    val currentStep: Int = 0,
    val maxSteps: Int = AgentSafetyGuard.MAX_AGENT_STEPS,
    val status: Status = Status.RUNNING,
    val plan: List<AgentPlanStep> = emptyList(),
    val history: List<String> = emptyList(),
    val lastUrl: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    enum class Status { RUNNING, PAUSED, COMPLETED, STOPPED }

    val canResume: Boolean
        get() = goal.isNotBlank() &&
            (status == Status.PAUSED || status == Status.RUNNING) &&
            currentStep < maxSteps

    fun toJsonString(): String {
        val planArr = JSONArray()
        plan.forEach { step ->
            planArr.put(
                JSONObject().apply {
                    put("index", step.index)
                    put("title", step.title)
                    put("status", step.status.name)
                }
            )
        }
        return JSONObject().apply {
            put("goal", goal)
            put("currentStep", currentStep)
            put("maxSteps", maxSteps)
            put("status", status.name)
            put("plan", planArr)
            put("history", JSONArray(history.takeLast(12)))
            put("lastUrl", lastUrl)
            put("updatedAt", updatedAt)
        }.toString()
    }

    companion object {
        fun fromJsonString(raw: String?): AgentTaskCheckpoint? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                val goal = o.optString("goal", "").trim()
                if (goal.isEmpty()) return null
                val planArr = o.optJSONArray("plan") ?: JSONArray()
                val plan = buildList {
                    for (i in 0 until planArr.length()) {
                        val p = planArr.optJSONObject(i) ?: continue
                        val title = p.optString("title", "").trim()
                        if (title.isEmpty()) continue
                        val status = runCatching {
                            AgentPlanStep.Status.valueOf(p.optString("status", "PENDING"))
                        }.getOrDefault(AgentPlanStep.Status.PENDING)
                        add(AgentPlanStep(index = p.optInt("index", i), title = title, status = status))
                    }
                }
                val histArr = o.optJSONArray("history") ?: JSONArray()
                val history = buildList {
                    for (i in 0 until histArr.length()) {
                        val h = histArr.optString(i, "")
                        if (h.isNotBlank()) add(h)
                    }
                }
                val status = runCatching {
                    Status.valueOf(o.optString("status", "PAUSED"))
                }.getOrDefault(Status.PAUSED)
                AgentTaskCheckpoint(
                    goal = goal,
                    currentStep = o.optInt("currentStep", 0).coerceIn(0, AgentSafetyGuard.MAX_AGENT_STEPS),
                    maxSteps = o.optInt("maxSteps", AgentSafetyGuard.MAX_AGENT_STEPS)
                        .coerceIn(1, AgentSafetyGuard.MAX_AGENT_STEPS),
                    status = status,
                    plan = plan,
                    history = history.takeLast(12),
                    lastUrl = o.optString("lastUrl", ""),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            }.getOrNull()
        }

        fun buildPlan(titles: List<String>, activeIndex: Int): List<AgentPlanStep> {
            return titles
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(8)
                .mapIndexed { idx, title ->
                    val status = when {
                        idx < activeIndex -> AgentPlanStep.Status.DONE
                        idx == activeIndex -> AgentPlanStep.Status.ACTIVE
                        else -> AgentPlanStep.Status.PENDING
                    }
                    AgentPlanStep(index = idx, title = title.take(80), status = status)
                }
        }
    }
}
