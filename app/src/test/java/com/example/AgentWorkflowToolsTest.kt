package com.example

import com.example.agent.AgentExecutionMode
import com.example.agent.AgentWorkflowTools
import com.example.agent.ExtractedTableData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentWorkflowToolsTest {

    @Test
    fun domainBlocklistBlocksExactAndSubdomainsOnly() {
        val blocked = setOf("bank.example.com", "private.org")
        assertTrue(AgentWorkflowTools.isDomainBlockedByUser("https://bank.example.com/login", blocked))
        assertTrue(AgentWorkflowTools.isDomainBlockedByUser("https://app.bank.example.com/transfer", blocked))
        assertTrue(AgentWorkflowTools.isDomainBlockedByUser("https://www.private.org/docs", blocked))
        assertFalse(AgentWorkflowTools.isDomainBlockedByUser("https://bank.example.com.evil.net", blocked))
        assertFalse(AgentWorkflowTools.isDomainBlockedByUser("https://example.com", blocked))
        assertFalse(AgentWorkflowTools.isDomainBlockedByUser("https://bank.example.com", emptySet()))
    }

    @Test
    fun csvExporterEscapesCommasQuotesAndNeutralizesFormulas() {
        val table = ExtractedTableData(
            title = "Jobs",
            sourceUrl = "https://example.com/jobs",
            headers = listOf("Title", "Company", "Salary"),
            rows = listOf(
                listOf("Android, Dev", "Acme \"Corp\"", "=SUM(A1:A2)"),
                listOf("QA\nEngineer", "Beta Ltd", "40000")
            )
        )
        val csv = AgentWorkflowTools.toCsv(table)
        val lines = csv.lines()
        assertEquals("Title,Company,Salary", lines[0])
        assertEquals("\"Android, Dev\",\"Acme \"\"Corp\"\"\",'=SUM(A1:A2)", lines[1])
        assertEquals("QA Engineer,Beta Ltd,40000", lines[2])
    }

    @Test
    fun sanitizeRecipeTrimsAndRejectsBlank() {
        assertNull(AgentWorkflowTools.sanitizeRecipe("   ", "Do something", AgentExecutionMode.AUTO))
        assertNull(AgentWorkflowTools.sanitizeRecipe("News", "  ", AgentExecutionMode.AUTO))
        val r = AgentWorkflowTools.sanitizeRecipe("  Daily\nNews ", "  Summarize   headlines ", AgentExecutionMode.CHAT_RESEARCH)
        assertNotNull(r)
        assertEquals("Daily News", r?.title)
        assertEquals("Summarize headlines", r?.prompt)
        assertEquals(AgentExecutionMode.CHAT_RESEARCH, r?.mode)
    }

    @Test
    fun looksBengaliDetectsScriptAccurately() {
        assertTrue(AgentWorkflowTools.looksBengali("আজকের সর্বশেষ খবর"))
        assertFalse(AgentWorkflowTools.looksBengali("Latest tech news summary"))
    }
}
