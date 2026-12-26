package com.example.server

import com.example.data.model.FileCategory
import com.example.data.model.SharedFileItem
import com.example.data.model.WatchPartyMediaType
import com.example.data.model.WatchPartyState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface DriftCorrection {
    data object None : DriftCorrection
    data class NudgeSpeed(val rate: Float) : DriftCorrection
    data class SeekTo(val targetMs: Long) : DriftCorrection
}

/**
 * In-memory authoritative state holder for the offline Watch Party room.
 * Uses server-epoch timestamps so authenticated peers can calculate clock offset
 * locally with zero internet/NTP dependency.
 */
class WatchPartyManager(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onStateChanged: (WatchPartyState) -> Unit = {},
) {
    private val _state = MutableStateFlow(WatchPartyState(serverNowMs = clock()))
    val state: StateFlow<WatchPartyState> = _state.asStateFlow()

    @Synchronized
    fun snapshot(): WatchPartyState {
        val now = clock()
        return _state.value.copy(serverNowMs = now)
    }

    @Synchronized
    fun startParty(file: SharedFileItem, mediaType: WatchPartyMediaType): WatchPartyState {
        val now = clock()
        val next = WatchPartyState(
            active = true,
            fileId = file.id,
            fileName = file.name,
            mimeType = HttpRange.resolveStreamMimeType(file.mimeType, file.name),
            mediaType = mediaType,
            durationMs = 0L,
            isPlaying = false,
            positionMs = 0L,
            updatedAtEpochMs = now,
            revision = _state.value.revision + 1L,
            serverNowMs = now,
            hostOnlyControl = true,
        )
        _state.value = next
        onStateChanged(next)
        return next
    }

    @Synchronized
    fun updatePlayback(
        isPlaying: Boolean? = null,
        positionMs: Long? = null,
        durationMs: Long? = null,
    ): WatchPartyState {
        val current = _state.value
        if (!current.active) return snapshot()
        val now = clock()
        val nextDuration = durationMs?.coerceAtLeast(0L)?.takeIf { it > 0L } ?: current.durationMs
        val rawPos = positionMs?.coerceAtLeast(0L) ?: projectedPositionMs(current, now)
        val clampedPos = if (nextDuration > 0L) rawPos.coerceIn(0L, nextDuration) else rawPos
        val next = current.copy(
            isPlaying = isPlaying ?: current.isPlaying,
            positionMs = clampedPos,
            durationMs = nextDuration,
            updatedAtEpochMs = now,
            revision = current.revision + 1L,
            serverNowMs = now,
        )
        _state.value = next
        onStateChanged(next)
        return next
    }

    @Synchronized
    fun stopParty(): WatchPartyState {
        val current = _state.value
        if (!current.active) return snapshot()
        val now = clock()
        val next = WatchPartyState(
            active = false,
            revision = current.revision + 1L,
            serverNowMs = now,
            hostOnlyControl = true,
        )
        _state.value = next
        onStateChanged(next)
        return next
    }

    @Synchronized
    fun onFileDeleted(fileId: String) {
        if (_state.value.active && _state.value.fileId == fileId) {
            stopParty()
        }
    }

    companion object {
        const val DRIFT_IGNORE_MS = 350L
        const val DRIFT_SEEK_THRESHOLD_MS = 2_000L
        const val SPEED_CATCH_UP = 1.06f
        const val SPEED_SLOW_DOWN = 0.94f

        fun detectWatchPartyMediaType(item: SharedFileItem): WatchPartyMediaType? {
            val resolvedMime = HttpRange.resolveStreamMimeType(item.mimeType, item.name)
            return when {
                resolvedMime.startsWith("video/", ignoreCase = true) -> WatchPartyMediaType.VIDEO
                resolvedMime.startsWith("audio/", ignoreCase = true) -> WatchPartyMediaType.AUDIO
                item.category == FileCategory.VIDEO -> WatchPartyMediaType.VIDEO
                item.category == FileCategory.AUDIO -> WatchPartyMediaType.AUDIO
                else -> null
            }
        }

        fun projectedPositionMs(state: WatchPartyState, estimatedServerNowMs: Long): Long {
            if (!state.active) return 0L
            val base = state.positionMs.coerceAtLeast(0L)
            val projected = if (state.isPlaying) {
                val elapsed = (estimatedServerNowMs - state.updatedAtEpochMs).coerceAtLeast(0L)
                base + elapsed
            } else {
                base
            }
            return if (state.durationMs > 0L) projected.coerceIn(0L, state.durationMs) else projected
        }

        /**
         * Gentle drift correction policy:
         * - < 350ms drift: keep 1.0x speed (invisible to viewers)
         * - 350ms..1999ms drift: gently nudge playback rate (1.06x / 0.94x)
         * - >= 2000ms drift: jump directly to targetMs
         */
        fun computeDriftCorrection(
            currentPositionMs: Long,
            targetPositionMs: Long,
        ): DriftCorrection {
            val driftMs = targetPositionMs - currentPositionMs
            val absDrift = kotlin.math.abs(driftMs)
            return when {
                absDrift < DRIFT_IGNORE_MS -> DriftCorrection.None
                absDrift >= DRIFT_SEEK_THRESHOLD_MS -> DriftCorrection.SeekTo(targetPositionMs.coerceAtLeast(0L))
                driftMs > 0L -> DriftCorrection.NudgeSpeed(SPEED_CATCH_UP)
                else -> DriftCorrection.NudgeSpeed(SPEED_SLOW_DOWN)
            }
        }
    }
}
