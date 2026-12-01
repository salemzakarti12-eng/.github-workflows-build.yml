package com.example.ui

import android.content.Context
import android.net.Uri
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
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

// 1. خيارات محرك التشغيل
enum class PlayerEngine(val title: String, val description: String) {
    AUTO("Auto (Smart Fallback)", "Starts with ExoPlayer, switches to VLC automatically on error"),
    EXO("ExoPlayer (Default)", "Fastest channel zapping, best for Multi-View & PiP"),
    VLC("LibVLC Engine", "Maximum codec support (AC3, DTS, MKV, older streams)")
}

// 2. دوال حفظ وقراءة المشغّل الافتراضي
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

// 3. بطاقة الإعدادات الجاهزة للإضافة في SettingsScreen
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
                    onClick = null, // النقر على الصف بالكامل لدعم الريموت واللمس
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

// 4. مشغّل LibVLC الجاهز
@Composable
fun VlcVideoPlayer(
    streamUrl: String,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier,
    onError: () -> Unit = {}
) {
    val context = LocalContext.current
    val libVlc = remember {
        LibVLC(
            context,
            arrayListOf(
                "--no-drop-late-frames",
                "--no-skip-frames",
                "--rtsp-tcp",
                "--network-caching=1500"
            )
        )
    }
    val mediaPlayer = remember { MediaPlayer(libVlc) }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            if (!mediaPlayer.isPlaying) mediaPlayer.play()
        } else {
            if (mediaPlayer.isPlaying) mediaPlayer.pause()
        }
    }

    DisposableEffect(streamUrl) {
        val media = Media(libVlc, Uri.parse(streamUrl)).apply {
            setHWDecoderEnabled(true, false)
            addOption(":network-caching=1500")
        }
        mediaPlayer.media = media
        media.release()
        if (isPlaying) {
            mediaPlayer.play()
        }

        mediaPlayer.setEventListener { event ->
            if (event.type == MediaPlayer.Event.EncounteredError) {
                onError()
            }
        }

        onDispose {
            mediaPlayer.stop()
            mediaPlayer.detachViews()
            mediaPlayer.release()
            libVlc.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            VLCVideoLayout(ctx).apply {
                mediaPlayer.attachViews(this, null, false, false)
            }
        },
        modifier = modifier.fillMaxSize()
    )
}
