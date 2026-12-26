package com.example.ui.screens

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.model.SharedFileItem
import com.example.data.model.WatchPartyMediaType
import com.example.data.model.WatchPartyState
import com.example.ui.theme.LsCobaltBrand
import com.example.ui.theme.LsCobaltDark
import com.example.ui.theme.LsEmeraldTextDark
import com.example.ui.theme.LsRoseTextDark
import com.example.ui.theme.MonoTextStyle
import kotlinx.coroutines.delay
import java.io.File

// Intentional cinema-dark theater palette for crisp contrast in both app themes
private val TheaterBackground = Color(0xFF070A12)
private val TheaterSurface = Color(0xFF121826)
private val TheaterSurfaceElevated = Color(0xFF192235)
private val TheaterBorder = Color(0xFF33415C)
private val TheaterTextPrimary = Color(0xFFF3F6FA)
private val TheaterTextSecondary = Color(0xFFB5C0D4)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchPartyScreen(
    watchPartyState: WatchPartyState,
    activeFile: SharedFileItem?,
    connectedDeviceCount: Int,
    getDiskFile: (SharedFileItem) -> File?,
    parseContentUri: (SharedFileItem) -> Uri?,
    onSyncPlayback: (isPlaying: Boolean?, positionMs: Long?, durationMs: Long?) -> Unit,
    onEndParty: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(watchPartyState.positionMs) }
    var durationMs by remember { mutableLongStateOf(watchPartyState.durationMs) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var surfaceReady by remember { mutableStateOf(false) }
    var pendingHolder by remember { mutableStateOf<SurfaceHolder?>(null) }

    val isVideo = watchPartyState.mediaType == WatchPartyMediaType.VIDEO
    val initialResumeMs = remember(watchPartyState.fileId) { watchPartyState.positionMs }

    fun pauseAndSync() {
        val mp = mediaPlayerRef
        val curPos = if (isPrepared && mp != null) {
            runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
        } else {
            positionMs
        }
        if (isPrepared && mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
            runCatching { mp.pause() }
        }
        isPlaying = false
        positionMs = curPos
        onSyncPlayback(false, curPos, durationMs)
    }

    val handleBack: () -> Unit = {
        pauseAndSync()
        onBack()
    }

    BackHandler(onBack = handleBack)

    // Keep screen awake only while actively playing in the Watch Party
    DisposableEffect(view, isPlaying) {
        val prev = view.keepScreenOn
        view.keepScreenOn = isPlaying
        onDispose { view.keepScreenOn = prev }
    }

    // Pause cleanly when app moves to background so viewers don't drift
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && isPlaying) {
                pauseAndSync()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Close automatically if party becomes inactive externally (e.g. file deleted or server stopped)
    LaunchedEffect(watchPartyState.active) {
        if (!watchPartyState.active) {
            onBack()
        }
    }

    // Prepare native MediaPlayer once for the active file
    DisposableEffect(watchPartyState.fileId, activeFile?.id) {
        val targetFile = activeFile
        if (targetFile == null) {
            playbackError = "This media file is no longer available."
            onDispose { }
        } else {
            isPrepared = false
            playbackError = null
            val mp = MediaPlayer()
            mediaPlayerRef = mp
            try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(
                            if (isVideo) AudioAttributes.CONTENT_TYPE_MOVIE
                            else AudioAttributes.CONTENT_TYPE_MUSIC,
                        )
                        .build(),
                )
                val directUri = if (targetFile.isDirect) parseContentUri(targetFile) else null
                val diskFile = if (!targetFile.isDirect) getDiskFile(targetFile) else null
                when {
                    directUri != null -> mp.setDataSource(context, directUri)
                    diskFile != null && diskFile.exists() -> mp.setDataSource(diskFile.absolutePath)
                    else -> {
                        playbackError = "Could not open media source for playback."
                    }
                }
                if (playbackError == null) {
                    if (isVideo && surfaceReady && pendingHolder != null) {
                        runCatching { mp.setDisplay(pendingHolder) }
                    }
                    mp.setOnVideoSizeChangedListener { _, w, h ->
                        if (w > 0 && h > 0) {
                            videoWidth = w
                            videoHeight = h
                        }
                    }
                    mp.setOnPreparedListener { player ->
                        isPrepared = true
                        val dur = player.duration.toLong().coerceAtLeast(0L)
                        durationMs = dur
                        val resumeAt = initialResumeMs.coerceIn(0L, dur.takeIf { it > 0L } ?: initialResumeMs)
                        if (resumeAt > 0L) {
                            runCatching { player.seekTo(resumeAt.toInt()) }
                            positionMs = resumeAt
                        }
                        if (isMuted) player.setVolume(0f, 0f)
                        onSyncPlayback(false, positionMs, dur)
                    }
                    mp.setOnCompletionListener { player ->
                        isPlaying = false
                        val endPos = durationMs.takeIf { it > 0L } ?: player.currentPosition.toLong()
                        positionMs = endPos
                        onSyncPlayback(false, endPos, durationMs)
                    }
                    mp.setOnErrorListener { _, what, extra ->
                        isPlaying = false
                        isPrepared = false
                        playbackError = "Playback error ($what/$extra). This format may not be supported on this device."
                        onSyncPlayback(false, positionMs, durationMs)
                        true
                    }
                    mp.prepareAsync()
                }
            } catch (t: Throwable) {
                playbackError = t.message ?: "Unable to start media player."
            }

            onDispose {
                mediaPlayerRef = null
                runCatching { mp.reset() }
                runCatching { mp.release() }
            }
        }
    }

    // Attach surface display when ready for video
    LaunchedEffect(isVideo, surfaceReady, pendingHolder, mediaPlayerRef) {
        val mp = mediaPlayerRef ?: return@LaunchedEffect
        if (isVideo && surfaceReady && pendingHolder != null) {
            runCatching { mp.setDisplay(pendingHolder) }
        }
    }

    // Poll current position & push periodic 5s sync beacon while playing
    LaunchedEffect(isPrepared, isPlaying) {
        if (!isPrepared) return@LaunchedEffect
        var tick = 0
        while (isPlaying) {
            val mp = mediaPlayerRef ?: break
            val cur = runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
            if (!isScrubbing) positionMs = cur
            tick++
            if (tick % 10 == 0) {
                onSyncPlayback(true, cur, durationMs)
            }
            delay(500L)
        }
    }

    val togglePlayPause: () -> Unit = {
        val mp = mediaPlayerRef
        if (isPrepared && mp != null) {
            if (isPlaying) {
                val cur = runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
                runCatching { mp.pause() }
                isPlaying = false
                positionMs = cur
                onSyncPlayback(false, cur, durationMs)
            } else {
                val cur = if (durationMs > 0L && positionMs >= durationMs - 250L) {
                    runCatching { mp.seekTo(0) }
                    0L
                } else {
                    runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
                }
                runCatching { mp.start() }
                isPlaying = true
                positionMs = cur
                onSyncPlayback(true, cur, durationMs)
            }
        }
    }

    val seekTo: (Long) -> Unit = { targetMs ->
        val mp = mediaPlayerRef
        val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        if (isPrepared && mp != null) {
            runCatching { mp.seekTo(clamped.toInt()) }
        }
        positionMs = clamped
        onSyncPlayback(isPlaying, clamped, durationMs)
    }

    val toggleMute: () -> Unit = {
        val nextMuted = !isMuted
        isMuted = nextMuted
        mediaPlayerRef?.let { mp ->
            val v = if (nextMuted) 0f else 1f
            runCatching { mp.setVolume(v, v) }
        }
    }

    val displayPosMs = if (isScrubbing && durationMs > 0L) {
        (scrubFraction * durationMs).toLong()
    } else {
        positionMs
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(TheaterBackground, Color(0xFF0A101E), TheaterBackground),
                ),
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = handleBack,
                    modifier = Modifier.testTag("watch_party_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = TheaterTextPrimary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = watchPartyState.fileName.ifBlank { "Watch Party" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TheaterTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isPlaying) {
                            "Live · Synced for $connectedDeviceCount device${if (connectedDeviceCount == 1) "" else "s"}"
                        } else {
                            "Paused · Host controls playback"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isPlaying) LsEmeraldTextDark else TheaterTextSecondary,
                    )
                }
                TextButton(
                    onClick = {
                        mediaPlayerRef?.let { mp -> runCatching { mp.pause() } }
                        isPlaying = false
                        onEndParty()
                        onBack()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("watch_party_end_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.StopCircle,
                        contentDescription = null,
                        tint = LsRoseTextDark,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_end_party),
                        color = LsRoseTextDark,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Stage: Video Surface or Atmospheric Audio Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
                shape = RoundedCornerShape(28.dp),
                color = TheaterSurface,
                border = BorderStroke(1.dp, TheaterBorder),
            ) {
                if (playbackError != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LiveTv,
                            contentDescription = null,
                            tint = LsRoseTextDark,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = playbackError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TheaterTextPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = {
                                onEndParty()
                                onBack()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LsCobaltBrand),
                        ) {
                            Text("Close Watch Party", color = Color.White)
                        }
                    }
                } else if (isVideo) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 210.dp)
                            .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        val targetRatio = if (videoWidth > 0 && videoHeight > 0) {
                            (videoWidth.toFloat() / videoHeight.toFloat()).coerceIn(0.6f, 2.4f)
                        } else {
                            16f / 9f
                        }
                        val stageWidth = maxWidth
                        val stageHeight = (stageWidth / targetRatio).coerceIn(210.dp, 460.dp)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(stageHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            AndroidView(
                                modifier = Modifier
                                    .width(
                                        if (targetRatio > (stageWidth / stageHeight)) stageWidth
                                        else stageHeight * targetRatio,
                                    )
                                    .height(
                                        if (targetRatio > (stageWidth / stageHeight)) stageWidth / targetRatio
                                        else stageHeight,
                                    ),
                                factory = { ctx ->
                                    SurfaceView(ctx).apply {
                                        holder.addCallback(object : SurfaceHolder.Callback {
                                            override fun surfaceCreated(holder: SurfaceHolder) {
                                                pendingHolder = holder
                                                surfaceReady = true
                                                mediaPlayerRef?.let { mp ->
                                                    runCatching { mp.setDisplay(holder) }
                                                }
                                            }

                                            override fun surfaceChanged(
                                                holder: SurfaceHolder,
                                                format: Int,
                                                width: Int,
                                                height: Int,
                                            ) {
                                                pendingHolder = holder
                                            }

                                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                                surfaceReady = false
                                                pendingHolder = null
                                                mediaPlayerRef?.let { mp ->
                                                    runCatching { mp.setDisplay(null) }
                                                }
                                            }
                                        })
                                    }
                                },
                            )

                            if (!isPrepared) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(color = LsCobaltDark)
                                    Text(
                                        text = "Preparing video…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TheaterTextSecondary,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    AudioWatchPartyStage(
                        title = watchPartyState.fileName,
                        isPlaying = isPlaying,
                        isPrepared = isPrepared,
                    )
                }
            }

            // Host playback controls card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
                shape = RoundedCornerShape(26.dp),
                color = TheaterSurfaceElevated,
                border = BorderStroke(1.dp, TheaterBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Slider(
                        value = if (durationMs > 0L) {
                            if (isScrubbing) scrubFraction
                            else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                        onValueChange = { fraction ->
                            isScrubbing = true
                            scrubFraction = fraction
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0L) {
                                seekTo((scrubFraction * durationMs).toLong())
                            }
                            isScrubbing = false
                        },
                        enabled = isPrepared && durationMs > 0L,
                        colors = SliderDefaults.colors(
                            thumbColor = LsCobaltDark,
                            activeTrackColor = LsCobaltDark,
                            inactiveTrackColor = Color(0x52FFFFFF),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("watch_party_seek_slider"),
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = formatMediaTime(displayPosMs),
                            style = MonoTextStyle.copy(fontSize = 13.sp),
                            color = TheaterTextPrimary,
                        )
                        Text(
                            text = formatMediaTime(durationMs),
                            style = MonoTextStyle.copy(fontSize = 13.sp),
                            color = TheaterTextSecondary,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = toggleMute,
                            modifier = Modifier.testTag("watch_party_mute_button"),
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff
                                else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = stringResource(
                                    if (isMuted) R.string.cd_watch_party_unmute else R.string.cd_watch_party_mute,
                                ),
                                tint = TheaterTextPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = { seekTo(positionMs - 10_000L) },
                            enabled = isPrepared,
                            modifier = Modifier.testTag("watch_party_rewind_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = stringResource(R.string.cd_watch_party_rewind),
                                tint = TheaterTextPrimary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Surface(
                            onClick = togglePlayPause,
                            enabled = isPrepared,
                            shape = CircleShape,
                            color = LsCobaltBrand,
                            modifier = Modifier
                                .size(64.dp)
                                .testTag("watch_party_play_pause_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(
                                        if (isPlaying) R.string.cd_watch_party_pause else R.string.cd_watch_party_play,
                                    ),
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        IconButton(
                            onClick = { seekTo(positionMs + 10_000L) },
                            enabled = isPrepared,
                            modifier = Modifier.testTag("watch_party_forward_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = stringResource(R.string.cd_watch_party_forward),
                                tint = TheaterTextPrimary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(56.dp))
                    }

                    Text(
                        text = "Authenticated devices on your Wi-Fi or hotspot can join from the web link and stay synced automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TheaterTextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioWatchPartyStage(
    title: String,
    isPlaying: Boolean,
    isPrepared: Boolean,
) {
    val transition = rememberInfiniteTransition(label = "audio_eq")
    val barScales = listOf(0.45f, 0.85f, 0.65f, 1.0f, 0.55f).mapIndexed { idx, base ->
        transition.animateFloat(
            initialValue = base * 0.35f,
            targetValue = base,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 480 + idx * 90, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "eq_bar_$idx",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Surface(
            modifier = Modifier.size(96.dp),
            shape = CircleShape,
            color = LsCobaltDark.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, LsCobaltDark.copy(alpha = 0.45f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = LsCobaltDark,
                    modifier = Modifier.size(44.dp),
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.height(34.dp),
        ) {
            barScales.forEach { anim ->
                val heightFraction = if (isPlaying) anim.value else 0.22f
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height((34f * heightFraction).dp)
                        .clip(CircleShape)
                        .background(if (isPlaying) LsCobaltDark else TheaterBorder),
                )
            }
        }

        Text(
            text = title.ifBlank { "Audio Watch Party" },
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = TheaterTextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        if (!isPrepared) {
            Text(
                text = "Loading audio track…",
                style = MaterialTheme.typography.bodySmall,
                color = TheaterTextSecondary,
            )
        }
    }
}

private fun formatMediaTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        "%d:%02d:%02d".format(hrs, mins, secs)
    } else {
        "%d:%02d".format(mins, secs)
    }
}
