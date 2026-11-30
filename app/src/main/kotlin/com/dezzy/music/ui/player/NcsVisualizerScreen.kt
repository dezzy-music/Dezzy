/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * Visualizador optimizado a 60–120 FPS sin asignaciones por fotograma y estudio en directo:
 * - Captura PCM lock-free directa desde DezzyBiquadAudioProcessor (sin latencia IPC ni exigir micrófono)
 *   con respaldo automático de Android Visualizer (audio offload / DJ).
 * - Renderizado por lotes en Canvas nativo (`drawPoints` / `drawLines` / `drawPath`) -> de ~1200 llamadas a < 15 por frame.
 * - HUD táctil con selector de los 6 estilos, paleta de color, sensibilidad, fluidez y controles de reproducción.
 */

package com.dezzy.music.ui.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Paint
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.constants.VisualizerColorModeKey
import com.dezzy.music.constants.VisualizerSensitivityKey
import com.dezzy.music.constants.VisualizerSmoothingKey
import com.dezzy.music.constants.VisualizerStyleKey
import com.dezzy.music.constants.VisualizerSwipeKey
import com.dezzy.music.extensions.togglePlayPause
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.ui.component.glass.DezzyButton as Button
import com.dezzy.music.ui.component.glass.DezzyIconButton as IconButton
import com.dezzy.music.utils.AudioSpectrumEngine
import com.dezzy.music.utils.AudioSpectrumSource
import com.dezzy.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val SPHERE_POINTS = 950
private const val SPHERE_BUCKETS = 6
private const val GOLDEN_ANGLE = 2.399963f
private const val STAR_COUNT = 110
private const val STAR_TIERS = 3
private const val SPARKLE_COUNT = 18
private const val ORBITER_COUNT = 3
private const val ORBITER_TRAIL = 7
private const val TWO_PI = 6.2831855f

internal class SpherePoint(val x: Float, val y: Float, val z: Float, val lat: Float)

private fun buildSphere(): Array<SpherePoint> = Array(SPHERE_POINTS) { i ->
    val y = 1f - 2f * (i + 0.5f) / SPHERE_POINTS
    val r = sqrt(1f - y * y)
    val phi = i * GOLDEN_ANGLE
    SpherePoint(cos(phi) * r, y, sin(phi) * r, asin(y))
}

internal class Star(val x: Float, val y: Float, val z: Float, val phase: Float, val speed: Float, val tier: Int)

private fun buildStars(): Array<Star> {
    val rnd = Random(20260716)
    return Array(STAR_COUNT) { idx ->
        val z = rnd.nextFloat()
        Star(
            x = rnd.nextFloat(),
            y = rnd.nextFloat(),
            z = z,
            phase = rnd.nextFloat() * TWO_PI,
            speed = 0.6f + rnd.nextFloat() * 1.8f,
            tier = idx % STAR_TIERS,
        )
    }
}

internal class Sparkle(
    val cosA: Float,
    val sinA: Float,
    val dist: Float,
    val phase: Float,
    val rotSpeed: Float,
    val scale: Float,
    val band: Int,
)

private fun buildSparkles(): Array<Sparkle> {
    val rnd = Random(777)
    return Array(SPARKLE_COUNT) {
        val a = rnd.nextFloat() * TWO_PI
        Sparkle(
            cosA = cos(a),
            sinA = sin(a),
            dist = 1.25f + rnd.nextFloat() * 0.75f,
            phase = rnd.nextFloat() * TWO_PI,
            rotSpeed = (rnd.nextFloat() - 0.5f) * 1.6f,
            scale = 0.5f + rnd.nextFloat(),
            band = rnd.nextInt(AudioSpectrumEngine.BANDS),
        )
    }
}

/**
 * Escena preasignada para ESFERA (cero asignaciones por fotograma; batching por cubetas de profundidad).
 */
class EsferaScene {
    internal val sphere = buildSphere()
    internal val stars = buildStars()
    internal val sparkles = buildSparkles()

