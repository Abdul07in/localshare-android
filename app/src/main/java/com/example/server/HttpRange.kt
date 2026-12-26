package com.example.server

import java.util.Locale

sealed interface ByteRangeResult {
    data object Full : ByteRangeResult
    data class Partial(val start: Long, val end: Long) : ByteRangeResult {
        val length: Long get() = (end - start) + 1L
    }
    data object Unsatisfiable : ByteRangeResult
}

object HttpRange {
    const val SAFETY_RESERVE_BYTES: Long = 50L * 1024L * 1024L // 50 MB safety cushion
    const val DEFAULT_CHUNK_SIZE_BYTES: Long = 4L * 1024L * 1024L // 4 MB chunks
    const val STREAM_BUFFER_SIZE: Int = 256 * 1024 // 256 KB streaming buffer for downloads/uploads
    const val INLINE_STREAM_BUFFER_SIZE: Int = 64 * 1024 // 64 KB buffer for responsive inline media playback
    const val GENERAL_IO_BUFFER_SIZE: Int = 16 * 1024 // 16 KB buffer for HTTP headers & JSON responses

    /**
     * Parses a single HTTP Range header (`bytes=start-end`, `bytes=start-`, or `bytes=-suffix`).
     * Returns [ByteRangeResult.Full] when absent or unsupported syntax, [ByteRangeResult.Unsatisfiable]
     * when the requested range falls outside `[0, totalSize - 1]`.
     */
    fun parseSingleByteRange(rangeHeader: String?, totalSize: Long): ByteRangeResult {
        if (rangeHeader.isNullOrBlank()) return ByteRangeResult.Full
        if (totalSize <= 0L) return ByteRangeResult.Unsatisfiable

        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return ByteRangeResult.Full
        val spec = trimmed.substring(6).trim()
        // Multi-range requests fall back to full response per RFC 9110 simplicity
        if (spec.isEmpty() || spec.contains(',')) return ByteRangeResult.Full

        val dash = spec.indexOf('-')
        if (dash < 0) return ByteRangeResult.Unsatisfiable

        val startStr = spec.substring(0, dash).trim()
        val endStr = spec.substring(dash + 1).trim()

        return when {
            startStr.isEmpty() && endStr.isEmpty() -> ByteRangeResult.Unsatisfiable
            startStr.isEmpty() -> {
                // Suffix range: last N bytes
                val suffix = endStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                if (suffix <= 0L) return ByteRangeResult.Unsatisfiable
                val start = (totalSize - suffix).coerceAtLeast(0L)
                ByteRangeResult.Partial(start, totalSize - 1L)
            }
            endStr.isEmpty() -> {
                val start = startStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                if (start < 0L || start >= totalSize) return ByteRangeResult.Unsatisfiable
                ByteRangeResult.Partial(start, totalSize - 1L)
            }
            else -> {
                val start = startStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                val rawEnd = endStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                if (start < 0L || rawEnd < start || start >= totalSize) return ByteRangeResult.Unsatisfiable
                ByteRangeResult.Partial(start, rawEnd.coerceAtMost(totalSize - 1L))
            }
        }
    }

    /**
     * Checks whether an upload of [contentLength] bytes is allowed under [maxUploadSizeMb]
     * (where `0` means Unlimited) and [availableBytes] (minus [reserveBytes]).
     * Returns null when allowed, or a pair of (HTTP status, error message).
     */
    fun checkUploadAllowed(
        contentLength: Long,
        maxUploadSizeMb: Int,
        availableBytes: Long,
        reserveBytes: Long = SAFETY_RESERVE_BYTES,
    ): Pair<Int, String>? {
        if (contentLength < 0L) {
            return 400 to "Invalid upload size."
        }
        if (maxUploadSizeMb > 0) {
            val maxBytes = maxUploadSizeMb.toLong() * 1024L * 1024L
            if (contentLength > maxBytes) {
                val label = if (maxUploadSizeMb >= 1024) {
                    "${maxUploadSizeMb / 1024} GB"
                } else {
                    "$maxUploadSizeMb MB"
                }
                return 413 to "File exceeds maximum upload limit ($label)."
            }
        }
        if (contentLength > 0L && availableBytes > 0L) {
            val usable = (availableBytes - reserveBytes).coerceAtLeast(0L)
            if (contentLength > usable) {
                return 507 to "Not enough free storage space on the device."
            }
        }
        return null
    }

    /**
     * Fallback MIME lookup for common video, audio, and raster image extensions
     * when Android's MimeTypeMap or ContentProvider returns null or `application/octet-stream`.
     */
    fun detectMediaMimeByExtension(filename: String): String? {
        val ext = filename.substringAfterLast('.', "").trim().lowercase(Locale.ROOT)
        if (ext.isEmpty()) return null
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "3gp", "3gpp" -> "video/3gpp"
            "ogv" -> "video/ogg"
            "wmv" -> "video/x-ms-wmv"
            "flv" -> "video/x-flv"
            "ts", "m2ts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "aac" -> "audio/aac"
            "ogg", "oga" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wma" -> "audio/x-ms-wma"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            else -> null
        }
    }

    /**
     * Returns a concrete MIME type for streaming/listing when [declaredMime] is missing or generic.
     */
    fun resolveStreamMimeType(declaredMime: String?, filename: String): String {
        val cleaned = declaredMime?.trim()?.substringBefore(';')?.lowercase(Locale.ROOT).orEmpty()
        if (cleaned.isNotEmpty() && cleaned != "application/octet-stream" && cleaned != "*/*") {
            return declaredMime!!.trim()
        }
        return detectMediaMimeByExtension(filename) ?: "application/octet-stream"
    }

    /**
     * Only allow inline Content-Disposition for safe passive audio, video, and raster image types
     * (explicitly excluding SVG/HTML/XML to prevent XSS when served from the hub origin).
     */
    fun isSafeInlineMediaMime(mimeType: String): Boolean {
        val m = mimeType.trim().lowercase(Locale.ROOT).substringBefore(';')
        return m.startsWith("video/") ||
            m.startsWith("audio/") ||
            (m.startsWith("image/") && m != "image/svg+xml")
    }
}
