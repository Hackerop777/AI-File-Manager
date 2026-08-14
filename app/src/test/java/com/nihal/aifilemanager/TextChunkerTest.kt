package com.nihal.aifilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunkerTest {

    @Test
    fun testSimpleChunking() {
        val text = "This is a simple text that we want to slice into pieces for testing our chunker."
        val chunks = TextChunker.chunkText(text, targetSize = 20, overlap = 5)

        assertTrue(chunks.isNotEmpty())
        for (chunk in chunks) {
            assertTrue(chunk.charCount <= 20)
            assertEquals(chunk.text.length, chunk.charCount)
            // Assert that substring offsets map exactly to the chunk text content
            val mappedSubstring = text.substring(chunk.startOffset, chunk.endOffset)
            assertEquals(chunk.text, mappedSubstring)
        }
    }

    @Test
    fun testParagraphBoundaryPreservationZeroOverlap() {
        val text = "Paragraph One content here.\n\nParagraph Two content here.\n\nParagraph Three."
        // With overlap = 0, chunks must match paragraphs exactly
        val chunks = TextChunker.chunkText(text, targetSize = 40, overlap = 0)

        assertTrue(chunks.size >= 3)
        assertEquals("Paragraph One content here.", chunks[0].text)
        assertEquals("Paragraph Two content here.", chunks[1].text)
        assertEquals("Paragraph Three.", chunks[2].text)
    }

    @Test
    fun testParagraphBoundaryPreservationWithOverlap() {
        val text = "Paragraph One content here.\n\nParagraph Two content here.\n\nParagraph Three."
        val chunks = TextChunker.chunkText(text, targetSize = 40, overlap = 5)

        assertTrue(chunks.size >= 3)
        assertEquals("Paragraph One content here.", chunks[0].text)
        // Second chunk should contain the paragraph content alongside overlap text
        assertTrue(chunks[1].text.contains("Paragraph Two content here."))
    }

    @Test
    fun testOversizedParagraphSplitting() {
        val text = "ThisIsAVeryLongParagraphWithoutAnyDoubleNewlinesThatExceedsTheTargetSizeLimitOfFiftyCharactersForcefully."
        val chunks = TextChunker.chunkText(text, targetSize = 50, overlap = 10)

        assertTrue(chunks.size >= 2)
        for (chunk in chunks) {
            assertTrue(chunk.charCount <= 50)
            val mappedSubstring = text.substring(chunk.startOffset, chunk.endOffset)
            assertEquals(chunk.text, mappedSubstring)
        }
    }
}
