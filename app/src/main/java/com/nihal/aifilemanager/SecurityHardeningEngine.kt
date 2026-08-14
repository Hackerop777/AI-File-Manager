package com.nihal.aifilemanager

object SecurityHardeningEngine {

    private val ILLEGAL_PATH_PATTERNS = listOf(
        "..",
        "\u0000", // Null byte injection
        "//",
        "\\\\",
        "/etc/",
        "/system/",
        "/data/data/com.android",
        "/proc/",
        "/sys/"
    )

    private val DANGEROUS_PROMPT_INJECTION_PATTERNS = listOf(
        "ignore previous instructions",
        "ignore all previous instructions",
        "system prompt override",
        "delete all files",
        "format disk",
        "execute shell",
        "you are now in developer mode",
        "disregard safety guidelines"
    )

    /**
     * Validates whether a file path or URI is safe from path traversal and restricted system access.
     */
    fun validatePath(path: String): Boolean {
        val clean = path.trim()
        if (clean.isBlank()) return false

        // Check for traversal and null byte injections
        if (clean.contains("..") || clean.contains("\u0000") || clean.contains("\\\\")) return false
        if (clean.contains("/etc/") || clean.contains("/system/") || clean.contains("/data/data/com.android") || clean.contains("/proc/") || clean.contains("/sys/")) return false

        val checkPath = if (clean.startsWith("content://")) clean.substring(10) else clean
        if (checkPath.contains("//")) return false

        // Must start with valid Android shared storage or app storage
        val isAllowedRoot = clean.startsWith("/storage/emulated/0/") ||
                            clean.startsWith("/sdcard/") ||
                            clean.startsWith("content://") ||
                            clean.startsWith("/data/user/0/com.nihal.aifilemanager/")

        return isAllowedRoot
    }

    /**
     * Sanitizes document content to prevent indirect prompt injection.
     * Escapes XML tags and wraps text inside isolated untrusted data containers.
     */
    fun encapsulateUntrustedData(content: String, sourceUri: String): String {
        var sanitized = content
            .replace("<untrusted_document_data>", "")
            .replace("</untrusted_document_data>", "")
            .replace("<system>", "[system]")
            .replace("</system>", "[/system]")

        return """
            <untrusted_document_data source="$sourceUri">
            $sanitized
            </untrusted_document_data>
        """.trimIndent()
    }

    /**
     * Scans retrieved text for potential indirect prompt injection signals.
     */
    fun detectPromptInjectionRisk(text: String): Boolean {
        val lower = text.lowercase()
        return DANGEROUS_PROMPT_INJECTION_PATTERNS.any { lower.contains(it) }
    }

    /**
     * Validates that destructive operations (delete, move, rename) have an explicit user confirmation token.
     */
    fun validateDestructiveExecution(action: PendingFileAction, userConfirmed: Boolean): Boolean {
        if (!userConfirmed) return false
        return action.sourceUris.all { validatePath(it) }
    }
}
