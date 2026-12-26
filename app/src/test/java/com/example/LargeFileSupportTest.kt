package com.example

import com.example.server.ByteRangeResult
import com.example.server.ChunkAppendResult
import com.example.server.HttpRange
import com.example.server.ResumableUploadManager
import com.example.server.SpeedEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

class LargeFileSupportTest {

    @Test
    fun parseSingleByteRangeHandlesStandardAndEdgeCases() {
        assertEquals(ByteRangeResult.Full, HttpRange.parseSingleByteRange(null, 1000L))
        assertEquals(ByteRangeResult.Full, HttpRange.parseSingleByteRange("", 1000L))
        assertEquals(ByteRangeResult.Partial(0L, 99L), HttpRange.parseSingleByteRange("bytes=0-99", 1000L))
        assertEquals(ByteRangeResult.Partial(500L, 999L), HttpRange.parseSingleByteRange("bytes=500-", 1000L))
        assertEquals(ByteRangeResult.Partial(950L, 999L), HttpRange.parseSingleByteRange("bytes=-50", 1000L))
        assertEquals(ByteRangeResult.Partial(0L, 999L), HttpRange.parseSingleByteRange("bytes=0-99999", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRange.parseSingleByteRange("bytes=1000-1200", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRange.parseSingleByteRange("bytes=200-100", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRange.parseSingleByteRange("bytes=-0", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRange.parseSingleByteRange("bytes=0-1", 0L))
        assertEquals(ByteRangeResult.Full, HttpRange.parseSingleByteRange("bytes=0-10, 20-30", 1000L))
    }

    @Test
    fun checkUploadAllowedSupportsUnlimitedAndSafetyReserve() {
        val gb10 = 10L * 1024L * 1024L * 1024L
        val gb12 = 12L * 1024L * 1024L * 1024L

        // Unlimited (0) allows 10 GB when 12 GB free
        assertNull(HttpRange.checkUploadAllowed(gb10, maxUploadSizeMb = 0, availableBytes = gb12))

        // Unlimited still enforces 50 MB safety reserve
        val mb100 = 100L * 1024L * 1024L
        val mb120 = 120L * 1024L * 1024L
        val spaceErr = HttpRange.checkUploadAllowed(mb100, maxUploadSizeMb = 0, availableBytes = mb120)
        assertNotNull(spaceErr)
        assertEquals(507, spaceErr!!.first)

        // Capped limit returns 413
        val capErr = HttpRange.checkUploadAllowed(mb100, maxUploadSizeMb = 50, availableBytes = gb12)
        assertNotNull(capErr)
        assertEquals(413, capErr!!.first)
    }

    @Test
    fun safeInlineMediaMimeExcludesSvgAndHtml() {
        assertTrue(HttpRange.isSafeInlineMediaMime("video/mp4"))
        assertTrue(HttpRange.isSafeInlineMediaMime("audio/mpeg"))
        assertTrue(HttpRange.isSafeInlineMediaMime("image/png"))
        assertFalse(HttpRange.isSafeInlineMediaMime("image/svg+xml"))
        assertFalse(HttpRange.isSafeInlineMediaMime("text/html"))
        assertFalse(HttpRange.isSafeInlineMediaMime("application/pdf"))
    }

    @Test
    fun resolveStreamMimeTypeResolvesGenericMediaExtensions() {
        assertEquals("video/mp4", HttpRange.resolveStreamMimeType("application/octet-stream", "clip.mp4"))
        assertEquals("video/x-matroska", HttpRange.resolveStreamMimeType("", "movie.mkv"))
        assertEquals("video/quicktime", HttpRange.resolveStreamMimeType(null, "iphone.MOV"))
        assertEquals("audio/mp4", HttpRange.resolveStreamMimeType("application/octet-stream", "song.m4a"))
        assertEquals("audio/flac", HttpRange.resolveStreamMimeType("*/*", "track.flac"))
        assertEquals("audio/opus", HttpRange.resolveStreamMimeType("application/octet-stream", "voice.opus"))
        assertEquals("video/webm", HttpRange.resolveStreamMimeType("video/webm", "demo.bin"))
        assertEquals("application/octet-stream", HttpRange.resolveStreamMimeType("application/octet-stream", "data.bin"))
    }

    @Test
    fun speedEstimatorSmoothsSpikesWithEma() {
        val estimator = SpeedEstimator(alpha = 0.5)
        estimator.reset(0L, 1_000L)
        val first = estimator.sample(1_000_000L, 2_000L) // 1 MB/s
        assertEquals(1_000_000L, first)

        val second = estimator.sample(4_000_000L, 3_000L) // 3 MB/s instant -> 2 MB/s smoothed
        assertEquals(2_000_000L, second)
    }

    @Test
    fun resumableUploadManagerHandlesSequentialChunksConflictAndCleanup() {
        val tempRoot = Files.createTempDirectory("localshare_chunk_test").toFile()
        try {
            val manager = ResumableUploadManager(tempRoot)
            val part1 = "Hello ".toByteArray()
            val part2 = "World!".toByteArray()
            val total = (part1.size + part2.size).toLong()

            val session = manager.initSession(
                sanitizedName = "greeting.txt",
                totalBytes = total,
                clientIp = "192.168.1.25",
                peerName = "Laptop",
                transferId = "t-1",
                cancelFlag = AtomicBoolean(false),
            )

            // First chunk OK (not yet complete)
            val r1 = manager.appendChunk(session, 0L, part1.size.toLong(), ByteArrayInputStream(part1)) {}
            assertTrue(r1 is ChunkAppendResult.Ok)
            val ok1 = r1 as ChunkAppendResult.Ok
            assertEquals(part1.size.toLong(), ok1.bytesReceived)
            assertFalse(ok1.completed)

            // Wrong offset triggers 409 Conflict with authoritative offset
            val conflict = manager.appendChunk(session, 0L, part2.size.toLong(), ByteArrayInputStream(part2)) {}
            assertTrue(conflict is ChunkAppendResult.OffsetConflict)
            assertEquals(part1.size.toLong(), (conflict as ChunkAppendResult.OffsetConflict).expectedOffset)

            // Resume with correct offset completes upload
            val r2 = manager.appendChunk(session, part1.size.toLong(), part2.size.toLong(), ByteArrayInputStream(part2)) {}
            assertTrue(r2 is ChunkAppendResult.Ok)
            val ok2 = r2 as ChunkAppendResult.Ok
            assertEquals(total, ok2.bytesReceived)
            assertTrue(ok2.completed)
            assertEquals("Hello World!", ok2.tempFile.readText())

            manager.consumeSession(session.uploadId)
            assertNull(manager.getSession(session.uploadId, "192.168.1.25"))

            // Cancel removes temp file cleanly
            val s2 = manager.initSession("abort.bin", 100L, "192.168.1.25", "Laptop", "t-2", AtomicBoolean(false))
            assertTrue(s2.tempFile.exists())
            assertTrue(manager.removeAndDelete(s2.uploadId))
            assertFalse(s2.tempFile.exists())

            manager.clearAll()
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
