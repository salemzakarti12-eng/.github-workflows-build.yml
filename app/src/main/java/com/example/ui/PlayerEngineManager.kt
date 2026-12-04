package com.example.ui

import android.content.Context
import android.net.Uri
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.AspectRatioMode
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout

enum class PlayerEngine(val title: String, val description: String) {
    AUTO("Auto (Smart Fallback)", "Starts with ExoPlayer, switches to VLC automatically on error"),
    EXO("ExoPlayer (Default)", "Fastest channel zapping, best for Multi-View & PiP"),
    VLC("LibVLC Engine", "Maximum codec support (AC3, DTS, MKV, older streams)")
}

object PlayerEnginePrefs {
    private const val PREFS_NAME = "hypnostream_engine_prefs"
    private const val KEY_DEFAULT_ENGINE = "default_player_engine"

    fun saveDefaultEngine(context: Context, engine: PlayerEngine) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_DEFAULT_ENGINE, engine.name).apply()
    }

    fun getDefaultEngine(context: Context): PlayerEngine {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_DEFAULT_ENGINE, PlayerEngine.AUTO.name)
        return try {
            PlayerEngine.valueOf(saved ?: PlayerEngine.AUTO.name)
        } catch (e: Exception) {
            PlayerEngine.AUTO
        }
    }
}

object VlcPositionBridge {
    @Volatile
    var activeStreamUrl: String? = null

    @Volatile
    var lastPositionMs: Long = 0L

    @Volatile
    var lastDurationMs: Long = 0L

    fun update(streamUrl: String, posMs: Long, durationMs: Long) {
        if (posMs > 0L) {
            activeStreamUrl = streamUrl
            lastPositionMs = posMs
            lastDurationMs = durationMs
        }
    }

    fun clear() {
        activeStreamUrl = null
        lastPositionMs = 0L
        lastDurationMs = 0L
    }

    fun saveDirectToPrefs(context: Context, itemKey: String, posMs: Long) {
        if (posMs <= 5_000L || itemKey.isBlank()) return
        try {
            val prefs = context.getSharedPreferences("hypnostream_playback_positions", Context.MODE_PRIVATE)
            prefs.edit().putLong(itemKey, posMs).apply()
        } catch (_: Exception) {}
    }
}

data class VlcTrackInfo(
    val id: Int,
    val name: String
)

data class VlcSubtitleStyle(
    val textColorRgb: Int = 0xFFFFFF,
    val bgColorRgb: Int = 0x000000,
    val bgAlpha: Float = 0.0f,
    val textSizeScale: Float = 1.05f,
    val bottomPaddingFraction: Float = 0.08f
)

class VlcPlayerController {
    var mediaPlayer: MediaPlayer? = null

    fun seekTo(positionMs: Long) {
        try {
            mediaPlayer?.let { mp ->
                if (mp.isSeekable && positionMs >= 0L) {
                    mp.time = positionMs
                }
            }
        } catch (_: Exception) {}
    }

    fun seekRelative(deltaMs: Long) {
        try {
            mediaPlayer?.let { mp ->
                if (mp.isSeekable) {
                    val target = (mp.time + deltaMs).coerceAtLeast(0L)
                    mp.time = target
                }
            }
        } catch (_: Exception) {}
    }

