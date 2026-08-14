package com.nihal.aifilemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlledBackgroundAssistanceTest {

    private val oneDayMs = 24 * 3600 * 1000L

    @Test
    fun testDuplicateSuggestionGeneration() {
        val now = System.currentTimeMillis()
        val files = listOf(
            FileEntity(
                id = 1,
                uri = "/storage/emulated/0/Download/invoice.pdf",
                displayName = "invoice.pdf",
                mimeType = "application/pdf",
                size = 5000000,
                lastModified = now,
                content = "Invoice content",
                location = "/storage/emulated/0/Download",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Invoice",
                keywords = "invoice",
                category = "Documents",
                embedding = ""
            ),
            FileEntity(
                id = 2,
                uri = "/storage/emulated/0/Download/invoice_copy.pdf",
                displayName = "invoice_copy.pdf",
                mimeType = "application/pdf",
                size = 5000000,
                lastModified = now,
                content = "Invoice content",
                location = "/storage/emulated/0/Download",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Invoice copy",
                keywords = "invoice",
                category = "Documents",
                embedding = ""
            )
        )

        val suggestions = BackgroundAssistanceEngine.runAssistanceScan(files, currentTime = now)
        assertTrue(suggestions.isNotEmpty())
        val duplicateSug = suggestions.find { it.type == SuggestionType.DUPLICATES_DETECTED }
        assertNotNull(duplicateSug)
        assertEquals("Duplicate Files Detected", duplicateSug!!.title)
        assertTrue(duplicateSug.potentialSavingsBytes > 0)
    }

    @Test
    fun testVersionSprawlSuggestion() {
        val now = System.currentTimeMillis()
        val files = listOf(
            FileEntity(
                id = 1,
                uri = "/storage/emulated/0/Documents/presentation_v1.pptx",
                displayName = "presentation_v1.pptx",
                mimeType = "application/vnd.ms-powerpoint",
                size = 3000000,
                lastModified = now - 100000,
                content = "",
                location = "/storage/emulated/0/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "",
                keywords = "",
                category = "Documents",
                embedding = ""
            ),
            FileEntity(
                id = 2,
                uri = "/storage/emulated/0/Documents/presentation_v2.pptx",
                displayName = "presentation_v2.pptx",
                mimeType = "application/vnd.ms-powerpoint",
                size = 3500000,
                lastModified = now,
                content = "",
                location = "/storage/emulated/0/Documents",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "",
                keywords = "",
                category = "Documents",
                embedding = ""
            )
        )

        val suggestions = BackgroundAssistanceEngine.runAssistanceScan(files, currentTime = now)
        val versionSug = suggestions.find { it.type == SuggestionType.VERSION_SPRAWL }
        assertNotNull(versionSug)
        assertTrue(versionSug!!.description.contains("presentation_v1.pptx"))
        assertTrue(versionSug.description.contains("presentation_v2.pptx"))
    }

    @Test
    fun testStaleFilesSuggestion() {
        val now = System.currentTimeMillis()
        val oldTime = now - (200 * oneDayMs) // 200 days old > 180 days threshold
        val files = listOf(
            FileEntity(
                id = 1,
                uri = "/storage/emulated/0/Download/old_video_dump.mp4",
                displayName = "old_video_dump.mp4",
                mimeType = "video/mp4",
                size = 15000000, // 15MB
                lastModified = oldTime,
                content = "",
                location = "/storage/emulated/0/Download",
                isAccessible = true,
                indexingStatus = "METADATA_ONLY",
                summary = "",
                keywords = "",
                category = "Video",
                embedding = ""
            ),
            FileEntity(
                id = 2,
                uri = "/storage/emulated/0/Download/archive_2024.zip",
                displayName = "archive_2024.zip",
                mimeType = "application/zip",
                size = 20000000, // 20MB
                lastModified = oldTime,
                content = "",
                location = "/storage/emulated/0/Download",
                isAccessible = true,
                indexingStatus = "METADATA_ONLY",
                summary = "",
                keywords = "",
                category = "Archive",
                embedding = ""
            )
        )

        val suggestions = BackgroundAssistanceEngine.runAssistanceScan(files, currentTime = now)
        val staleSug = suggestions.find { it.type == SuggestionType.STALE_FILES }
        assertNotNull(staleSug)
        assertEquals("Stale Files Unused for 6+ Months", staleSug!!.title)
    }

    @Test
    fun testProjectRelationSuggestion() {
        val now = System.currentTimeMillis()
        val files = listOf(
            FileEntity(
                id = 1,
                uri = "/storage/emulated/0/Download/campus_notes.txt",
                displayName = "campus_notes.txt",
                mimeType = "text/plain",
                size = 2048,
                lastModified = now,
                content = "",
                location = "/storage/emulated/0/Download",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "",
                keywords = "",
                category = "Documents",
                embedding = ""
            ),
            FileEntity(
                id = 2,
                uri = "/storage/emulated/0/Download/campus_diagram.png",
                displayName = "campus_diagram.png",
                mimeType = "image/png",
                size = 500000,
                lastModified = now,
                content = "",
                location = "/storage/emulated/0/Download",
                isAccessible = true,
                indexingStatus = "METADATA_ONLY",
                summary = "",
                keywords = "",
                category = "Images",
                embedding = ""
            )
        )

        val suggestions = BackgroundAssistanceEngine.runAssistanceScan(files, activeProject = "Campus OS", currentTime = now)
        val projSug = suggestions.find { it.type == SuggestionType.PROJECT_RELATION }
        assertNotNull(projSug)
        assertTrue(projSug!!.title.contains("Campus OS"))
    }

    @Test
    fun testNonDestructiveSafetyGuarantees() {
        val now = System.currentTimeMillis()
        val originalFiles = listOf(
            FileEntity(
                id = 1,
                uri = "/storage/emulated/0/Download/test_doc.pdf",
                displayName = "test_doc.pdf",
                mimeType = "application/pdf",
                size = 2048,
                lastModified = now,
                content = "Test content",
                location = "/storage/emulated/0/Download",
                isAccessible = true,
                indexingStatus = "INDEXED",
                summary = "Test",
                keywords = "test",
                category = "Documents",
                embedding = ""
            )
        )

        val suggestions = BackgroundAssistanceEngine.runAssistanceScan(originalFiles, currentTime = now)

        // Safety: Original list is completely untouched
        assertEquals(1, originalFiles.size)
        assertEquals("test_doc.pdf", originalFiles[0].displayName)
        assertEquals(now, originalFiles[0].lastModified)
    }
}
