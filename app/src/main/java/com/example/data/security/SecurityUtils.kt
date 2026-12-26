package com.example.data.security

import android.webkit.MimeTypeMap
import com.example.data.model.FileCategory
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object SecurityUtils {

    private val secureRandom = SecureRandom()
    private val reservedNames = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )

    fun generatePin(length: Int = 6): String {
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(secureRandom.nextInt(10))
        }
        return sb.toString()
    }

    fun generateSessionToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun constantTimeEquals(expected: String, actual: String): Boolean {
        val a = expected.toByteArray(StandardCharsets.UTF_8)
        val b = actual.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(a, b)
    }

    /**
     * Strictly sanitizes any user-supplied filename to prevent path traversal,
     * null-byte injection, control characters, and reserved OS filenames.
     */
    fun sanitizeFilename(rawName: String): String {
        val baseOnly = rawName
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\u0000", "")
            .filter { it.code >= 0x20 && it.code != 0x7F }
            .replace(Regex("[<>:\"/|?*]"), "_")
            .trim()
            .trimStart('.')
            .trim()

        if (baseOnly.isEmpty() || baseOnly == "." || baseOnly == "..") {
            return "file_${System.currentTimeMillis()}"
        }

        val dotIndex = baseOnly.lastIndexOf('.')
        val stemRaw = if (dotIndex > 0) baseOnly.substring(0, dotIndex) else baseOnly
        val extRaw = if (dotIndex > 0 && dotIndex < baseOnly.length - 1) {
            baseOnly.substring(dotIndex + 1).take(16)
        } else {
            ""
        }

        val safeStem = stemRaw.take(120).trimEnd('.', ' ').ifEmpty { "file" }
        val finalStem = if (safeStem.uppercase(Locale.ROOT) in reservedNames) "_$safeStem" else safeStem
        return if (extRaw.isNotEmpty()) "$finalStem.$extRaw" else finalStem
    }

    /**
     * Ensures the resolved target file remains strictly confined inside [baseDir].
     */
    fun resolveConfinedFile(baseDir: File, relativeName: String): File {
        val safeName = sanitizeFilename(relativeName)
        val baseCanonical = baseDir.canonicalFile
        val targetCanonical = File(baseCanonical, safeName).canonicalFile
        val basePrefix = if (baseCanonical.path.endsWith(File.separator)) {
            baseCanonical.path
        } else {
            baseCanonical.path + File.separator
        }
        if (!targetCanonical.path.startsWith(basePrefix)) {
            throw SecurityException("Path escapes allowed LocalShare directory")
        }
        return targetCanonical
    }

    /**
     * Resolves duplicate filenames cleanly: report.pdf -> report (1).pdf
     */
    fun resolveUniqueFile(baseDir: File, sanitizedName: String): File {
        var candidate = resolveConfinedFile(baseDir, sanitizedName)
        if (!candidate.exists()) return candidate

        val dotIndex = sanitizedName.lastIndexOf('.')
        val stem = if (dotIndex > 0) sanitizedName.substring(0, dotIndex) else sanitizedName
        val ext = if (dotIndex > 0) sanitizedName.substring(dotIndex) else ""

        var counter = 1
        while (candidate.exists() && counter < 9999) {
            candidate = resolveConfinedFile(baseDir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun detectExtension(filename: String): String =
        filename.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun detectMimeType(filename: String): String {
        val ext = detectExtension(filename)
        if (ext.isEmpty()) return "application/octet-stream"
        val mapMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?.takeIf { it.isNotBlank() && !it.equals("application/octet-stream", ignoreCase = true) }
        return mapMime ?: com.example.server.HttpRange.detectMediaMimeByExtension(filename) ?: when (ext) {
            "md" -> "text/markdown"
            "json" -> "application/json"
            "csv" -> "text/csv"
            "zip" -> "application/zip"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/vnd.rar"
            "tar" -> "application/x-tar"
            "gz" -> "application/gzip"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            "svg" -> "image/svg+xml"
            else -> "application/octet-stream"
        }
    }

    fun detectCategory(filename: String, mimeType: String): FileCategory {
        val ext = detectExtension(filename)
        return when {
            mimeType.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "svg") ->
                FileCategory.IMAGE
            mimeType.startsWith("video/") || ext in setOf("mp4", "mkv", "mov", "avi", "webm", "m4v", "3gp", "3gpp", "ogv", "wmv", "flv", "ts", "m2ts") ->
                FileCategory.VIDEO
            mimeType.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "aac", "ogg", "oga", "m4a", "opus", "wma") ->
                FileCategory.AUDIO
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") ->
                FileCategory.ARCHIVE
            mimeType.startsWith("text/") || ext in setOf(
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
                "txt", "md", "csv", "json", "xml", "rtf", "odt",
            ) -> FileCategory.DOCUMENT
            else -> FileCategory.OTHER
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "0 B"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024.0
        var idx = 0
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        return if (value >= 100) {
            String.format(Locale.US, "%.0f %s", value, units[idx])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[idx])
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "—"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "—"
        return when {
            seconds < 60 -> "${seconds}s left"
            seconds < 3600 -> "${seconds / 60}m ${seconds % 60}s left"
            else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m left"
        }
    }

    fun parseFriendlyDeviceName(userAgent: String, fallbackIp: String): String {
        val ua = userAgent.lowercase(Locale.ROOT)
        val os = when {
            "iphone" in ua -> "iPhone"
            "ipad" in ua -> "iPad"
            "android" in ua -> "Android Device"
            "macintosh" in ua || "mac os x" in ua -> "Mac"
            "windows" in ua -> "Windows PC"
            "cros" in ua -> "Chromebook"
            "linux" in ua -> "Linux PC"
            else -> "Browser"
        }
        val browser = when {
            "edg/" in ua -> "Edge"
            "firefox/" in ua -> "Firefox"
            "chrome/" in ua && "edg/" !in ua -> "Chrome"
            "safari/" in ua && "chrome/" !in ua -> "Safari"
            else -> ""
        }
        return if (browser.isNotEmpty()) "$os · $browser" else "$os ($fallbackIp)"
    }
}

/**
 * Simple sliding-window per-IP rate limiter for pairing and upload protection.
 */
class RateLimiter(
    private val maxRequests: Int,
    private val windowMillis: Long,
) {
    private val hits = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun allow(key: String): Boolean {
        val now = System.currentTimeMillis()
        val queue = hits.computeIfAbsent(key) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && now - queue.first() > windowMillis) {
                queue.removeFirst()
            }
            if (queue.size >= maxRequests) return false
            queue.addLast(now)
            return true
        }
    }

    fun clear() = hits.clear()
}
