package com.dezzy.music.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import androidx.palette.graphics.Palette
import com.dezzy.music.playback.PlayerConnection
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.ui.player.EsferaScene
import com.dezzy.music.ui.player.drawEsfera
import com.dezzy.music.utils.AudioSpectrumEngine
import com.dezzy.music.utils.AudioSpectrumSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun DJVisualizerBox(
    onRequestSong: (String) -> Unit = {},
    onUserTypingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    playerConnection: PlayerConnection?,
    mediaMetadata: MediaMetadata?,
    isDjTalking: Boolean,
    transparentBackground: Boolean = false,
    alwaysShowOrb: Boolean = false
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    var sphereColor by remember { mutableStateOf(Color(0xFFA855F7)) }
    LaunchedEffect(mediaMetadata?.thumbnailUrl) {
        val url = mediaMetadata?.thumbnailUrl ?: return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(120, 120)
                        .allowHardware(false)
                        .build()
                ).image?.toBitmap()
            }.getOrNull()
        } ?: return@LaunchedEffect
        val palette = withContext(Dispatchers.Default) {
            Palette.from(bitmap).maximumColorCount(12).generate()
        }
        val swatchColors = listOfNotNull(
            palette.vibrantSwatch?.rgb,
            palette.lightVibrantSwatch?.rgb,
            palette.darkVibrantSwatch?.rgb,
            palette.dominantSwatch?.rgb,
            palette.mutedSwatch?.rgb,
        )
        val best = swatchColors.maxByOrNull { rgb ->
            val h = FloatArray(3); ColorUtils.colorToHSL(rgb, h); h[1]
        }
        if (best != null) {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(best, hsl)
            sphereColor = if (hsl[1] < 0.12f) {
                Color(0xFF1BA9C9)
            } else {
                val sat = (hsl[1] * 1.15f).coerceIn(0.45f, 0.85f)
                Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], sat, 0.52f)))
            }
        }
    }

    val djViewModel = com.dezzy.music.LocalDjViewModel.current
    val djAudioSessionId by (djViewModel?.djAudioSessionId ?: kotlinx.coroutines.flow.MutableStateFlow(0)).collectAsState()

    val engine = remember { AudioSpectrumEngine() }
    val scene = remember { EsferaScene() }
    DisposableEffect(hasPermission, djAudioSessionId, isDjTalking, playerConnection) {
        var sessionId = runCatching { playerConnection?.player?.audioSessionId ?: 0 }.getOrDefault(0)
        if (isDjTalking && djAudioSessionId > 0) {
            sessionId = djAudioSessionId
        }
        engine.start(audioSessionId = sessionId, hasRecordPermission = hasPermission)
        onDispose {
            engine.release()
        }
    }

    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    engine.stepFrame(dtSec = dt, sensitivity = 1.05f, smoothing = 0.42f)
                    timeSec += dt
                }
                last = now
            }
        }
    }

    val orbAlpha by animateFloatAsState(targetValue = if (isDjTalking || alwaysShowOrb) 1f else 0f, animationSpec = tween(1500))

    Box(
        modifier = modifier.then(
            if (transparentBackground) {
                Modifier.background(Color.Transparent)
            } else {
                Modifier.background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF090412), Color(0xFF140728), Color(0xFF0C041A))
                    )
                )
            }
        )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val t = timeSec
            val isPlaying = playerConnection?.player?.isPlaying == true
            val isRealAudio = engine.activeSource != AudioSpectrumSource.IDLE && engine.loudness > 0.001f
            val simLoudness = if (isPlaying || isDjTalking) {
                0.28f + 0.14f * sin(t * 3.2f) + 0.08f * cos(t * 5.4f)
            } else {
                0.12f + 0.04f * sin(t * 1.5f)
            }
            val loud = if (isRealAudio) engine.loudness else simLoudness.coerceIn(0.05f, 0.95f)

            if (!isRealAudio) {
                for (i in 0 until AudioSpectrumEngine.BANDS) {
                    val freq = (i + 1).toFloat() / AudioSpectrumEngine.BANDS
                    val wave = (0.22f + 0.38f * sin(t * 3.8f + freq * 7.5f) * cos(t * 2.2f - freq * 3.8f)).coerceIn(0.05f, 0.95f)
                    engine.bands[i] = if (isPlaying || isDjTalking) wave * (0.4f + loud * 0.6f) else 0.08f
                }
            }

            drawEsfera(
                t = t,
                bands = engine.bands,
                loud = loud,
                sphereColor = sphereColor,
                scene = scene,
                beatPulse = if (isRealAudio) engine.beatPulse else 0f,
                orbAlpha = orbAlpha,
            )
        }
    }
}