    fun getAudioTracks(): List<VlcTrackInfo> {
        return try {
            mediaPlayer?.audioTracks?.map { VlcTrackInfo(it.id, it.name) } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getSelectedAudioTrackId(): Int {
        return try {
            mediaPlayer?.audioTrack ?: -1
        } catch (_: Exception) {
            -1
        }
    }

    fun setAudioTrack(id: Int) {
        try {
            mediaPlayer?.audioTrack = id
        } catch (_: Exception) {}
    }

    fun getSubtitleTracks(): List<VlcTrackInfo> {
        return try {
            mediaPlayer?.spuTracks?.map { VlcTrackInfo(it.id, it.name) } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getSelectedSubtitleTrackId(): Int {
        return try {
            mediaPlayer?.spuTrack ?: -1
        } catch (_: Exception) {
            -1
        }
    }

    fun setSubtitleTrack(id: Int) {
        try {
            mediaPlayer?.spuTrack = id
        } catch (_: Exception) {}
    }

    fun setSubtitleDelayMs(offsetMs: Long) {
        try {
            mediaPlayer?.spuDelay = offsetMs * 1000L
        } catch (_: Exception) {}
    }

    fun setAudioDelayMs(offsetMs: Long) {
        try {
            mediaPlayer?.audioDelay = offsetMs * 1000L
        } catch (_: Exception) {}
    }

    fun getAudioDelayMs(): Long {
        return try {
            (mediaPlayer?.audioDelay ?: 0L) / 1000L
        } catch (_: Exception) {
            0L
        }
    }

    fun addExternalSubtitle(uri: Uri) {
        try {
            mediaPlayer?.addSlave(IMedia.Slave.Type.Subtitle, uri, true)
        } catch (_: Exception) {}
    }
}

@Composable
fun DefaultPlayerSettingCard() {
    val context = LocalContext.current
    var selectedEngine by remember { mutableStateOf(PlayerEnginePrefs.getDefaultEngine(context)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF161B26), RoundedCornerShape(14.dp))
            .padding(16.dp)
    ) {
        Text(
            text = "Default Video Player Engine",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Choose which player opens streams by default",
            color = Color(0xFF94A3B8),
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(12.dp))

        PlayerEngine.values().forEach { engine ->
            val isSelected = selectedEngine == engine
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSelected) Color(0xFF2563EB).copy(alpha = 0.25f)
                        else Color(0xFF0F172A).copy(alpha = 0.6f)
                    )
                    .clickable {
                        selectedEngine = engine
                        PlayerEnginePrefs.saveDefaultEngine(context, engine)
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = isSelected,
                    onClick = null,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = Color(0xFF3B82F6),
                        unselectedColor = Color.Gray
                    )
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = engine.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = engine.description,
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun VlcVideoPlayer(
    streamUrl: String,
    isPlaying: Boolean = true,
    initialPositionMs: Long = 0L,
    subtitleStyle: VlcSubtitleStyle = VlcSubtitleStyle(),
    aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    controller: VlcPlayerController = remember { VlcPlayerController() },
    modifier: Modifier = Modifier,
    onBufferingChanged: (Boolean) -> Unit = {},
    onProgressChanged: (currentMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onError: () -> Unit = {}
) {
    val context = LocalContext.current
    val textColorDec = subtitleStyle.textColorRgb and 0x00FFFFFF
    val bgColorDec = subtitleStyle.bgColorRgb and 0x00FFFFFF
    val bgOpacity = (subtitleStyle.bgAlpha.coerceIn(0f, 1f) * 255).toInt()
    val subScalePercent = (subtitleStyle.textSizeScale * 100).toInt().coerceIn(50, 250)
    val subMarginPx = (subtitleStyle.bottomPaddingFraction * 650f).toInt().coerceIn(10, 600)

    var lastKnownTimeMs by remember(streamUrl) { mutableLongStateOf(initialPositionMs) }
    var isViewAttached by remember { mutableStateOf(false) }

    val styleSignature = "${textColorDec}_${bgColorDec}_${bgOpacity}_${subScalePercent}_${subMarginPx}"

    val libVlc = remember(styleSignature) {
        LibVLC(
            context.applicationContext,
            arrayListOf(
                "--no-drop-late-frames",
                "--no-skip-frames",
                "--rtsp-tcp",
                "--network-caching=1500",
                "--http-reconnect",
                "--http-user-agent=ExoPlayerLib/2.19.1 (Linux; Android 14) HypnoStream",
                "--freetype-color=$textColorDec",
                "--freetype-background-color=$bgColorDec",
                "--freetype-background-opacity=$bgOpacity",
                "--freetype-outline-thickness=2",
                "--sub-text-scale=$subScalePercent",
                "--sub-margin=$subMarginPx"
            )
        )
    }

    val mediaPlayer = remember(libVlc) {
        MediaPlayer(libVlc).also { controller.mediaPlayer = it }
    }

    LaunchedEffect(isPlaying, mediaPlayer, isViewAttached) {
        if (!isViewAttached) return@LaunchedEffect
        try {
            if (isPlaying) {
                if (!mediaPlayer.isPlaying) mediaPlayer.play()
            } else {
                if (mediaPlayer.isPlaying) mediaPlayer.pause()
            }
        } catch (_: Exception) {}
    }

    LaunchedEffect(aspectRatioMode, mediaPlayer, isViewAttached) {
        if (!isViewAttached) return@LaunchedEffect
        try {
            mediaPlayer.videoScale = when (aspectRatioMode) {
                AspectRatioMode.FIT -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
                AspectRatioMode.FILL -> MediaPlayer.ScaleType.SURFACE_FILL
                AspectRatioMode.ZOOM -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                AspectRatioMode.SIXTEEN_BY_NINE -> MediaPlayer.ScaleType.SURFACE_16_9
                AspectRatioMode.FOUR_BY_THREE -> MediaPlayer.ScaleType.SURFACE_4_3
            }
        } catch (_: Exception) {}
    }

    DisposableEffect(streamUrl, mediaPlayer, isViewAttached) {
        if (!isViewAttached) {
            return@DisposableEffect onDispose {}
        }

        val resumeTargetMs = if (lastKnownTimeMs > 2000L) lastKnownTimeMs else initialPositionMs
        var didRestoreInitialSeek = false
        var isDisposed = false
        onBufferingChanged(true)

        mediaPlayer.setEventListener { event ->
            if (isDisposed) return@setEventListener
            try {
                when (event.type) {
                    MediaPlayer.Event.Buffering -> {
                        onBufferingChanged(event.buffering < 100f)
                    }
                    MediaPlayer.Event.Playing -> {
                        onBufferingChanged(false)
                        if (!didRestoreInitialSeek && resumeTargetMs > 2000L && mediaPlayer.isSeekable) {
                            didRestoreInitialSeek = true
                            mediaPlayer.time = resumeTargetMs
                        }
                    }
                    MediaPlayer.Event.TimeChanged -> {
                        onBufferingChanged(false)
                        if (!didRestoreInitialSeek && resumeTargetMs > 2000L && mediaPlayer.isSeekable) {
                            didRestoreInitialSeek = true
                            mediaPlayer.time = resumeTargetMs
                        }
                        val current = mediaPlayer.time.coerceAtLeast(0L)
                        val total = mediaPlayer.length.coerceAtLeast(0L)
                        if (current > 0L) {
                            lastKnownTimeMs = current
                            VlcPositionBridge.update(streamUrl, current, total)
                        }
                        onProgressChanged(current, total)
                    }
                    MediaPlayer.Event.EncounteredError -> {
                        onBufferingChanged(false)
                        onError()
                    }
                }
            } catch (_: Exception) {}
        }

        try {
            val media = Media(libVlc, Uri.parse(streamUrl)).apply {
                setHWDecoderEnabled(true, true)
                addOption(":network-caching=1500")
                addOption(":http-reconnect")
                addOption(":http-user-agent=ExoPlayerLib/2.19.1 (Linux; Android 14) HypnoStream")
                addOption(":freetype-color=$textColorDec")
                addOption(":freetype-background-color=$bgColorDec")
                addOption(":freetype-background-opacity=$bgOpacity")
                addOption(":sub-text-scale=$subScalePercent")
                addOption(":sub-margin=$subMarginPx")
            }
            mediaPlayer.media = media
            media.release()
            if (isPlaying) {
                mediaPlayer.play()
            }
        } catch (_: Exception) {
            onBufferingChanged(false)
            onError()
        }

        onDispose {
            isDisposed = true
            try {
                val current = mediaPlayer.time.coerceAtLeast(0L)
                val total = mediaPlayer.length.coerceAtLeast(0L)
                if (current > 0L) {
                    lastKnownTimeMs = current
                    VlcPositionBridge.update(streamUrl, current, total)
                }
                mediaPlayer.setEventListener(null)
                if (mediaPlayer.isPlaying) {
                    mediaPlayer.stop()
                }
            } catch (_: Exception) {}
        }
    }

    DisposableEffect(mediaPlayer) {
        onDispose {
            try {
                controller.mediaPlayer = null
                mediaPlayer.detachViews()
                mediaPlayer.release()
                libVlc.release()
            } catch (_: Exception) {}
        }
    }

    AndroidView(
        factory = { ctx ->
            VLCVideoLayout(ctx).apply {
                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        try {
                            mediaPlayer.detachViews()
                            mediaPlayer.attachViews(this@apply, null, false, false)
                            isViewAttached = true
                        } catch (_: Exception) {}
                    }

                    override fun onViewDetachedFromWindow(v: View) {
                        isViewAttached = false
                        try {
                            mediaPlayer.detachViews()
                        } catch (_: Exception) {}
                    }
                })
            }
        },
        modifier = modifier.fillMaxSize()
    )
}