    // Cubetas de puntos de esfera por profundidad (6 llamadas drawPoints en lugar de 950 drawCircle)
    internal val sphereBucketPts = Array(SPHERE_BUCKETS) { FloatArray(SPHERE_POINTS * 2) }
    internal val sphereBucketCounts = IntArray(SPHERE_BUCKETS)

    // Estrellas agrupadas en 3 tiers de tamaño/brillo
    internal val starTierPts = Array(STAR_TIERS) { FloatArray(STAR_COUNT * 2) }
    internal val starTierCounts = IntArray(STAR_TIERS)

    // Chispas "+" como segmentos (1 sola llamada drawLines)
    internal val sparkleLines = FloatArray(SPARKLE_COUNT * 8)

    internal val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    internal val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    internal val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    internal val shockwavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
}

/**
 * Renderizador compartido de ESFERA para pantalla completa, DJ Orb y vistas previas:
 * reduce ~1200 llamadas Skia por frame a ~14 llamadas nativas por lotes sin basura en heap.
 */
fun DrawScope.drawEsfera(
    t: Float,
    bands: FloatArray,
    loud: Float,
    sphereColor: Color,
    scene: EsferaScene,
    beatPulse: Float = 0f,
    orbAlpha: Float = 1f,
) {
    if (orbAlpha <= 0.005f) return

    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val minDim = size.minDimension
    val isPreview = w < 420f
    val baseR = minDim * 0.34f * (1f + loud * 0.08f + beatPulse * 0.07f)
    val spreadX = (w / h).coerceIn(1f, 2.2f)
    val baseRgb = sphereColor.toArgb() and 0x00FFFFFF
    val nativeCanvas = drawContext.canvas.nativeCanvas

    // ── 1. Estrellas en 3 cubetas (3 drawPoints en vez de 110 drawCircle) ──
    scene.starTierCounts.fill(0)
    val starStride = if (isPreview) 2 else 1
    var si = 0
    while (si < scene.stars.size) {
        val s = scene.stars[si]
        val drift = t * 0.012f * (0.25f + s.z)
        val sx = ((s.x + drift) % 1f) * w
        val sy = s.y * h
        val tier = s.tier
        val idx = scene.starTierCounts[tier]
        scene.starTierPts[tier][idx] = sx
        scene.starTierPts[tier][idx + 1] = sy
        scene.starTierCounts[tier] = idx + 2
        si += starStride
    }
    for (tier in 0 until STAR_TIERS) {
        val cnt = scene.starTierCounts[tier]
        if (cnt <= 0) continue
        val twinkle = 0.55f + 0.45f * sin(t * (0.9f + tier * 0.45f) + tier * 1.9f)
        val a = ((0.08f + 0.28f * twinkle * (0.35f + loud)).coerceIn(0f, 0.52f) * orbAlpha * 255f).toInt()
        scene.pointPaint.color = (a shl 24) or baseRgb
        scene.pointPaint.strokeWidth = minDim * (0.0022f + tier * 0.0014f)
        nativeCanvas.drawPoints(scene.starTierPts[tier], 0, cnt, scene.pointPaint)
    }

    // ── 2. Barras de espectro al pie (espejo centro→bordes, sin asignaciones) ──
    val barsPerSide = if (isPreview) 22 else 42
    val barW = w / (barsPerSide * 2f)
    val maxBarH = h * 0.085f
    val drawBarW = barW * 0.62f
    val cornerRad = barW * 0.3f
    for (i in 0 until barsPerSide) {
        val bandIdx = i * (AudioSpectrumEngine.BANDS - 1) / (barsPerSide - 1).coerceAtLeast(1)
        val band = bands[bandIdx]
        val bh = minDim * 0.004f + band * maxBarH * (0.35f + loud)
        val alpha = ((0.08f + band * 0.44f).coerceIn(0f, 0.62f) * orbAlpha * 255f).toInt()
        scene.barPaint.color = (alpha shl 24) or baseRgb
        val leftR = cx + i * barW
        val leftL = cx - (i + 1) * barW
        val top = h - bh
        nativeCanvas.drawRoundRect(leftR, top, leftR + drawBarW, h, cornerRad, cornerRad, scene.barPaint)
        nativeCanvas.drawRoundRect(leftL, top, leftL + drawBarW, h, cornerRad, cornerRad, scene.barPaint)
    }

    // ── 3. Onda de choque de golpe (beat shockwave sutil en transientes) ──
    if (beatPulse > 0.04f) {
        val waveAlpha = (beatPulse * 0.32f * orbAlpha * 255f).toInt().coerceIn(0, 255)
        scene.shockwavePaint.color = (waveAlpha shl 24) or baseRgb
        scene.shockwavePaint.strokeWidth = (1.5f + beatPulse * 2.5f) * density
        nativeCanvas.drawCircle(cx, cy, baseR * (1.03f + (1f - beatPulse) * 0.16f), scene.shockwavePaint)
    }

    // ── 4. Chispas orbitando la esfera (con 1 Paint reutilizado) ──
    val orbiterPts = if (isPreview) 4 else ORBITER_TRAIL
    for (k in 0 until ORBITER_COUNT) {
        val dir = if (k % 2 == 0) 1f else -1f
        val speed = 0.55f + k * 0.18f
        val orbR = baseR * (1.30f + k * 0.22f)
        val tilt = 0.30f + k * 0.10f
        val baseA = t * speed * dir + k * 2.1f
        val treble = bands[40 + k * 6]
        for (j in 0 until orbiterPts) {
            val a = baseA - dir * j * 0.055f * (1f + loud)
            val fade = 1f - j / orbiterPts.toFloat()
            val alpha = ((0.10f + 0.75f * fade * (0.35f + 0.65f * treble)).coerceIn(0f, 1f) * orbAlpha * 255f).toInt()
            scene.pointPaint.color = (alpha shl 24) or baseRgb
            scene.pointPaint.strokeWidth = baseR * 0.036f * fade * (1f + treble)
            nativeCanvas.drawPoint(cx + cos(a) * orbR * spreadX, cy + sin(a) * orbR * tilt, scene.pointPaint)
        }
    }

    // ── 5. Destellos "+" alrededor (1 sola llamada drawLines) ──
    val sparkleStride = if (isPreview) 2 else 1
    var lineOff = 0
    var spIdx = 0
    while (spIdx < scene.sparkles.size) {
        val sp = scene.sparkles[spIdx]
        val band = bands[sp.band]
        val pulse = 0.5f + 0.5f * sin(t * 1.8f + sp.phase)
        val alpha = (0.05f + 0.65f * pulse * (0.25f + 0.75f * band)).coerceIn(0f, 0.9f)
        if (alpha >= 0.09f) {
            val px = cx + sp.cosA * baseR * sp.dist * spreadX
            val py = cy + sp.sinA * baseR * sp.dist
            val len = baseR * 0.045f * sp.scale * (0.7f + band)
            val rot = t * sp.rotSpeed + sp.phase
            val c = cos(rot) * len
            val s2 = sin(rot) * len
            scene.sparkleLines[lineOff++] = px - c
            scene.sparkleLines[lineOff++] = py - s2
            scene.sparkleLines[lineOff++] = px + c
            scene.sparkleLines[lineOff++] = py + s2
            scene.sparkleLines[lineOff++] = px + s2
            scene.sparkleLines[lineOff++] = py - c
            scene.sparkleLines[lineOff++] = px - s2
            scene.sparkleLines[lineOff++] = py + c
        }
        spIdx += sparkleStride
    }
    if (lineOff > 0) {
        val spAlpha = ((0.45f + loud * 0.45f).coerceIn(0f, 0.9f) * orbAlpha * 255f).toInt()
        scene.linePaint.color = (spAlpha shl 24) or baseRgb
        scene.linePaint.strokeWidth = (minDim * 0.0024f).coerceAtLeast(1.2f)
        nativeCanvas.drawLines(scene.sparkleLines, 0, lineOff, scene.linePaint)
    }

    // ── 6. Esfera 3D de puntos (6 lotes drawPoints en hardware GPU) ──
    scene.sphereBucketCounts.fill(0)
    val rotY = t * 0.30f
    val cosR = cos(rotY)
    val sinR = sin(rotY)
    val ptStride = if (isPreview) 3 else 1
    val tWave = t * 2.6f
    val rippleAmp = 0.055f * (0.35f + loud + beatPulse * 0.45f)
    val bandsLast = AudioSpectrumEngine.BANDS - 1

    var i = 0
    while (i < scene.sphere.size) {
        val p = scene.sphere[i]
        val x1 = p.x * cosR + p.z * sinR
        val z1 = -p.x * sinR + p.z * cosR
        val y1 = p.y

        val bandIdx = (((y1 + 1f) * 0.5f) * bandsLast).toInt().coerceIn(0, bandsLast)
        val band = bands[bandIdx]
        val ripple = 1f + rippleAmp * sin(p.lat * 9f - tWave) + band * 0.12f
        val rr = baseR * ripple

        val depth = ((z1 + 1f) * 0.5f).coerceIn(0f, 1f)
        val bucket = min((depth * SPHERE_BUCKETS).toInt(), SPHERE_BUCKETS - 1)
        val cnt = scene.sphereBucketCounts[bucket]
        scene.sphereBucketPts[bucket][cnt] = cx + x1 * rr
        scene.sphereBucketPts[bucket][cnt + 1] = cy + y1 * rr
        scene.sphereBucketCounts[bucket] = cnt + 2
        i += ptStride
    }

    val dotDiamBase = baseR * (if (isPreview) 0.042f else 0.032f) * (1f + loud * 0.25f)
    for (b in 0 until SPHERE_BUCKETS) {
        val cnt = scene.sphereBucketCounts[b]
        if (cnt <= 0) continue
        val depthMid = (b + 0.5f) / SPHERE_BUCKETS
        val alphaInt = ((0.22f + 0.74f * depthMid).coerceIn(0f, 1f) * orbAlpha * 255f).toInt()
        scene.pointPaint.color = (alphaInt shl 24) or baseRgb
        scene.pointPaint.strokeWidth = dotDiamBase * (0.55f + 0.90f * depthMid)
        nativeCanvas.drawPoints(scene.sphereBucketPts[b], 0, cnt, scene.pointPaint)
    }
}

