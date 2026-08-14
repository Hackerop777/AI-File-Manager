package com.nihal.aifilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ContextManagementTest {

    private val tracker = ConversationContextTracker(maxHistoryTurns = 3)
    private val budgetManager = ContextBudgetManager(
        ContextBudgetConfig(
            maxTotalChars = 2000,
            maxTaskContextChars = 300,
            maxRecentTurnsChars = 600,
            maxMemoryChars = 300,
            maxEvidenceChars = 800
        )
    )

    @Before
    fun setup() {
        tracker.clear()
    }

    @Test
    fun testPronounAndAnaphoricResolutionAcrossTurns() {
        // Turn 1: User locates Campus OS presentation
        tracker.recordTurn(
            ConversationTurn(
                userQuery = "Find my Campus OS presentation",
                agentAnswer = "Found campus_presentation.pptx in Documents/Campus_OS.",
                referencedFileNames = listOf("campus_presentation.pptx"),
                toolUsed = "search_files"
            )
        )

        // Turn 2: User says "Compare it with the older one"
        val resolvedCompare = tracker.resolveCoreferences("Compare it with the older one")
        assertTrue(resolvedCompare.contains("campus_presentation.pptx"))
        assertTrue(resolvedCompare.contains("older campus_presentation"))

        // Turn 3: User says "Summarize it"
        val resolvedSummary = tracker.resolveCoreferences("Summarize it")
        assertEquals("Summarize campus_presentation.pptx", resolvedSummary)

        // Turn 4: User says "Delete that file"
        val resolvedDelete = tracker.resolveCoreferences("Delete that file")
        assertEquals("Delete campus_presentation.pptx", resolvedDelete)
    }

    @Test
    fun testSlidingWindowHistoryEviction() {
        for (i in 1..5) {
            tracker.recordTurn(
                ConversationTurn(
                    userQuery = "Query $i",
                    agentAnswer = "Answer $i",
                    referencedFileNames = listOf("file_$i.txt")
                )
            )
        }

        val state = tracker.getActiveState()
        assertEquals(3, state.recentTurns.size)
        assertEquals("Query 3", state.recentTurns[0].userQuery)
        assertEquals("Query 4", state.recentTurns[1].userQuery)
        assertEquals("Query 5", state.recentTurns[2].userQuery)
        assertEquals(listOf("file_5.txt"), state.lastReferencedFiles)
    }

    @Test
    fun testContextBudgetingAndPriorityAssembly() {
        tracker.recordTurn(
            ConversationTurn(
                userQuery = "Find campus os v2",
                agentAnswer = "Found file campus_os_v2.pdf",
                referencedFileNames = listOf("campus_os_v2.pdf")
            )
        )

        val memories = listOf(
            MemoryEntity(
                id = 1,
                category = MemoryCategory.USER_PREFERENCE.name,
                memoryKey = "user.summary_style",
                content = "Prefers bullet points."
            )
        )

        val assembled = budgetManager.assembleContext(
            resolvedQuery = "Compare campus_os_v2.pdf with older campus_os_v1.pdf",
            activeState = tracker.getActiveState(),
            relevantMemories = memories
        )

        val formattedPrompt = budgetManager.formatPrompt(assembled)

        // Verifies Priority ordering: Active Focus -> Recent Conversation -> Relevant Memory
        val focusIndex = formattedPrompt.indexOf("Active Focus Context:")
        val conversationIndex = formattedPrompt.indexOf("Recent Conversation Context:")
        val memoryIndex = formattedPrompt.indexOf("Relevant Stored Memories:")

        assertTrue(focusIndex >= 0)
        assertTrue(conversationIndex > focusIndex)
        assertTrue(memoryIndex > conversationIndex)

        // Check character budget limits
        assertTrue(assembled.totalCharsUsed <= 2000)
    }
}
