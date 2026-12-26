package com.example

import com.example.data.model.FileCategory
import com.example.data.model.FileSource
import com.example.data.model.SharedFileItem
import com.example.data.model.WatchPartyMediaType
import com.example.server.DriftCorrection
import com.example.server.WatchPartyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPartyManagerTest {

    private fun sampleVideo(id: String = "v1") = SharedFileItem(
        id = id,
        name = "movie.mp4",
        extension = "mp4",
        mimeType = "video/mp4",
        sizeBytes = 50_000_000L,
        category = FileCategory.VIDEO,
        source = FileSource.SHARED,
        addedAt = 1_000L,
        relativePath = "movie.mp4",
    )

    private fun sampleAudio(id: String = "a1") = SharedFileItem(
        id = id,
        name = "track.mp3",
        extension = "mp3",
        mimeType = "audio/mpeg",
        sizeBytes = 5_000_000L,
        category = FileCategory.AUDIO,
        source = FileSource.SHARED,
        addedAt = 1_000L,
        relativePath = "track.mp3",
    )

    private fun sampleDoc(id: String = "d1") = SharedFileItem(
        id = id,
        name = "notes.pdf",
        extension = "pdf",
        mimeType = "application/pdf",
        sizeBytes = 100_000L,
        category = FileCategory.DOCUMENT,
        source = FileSource.SHARED,
        addedAt = 1_000L,
        relativePath = "notes.pdf",
    )

    @Test
    fun detectMediaTypeIdentifiesVideoAudioAndRejectsDocs() {
        assertEquals(WatchPartyMediaType.VIDEO, WatchPartyManager.detectWatchPartyMediaType(sampleVideo()))
        assertEquals(WatchPartyMediaType.AUDIO, WatchPartyManager.detectWatchPartyMediaType(sampleAudio()))
        assertNull(WatchPartyManager.detectWatchPartyMediaType(sampleDoc()))
    }

    @Test
    fun startPlayPauseSeekAndStopEmitIncreasingRevisions() {
        var now = 10_000L
        var emissions = 0
        val manager = WatchPartyManager(
            clock = { now },
            onStateChanged = { emissions++ },
        )

        val started = manager.startParty(sampleVideo(), WatchPartyMediaType.VIDEO)
        assertTrue(started.active)
        assertEquals(1L, started.revision)
        assertFalse(started.isPlaying)
        assertTrue(started.hostOnlyControl)

        now = 12_000L
        val playing = manager.updatePlayback(isPlaying = true, positionMs = 5_000L, durationMs = 120_000L)
        assertTrue(playing.isPlaying)
        assertEquals(5_000L, playing.positionMs)
        assertEquals(120_000L, playing.durationMs)
        assertEquals(2L, playing.revision)

        // Projected position advances cleanly with server clock while playing
        assertEquals(8_500L, WatchPartyManager.projectedPositionMs(playing, estimatedServerNowMs = 15_500L))

        // Pausing clamps and stops projection growth
        val paused = manager.updatePlayback(isPlaying = false, positionMs = 150_000L)
        assertFalse(paused.isPlaying)
        assertEquals(120_000L, paused.positionMs)
        assertEquals(120_000L, WatchPartyManager.projectedPositionMs(paused, estimatedServerNowMs = 20_000L))

        // Deleting active file ends the party automatically
        manager.onFileDeleted("v1")
        assertFalse(manager.snapshot().active)
        assertEquals(4, emissions)
    }

    @Test
    fun driftCorrectionIgnoresSmallNudgesMediumAndSeeksLarge() {
        assertEquals(
            DriftCorrection.None,
            WatchPartyManager.computeDriftCorrection(currentPositionMs = 10_000L, targetPositionMs = 10_250L),
        )
        assertEquals(
            DriftCorrection.NudgeSpeed(WatchPartyManager.SPEED_CATCH_UP),
            WatchPartyManager.computeDriftCorrection(currentPositionMs = 10_000L, targetPositionMs = 10_800L),
        )
        assertEquals(
            DriftCorrection.NudgeSpeed(WatchPartyManager.SPEED_SLOW_DOWN),
            WatchPartyManager.computeDriftCorrection(currentPositionMs = 10_800L, targetPositionMs = 10_000L),
        )
        assertEquals(
            DriftCorrection.SeekTo(15_000L),
            WatchPartyManager.computeDriftCorrection(currentPositionMs = 10_000L, targetPositionMs = 15_000L),
        )
    }
}