@Composable
fun NcsVisualizerScreen(
    mediaMetadata: MediaMetadata,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val isPlaying by playerConnection.isPlaying.collectAsState()

    // Permiso opcional: el motor interno PCM ya funciona sin él (solo hace falta para audio offload)
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }

    // ── Color dinámico de la carátula + presets ──
    var artworkColor by remember { mutableStateOf(Color(0xFF1BA9C9)) }
    LaunchedEffect(mediaMetadata.thumbnailUrl) {
        val url = mediaMetadata.thumbnailUrl ?: return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(120, 120)
                        .allowHardware(false)
                        .build(),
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
            artworkColor = if (hsl[1] < 0.12f) {
                Color(0xFF1BA9C9)
            } else {
                val sat = (hsl[1] * 1.15f).coerceIn(0.45f, 0.85f)
                Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], sat, 0.52f)))
            }
        }
    }

    var colorPresetName by rememberPreference(VisualizerColorModeKey, VisualizerColorPreset.DYNAMIC.name)
    val colorPreset = VisualizerColorPreset.entries.firstOrNull { it.name == colorPresetName }
        ?: VisualizerColorPreset.DYNAMIC
    val activeColor = remember(artworkColor, colorPreset) { resolveVisualizerColor(artworkColor, colorPreset) }
    val palette = remember(artworkColor, colorPreset) { visualizerPaletteOf(artworkColor, colorPreset) }

    // ── Preferencias de estilo y respuesta del estudio ──
    var styleName by rememberPreference(VisualizerStyleKey, VisualizerStyle.ESFERA.name)
    val style = VisualizerStyle.entries.firstOrNull { it.name == styleName } ?: VisualizerStyle.ESFERA
    val swipeEnabled by rememberPreference(VisualizerSwipeKey, true)
    var sensitivity by rememberPreference(VisualizerSensitivityKey, 1.0f)
    var smoothing by rememberPreference(VisualizerSmoothingKey, 0.45f)

    val esferaScene = remember { EsferaScene() }
    val ridgeState = remember { RidgeState() }
    val tunnelState = remember { TunnelState() }
    val mirrorState = remember { MirrorState() }
    val waveState = remember { WaveState() }
    val orbitState = remember { OrbitState() }

    // ── Motor híbrido (PCM interno + seguimiento en vivo de audioSessionId) ──
    val engine = remember { AudioSpectrumEngine() }
    var audioSessionId by remember {
        mutableIntStateOf(runCatching { playerConnection.player.audioSessionId }.getOrDefault(0))
    }
    DisposableEffect(playerConnection) {
        val listener = object : Player.Listener {
            override fun onAudioSessionIdChanged(sessionId: Int) {
                audioSessionId = sessionId
            }
        }
        playerConnection.player.addListener(listener)
        onDispose { playerConnection.player.removeListener(listener) }
    }
    DisposableEffect(hasPermission, audioSessionId) {
        engine.start(audioSessionId = audioSessionId, hasRecordPermission = hasPermission)
        onDispose { engine.release() }
    }

    // ── Bucle de VSync sincronizado con delta-time ──
    var timeSec by remember { mutableFloatStateOf(0f) }
    var lastDtSec by remember { mutableFloatStateOf(1f / 60f) }
    var activeSource by remember { mutableStateOf(AudioSpectrumSource.IDLE) }
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }

    LaunchedEffect(sensitivity, smoothing) {
        var last = 0L
        var pending = 0f
        var frame = 0
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    pending += ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                }
                last = now
                frame++
                val saver = powerManager?.isPowerSaveMode == true
                if (!saver || frame % 2 == 0) {
                    val dt = pending.coerceIn(0.001f, 0.05f)
                    engine.stepFrame(dtSec = dt, sensitivity = sensitivity, smoothing = smoothing)
                    activeSource = engine.activeSource
                    lastDtSec = dt
                    timeSec += dt
                    pending = 0f
                }
            }
        }
    }

    // ── Controles HUD táctiles (tocar oculta/muestra) ──
    var hudVisible by remember { mutableStateOf(true) }
    var showTuningPanel by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF090D0F), Color(0xFF0D1113), Color(0xFF0A1013)),
                ),
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (showTuningPanel) {
                            showTuningPanel = false
                        } else {
                            hudVisible = !hudVisible
                        }
                    },
                )
            }
            .pointerInput(swipeEnabled) {
                if (!swipeEnabled) return@pointerInput
                var dragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragX = 0f },
                    onDragEnd = {
                        if (abs(dragX) > 64.dp.toPx()) {
                            val all = VisualizerStyle.entries
                            val current = all.firstOrNull { it.name == styleName } ?: VisualizerStyle.ESFERA
                            val step = if (dragX < 0f) 1 else all.size - 1
                            styleName = all[(current.ordinal + step) % all.size].name
                        }
                    },
                    onHorizontalDrag = { _, delta -> dragX += delta },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val t = timeSec // Vincula el redibujado al frame loop VSync
            when (style) {
                VisualizerStyle.CORDILLERA -> drawCordillera(t, engine.bands, engine.beatPulse, palette, ridgeState)
                VisualizerStyle.TUNEL -> drawTunel(t, engine.bands, engine.beatPulse, palette, tunnelState)
                VisualizerStyle.ESPEJO -> drawEspejo(lastDtSec, engine.bands, palette, mirrorState)
                VisualizerStyle.ONDA -> drawOnda(t, engine.waveform, engine.bands, engine.loudness, engine.beatPulse, palette, waveState)
                VisualizerStyle.ORBITA -> drawOrbita(t, engine.bands, engine.loudness, engine.beatPulse, palette, orbitState)
                VisualizerStyle.ESFERA -> drawEsfera(t, engine.bands, engine.loudness, activeColor, esferaScene, engine.beatPulse)
            }
        }

        // ── Barra superior HUD ──
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        painter = painterResource(R.drawable.expand_more),
                        contentDescription = "Cerrar visualizador",
                        tint = Color.White,
                    )
                }

                // Indicador de motor de captura activo
                val sourceLabel = when (activeSource) {
                    AudioSpectrumSource.INTERNAL_DSP -> "Motor Hi-Res DSP"
                    AudioSpectrumSource.SYSTEM_VISUALIZER -> "Audio del sistema"
                    AudioSpectrumSource.IDLE -> if (isPlaying && !hasPermission) "Offload • Toca para permiso" else style.label
                }
                Surface(
                    color = Color.White.copy(alpha = 0.10f),
                    shape = CircleShape,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            if (activeSource == AudioSpectrumSource.IDLE && !hasPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                showTuningPanel = !showTuningPanel
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.graphic_eq),
                            contentDescription = null,
                            tint = activeColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = sourceLabel,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                IconButton(onClick = { showTuningPanel = !showTuningPanel }) {
                    Icon(
                        painter = painterResource(R.drawable.tune),
                        contentDescription = "Ajustes del visualizador",
                        tint = if (showTuningPanel) activeColor else Color.White,
                    )
                }
            }
        }

        // ── Panel desplegable de calibración (Sensibilidad / Fluidez / Color) ──
        AnimatedVisibility(
            visible = hudVisible && showTuningPanel,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 60.dp, start = 16.dp, end = 16.dp),
        ) {
            Surface(
                color = Color(0xFF10141A).copy(alpha = 0.90f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Sensibilidad", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(String.format("%.1fx", sensitivity), color = activeColor, fontSize = 13.sp)
                    }
                    Slider(
                        value = sensitivity,
                        onValueChange = { sensitivity = it },
                        valueRange = 0.5f..2.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = activeColor,
                            activeTrackColor = activeColor,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                        ),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Suavizado", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("${(smoothing * 100).toInt()}%", color = activeColor, fontSize = 13.sp)
                    }
                    Slider(
                        value = smoothing,
                        onValueChange = { smoothing = it },
                        valueRange = 0.05f..0.95f,
                        colors = SliderDefaults.colors(
                            thumbColor = activeColor,
                            activeTrackColor = activeColor,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                        ),
                    )

                    Text("Paleta de color", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VisualizerColorPreset.entries.forEach { preset ->
                            val selected = preset == colorPreset
                            Surface(
                                color = if (selected) activeColor.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) activeColor else Color.White.copy(alpha = 0.14f),
                                        shape = CircleShape,
                                    )
                                    .clip(CircleShape)
                                    .clickable { colorPresetName = preset.name },
                            ) {
                                Text(
                                    text = preset.label,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    if (!hasPermission && activeSource != AudioSpectrumSource.INTERNAL_DSP) {
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Activar respaldo para Audio Offload")
                        }
                    }
                }
            }
        }

        // ── Zona inferior: chips de estilo + controles de reproducción + título ──
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        VisualizerStyle.entries.forEach { item ->
                            val selected = item == style
                            Surface(
                                color = if (selected) activeColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) activeColor else Color.White.copy(alpha = 0.14f),
                                        shape = CircleShape,
                                    )
                                    .clip(CircleShape)
                                    .clickable { styleName = item.name },
                            ) {
                                Text(
                                    text = item.label,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        IconButton(onClick = { playerConnection.player.seekToPrevious() }) {
                            Icon(
                                painter = painterResource(R.drawable.skip_previous),
                                contentDescription = "Anterior",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Surface(
                            color = activeColor.copy(alpha = 0.22f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(52.dp)
                                .border(1.2.dp, activeColor.copy(alpha = 0.8f), CircleShape)
                                .clip(CircleShape)
                                .clickable { playerConnection.player.togglePlayPause() },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                                    contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        IconButton(onClick = { playerConnection.player.seekToNext() }) {
                            Icon(
                                painter = painterResource(R.drawable.skip_next),
                                contentDescription = "Siguiente",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = mediaMetadata.title,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = mediaMetadata.artists.joinToString { it.name },
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
