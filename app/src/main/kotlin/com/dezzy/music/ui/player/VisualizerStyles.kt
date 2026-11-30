/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * Estilos del visualizador optimizados sin asignaciones por fotograma (LUTs + Paint/Path
 * cacheados + renderizado directo en Canvas nativo):
 * ESFERA, CORDILLERA, TÚNEL, ESPEJO, ONDA (osciloscopio dual) y ÓRBITA (espectro radial 360°).
 */

package com.dezzy.music.ui.player

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as NativePath
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.dezzy.music.utils.AudioSpectrumEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Estilos disponibles, en el orden de los chips (y del deslizamiento). */
enum class VisualizerStyle(val label: String) {
    ESFERA("Esfera"),
    CORDILLERA("Cordillera"),
    TUNEL("Túnel"),
    ESPEJO("Espejo"),
    ONDA("Onda"),
    ORBITA("Órbita"),
}

/** Paletas rápidas seleccionables desde el estudio del visualizador. */
enum class VisualizerColorPreset(val label: String) {
    DYNAMIC("Carátula"),
    CYBERPUNK("Neón"),
    AURORA("Aurora"),
    SOLAR("Fuego"),
    PURE("Puro"),
}

/** Tres tonos derivados para fondo/halo ([light], [accent], [deep]). */
data class VisualizerPalette(val light: Color, val accent: Color, val deep: Color)

fun resolveVisualizerColor(base: Color, preset: VisualizerColorPreset): Color = when (preset) {
    VisualizerColorPreset.DYNAMIC -> base
    VisualizerColorPreset.CYBERPUNK -> Color(0xFF00E5FF)
    VisualizerColorPreset.AURORA -> Color(0xFF34D399)
    VisualizerColorPreset.SOLAR -> Color(0xFFFF7849)
    VisualizerColorPreset.PURE -> Color(0xFFF3F6FA)
}

fun visualizerPaletteOf(base: Color, preset: VisualizerColorPreset = VisualizerColorPreset.DYNAMIC): VisualizerPalette {
    return when (preset) {
        VisualizerColorPreset.CYBERPUNK -> VisualizerPalette(
            light = Color(0xFF7DF9FF),
            accent = Color(0xFF00E5FF),
            deep = Color(0xFFB5179E),
        )
        VisualizerColorPreset.AURORA -> VisualizerPalette(
            light = Color(0xFFA7F3D0),
            accent = Color(0xFF34D399),
            deep = Color(0xFF3B82F6),
        )
        VisualizerColorPreset.SOLAR -> VisualizerPalette(
            light = Color(0xFFFDE047),
            accent = Color(0xFFFF7849),
            deep = Color(0xFFDC2626),
        )
        VisualizerColorPreset.PURE -> VisualizerPalette(
            light = Color(0xFFFFFFFF),
            accent = Color(0xFFE2E8F0),
            deep = Color(0xFF64748B),
        )
        VisualizerColorPreset.DYNAMIC -> {
            val hsl = FloatArray(3)
            androidx.core.graphics.ColorUtils.colorToHSL(base.toArgb(), hsl)
            fun tone(sat: Float, light: Float) =
                Color(androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(hsl[0], sat, light)))
            VisualizerPalette(
                light = tone(hsl[1] * 0.72f, 0.84f),
                accent = tone(hsl[1], 0.66f),
                deep = tone(hsl[1], 0.36f),
            )
        }
    }
}

private const val BANDS = AudioSpectrumEngine.BANDS
private const val TWO_PI_F = 6.2831855f

// ─────────────────────────── CORDILLERA ───────────────────────────

private const val RIDGE_ROWS = 32
private const val RIDGE_POINTS = 56
private const val RIDGE_STEP_SEC = 0.065f

/** Buffer circular sin asignaciones + LUT gaussiana precalculada para Cordillera. */
class RidgeState {
    private val ring = Array(RIDGE_ROWS) { FloatArray(BANDS) }
    private var head = 0
    var rowCount = 0
        private set
    var lastPush = -1f

    val path = NativePath()
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.BLACK
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    val gaussWeights = FloatArray(RIDGE_POINTS + 1) { i ->
        val f = i / RIDGE_POINTS.toFloat()
        exp(-((f - 0.5f) * 2.6f).pow(2))
    }
    val bandMap = IntArray(RIDGE_POINTS + 1) { i ->
        val f = i / RIDGE_POINTS.toFloat()
        (abs(f - 0.5f) * 2f * (BANDS - 1)).toInt().coerceIn(0, BANDS - 1)
    }
    val noiseTable = FloatArray(RIDGE_ROWS * (RIDGE_POINTS + 1)) { idx ->
        val r = idx / (RIDGE_POINTS + 1)
        val i = idx % (RIDGE_POINTS + 1)
        val f = i / RIDGE_POINTS.toFloat()
        0.10f * abs(sin(f * 38f + r * 1.15f))
    }

    fun pushRow(bands: FloatArray) {
        head = (head - 1 + RIDGE_ROWS) % RIDGE_ROWS
        bands.copyInto(ring[head], 0, 0, min(bands.size, BANDS))
        if (rowCount < RIDGE_ROWS) rowCount++
    }

    fun rowAt(logicalIdx: Int): FloatArray = ring[(head + logicalIdx) % RIDGE_ROWS]
}

fun DrawScope.drawCordillera(
    t: Float,
    bands: FloatArray,
    beatPulse: Float,
    pal: VisualizerPalette,
    st: RidgeState,
) {
    if (st.lastPush < 0f || t - st.lastPush >= RIDGE_STEP_SEC || t < st.lastPush) {
        st.lastPush = t
        st.pushRow(bands)
    }

    val w = size.width
    val h = size.height
    drawRect(Color.Black)

    val isPreview = w < 420f
    val maxRows = if (isPreview) min(st.rowCount, 16) else st.rowCount
    if (maxRows <= 0) return

    val pad = w * 0.10f
    val base = h * 0.67f
    val gap = h * (if (isPreview) 0.022f else 0.0138f)
    val amp = h * (0.19f + beatPulse * 0.03f)
    val usable = w - pad * 2f
    val stepX = usable / RIDGE_POINTS
    val ptStride = if (isPreview) 2 else 1

    val nativeCanvas = drawContext.canvas.nativeCanvas
    val path = st.path
    val accentArgb = pal.accent.toArgb()
    val lightRgb = pal.light.toArgb() and 0x00FFFFFF

    for (r in (maxRows - 1) downTo 0) {
        val row = st.rowAt(r)
        val y0 = base - r * gap
        path.rewind()
        path.moveTo(pad, y0)
        val noiseBase = r * (RIDGE_POINTS + 1)
        var i = 0
        while (i <= RIDGE_POINTS) {
            val v = row[st.bandMap[i]] + st.noiseTable[noiseBase + i]
            path.lineTo(pad + i * stepX, y0 - v * st.gaussWeights[i] * amp)
            i += ptStride
        }
        if (i - ptStride != RIDGE_POINTS) {
            val v = row[st.bandMap[RIDGE_POINTS]] + st.noiseTable[noiseBase + RIDGE_POINTS]
            path.lineTo(w - pad, y0 - v * st.gaussWeights[RIDGE_POINTS] * amp)
        }
        path.lineTo(w - pad, y0)
        path.close()

        nativeCanvas.drawPath(path, st.fillPaint)
        val front = r == 0
        st.strokePaint.strokeWidth = (if (front) 2.2f else 1.25f) * density
        if (front) {
            st.strokePaint.color = accentArgb
        } else {
            val a = ((1f - r / 38f).coerceIn(0.06f, 0.92f) * 255f).toInt()
            st.strokePaint.color = (a shl 24) or lightRgb
        }
        nativeCanvas.drawPath(path, st.strokePaint)
    }
}

// ───────────────────────────── TÚNEL ─────────────────────────────

private const val TUNNEL_RINGS = 22
private const val TUNNEL_SEGMENTS = 48

class TunnelState {
    var z = 0f
    var lastT = -1f
    val path = NativePath()
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    val cosLut = FloatArray(TUNNEL_SEGMENTS + 1) { j ->
        cos(j / TUNNEL_SEGMENTS.toFloat() * TWO_PI_F)
    }
    val sinLut = FloatArray(TUNNEL_SEGMENTS + 1) { j ->
        sin(j / TUNNEL_SEGMENTS.toFloat() * TWO_PI_F)
    }
    val waveLut = FloatArray(TUNNEL_SEGMENTS + 1) { j ->
        j / TUNNEL_SEGMENTS.toFloat() * TWO_PI_F * 6f
    }
    val bandMap = IntArray(TUNNEL_SEGMENTS + 1) { j ->
        (j / TUNNEL_SEGMENTS.toFloat() * (BANDS / 2)).toInt().coerceIn(0, BANDS - 1)
    }
}

fun DrawScope.drawTunel(
    t: Float,
    bands: FloatArray,
    beatPulse: Float,
    pal: VisualizerPalette,
    st: TunnelState,
) {
    val dt = if (st.lastT < 0f || t < st.lastT) (1f / 60f) else (t - st.lastT).coerceIn(0.001f, 0.05f)
    st.lastT = t
    val bass = (bands[0] + bands[1] + bands[2] + bands[3]) * 0.25f
    st.z = (st.z + (0.72f + bass * 0.65f + beatPulse * 0.45f) * dt) % 1f

    val w = size.width
    val h = size.height
    drawRect(Color(0xFF0A0410))

    val isPreview = w < 420f
    val rings = if (isPreview) 13 else TUNNEL_RINGS
    val segStep = if (isPreview) 2 else 1

    val unit = size.minDimension / 360f
    val cx = w * 0.5f + sin(t * 0.7f) * 20f * unit
    val cy = h * 0.42f + cos(t * 0.5f) * 16f * unit
    val maxR = 420f * unit * (1f + beatPulse * 0.08f)

    val rgb0 = pal.light.toArgb() and 0x00FFFFFF
    val rgb1 = pal.accent.toArgb() and 0x00FFFFFF
    val rgb2 = pal.deep.toArgb() and 0x00FFFFFF
    val nativeCanvas = drawContext.canvas.nativeCanvas
    val path = st.path
    val t2 = t * 2f

    for (k in 0 until rings) {
        val z = ((k / rings.toFloat()) + st.z) % 1f
        val s = z * z * kotlin.math.sqrt(z)
        val r = 10f * unit + s * maxR
        path.rewind()
        var j = 0
        while (j <= TUNNEL_SEGMENTS) {
            val v = bands[st.bandMap[j]] * s * (30f + beatPulse * 14f) * unit
            val rr = r + v * sin(st.waveLut[j] + t2)
            val x = cx + st.cosLut[j] * rr
            val y = cy + st.sinLut[j] * rr
            if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
            j += segStep
        }
        val rgb = when (k % 3) {
            0 -> rgb0
            1 -> rgb1
            else -> rgb2
        }
        val alphaInt = ((s * 1.6f).coerceIn(0f, 1f) * 255f).toInt()
        st.strokePaint.color = (alphaInt shl 24) or rgb
        st.strokePaint.strokeWidth = (1f + s * 3f) * density
        nativeCanvas.drawPath(path, st.strokePaint)
    }
}

// ───────────────────────────── ESPEJO ─────────────────────────────

private const val MIRROR_BARS = 40

class MirrorState {
    val peaks = FloatArray(MIRROR_BARS)
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val reflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    }
    val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cachedW = -1f
    private var cachedH = -1f
    private var cachedAccent = 0
    private var cachedDeep = 0

    fun ensureShaders(w: Float, h: Float, cy: Float, maxH: Float, fadeH: Float, accentArgb: Int, deepArgb: Int, bgArgb: Int) {
        if (cachedW == w && cachedH == h && cachedAccent == accentArgb && cachedDeep == deepArgb) return
        cachedW = w
        cachedH = h
        cachedAccent = accentArgb
        cachedDeep = deepArgb
        barPaint.shader = LinearGradient(0f, cy - maxH, 0f, cy, accentArgb, deepArgb, Shader.TileMode.CLAMP)
        reflectionPaint.color = (0x40 shl 24) or (deepArgb and 0x00FFFFFF)
        val transparentBg = bgArgb and 0x00FFFFFF
        fadePaint.shader = LinearGradient(0f, cy + 2f, 0f, cy + 2f + fadeH, transparentBg, bgArgb, Shader.TileMode.CLAMP)
    }
}

fun DrawScope.drawEspejo(
    dtSec: Float,
    bands: FloatArray,
    pal: VisualizerPalette,
    st: MirrorState,
) {
    val w = size.width
    val h = size.height
    val bgColor = Color(0xFF07070B)
    drawRect(bgColor)

    val cy = h * 0.44f
    val maxH = h * 0.25f
    val fadeH = h * 0.16f
    st.ensureShaders(w, h, cy, maxH, fadeH, pal.accent.toArgb(), pal.deep.toArgb(), bgColor.toArgb())

    val bars = if (w < 420f) 24 else MIRROR_BARS
    val side = w * 0.04f
    val bw = (w - side * 2f) / bars
    val gapPx = 3f * density
    val barW = (bw - gapPx).coerceAtLeast(1f)
    val capH = 2f * density
    val refOffset = 4f * density
    val peakDrop = dtSec.coerceIn(0.001f, 0.05f) * 0.34f
    val nativeCanvas = drawContext.canvas.nativeCanvas

    for (i in 0 until bars) {
        val idx = (i / bars.toFloat() * BANDS * 0.8f).toInt().coerceIn(0, BANDS - 1)
        val v = bands[idx].coerceIn(0f, 1f)
        st.peaks[i] = if (v > st.peaks[i]) v else (st.peaks[i] - peakDrop).coerceAtLeast(v)
        val bh = v * maxH
        val px = side + i * bw + gapPx * 0.5f
        if (bh > 0.5f) {
            nativeCanvas.drawRect(px, cy - bh, px + barW, cy, st.barPaint)
            nativeCanvas.drawRect(px, cy + refOffset, px + barW, cy + refOffset + bh * 0.55f, st.reflectionPaint)
        }
        val py = cy - st.peaks[i] * maxH - 5f * density
        nativeCanvas.drawRect(px, py, px + barW, py + capH, st.capPaint)
    }

    nativeCanvas.drawRect(0f, cy + 2f, w, cy + 2f + fadeH, st.fadePaint)
}

// ───────────────────────────── ONDA (Osciloscopio) ─────────────────────────────

class WaveState {
    val primaryPath = NativePath()
    val harmonicPath = NativePath()
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val harmonicPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
}

fun DrawScope.drawOnda(
    t: Float,
    waveform: FloatArray,
    bands: FloatArray,
    loud: Float,
    beatPulse: Float,
    pal: VisualizerPalette,
    st: WaveState,
) {
    val w = size.width
    val h = size.height
    drawRect(Color(0xFF06080E))

    val cy = h * 0.47f
    val amp = h * (0.19f + beatPulse * 0.05f)
    val n = waveform.size
    val padX = w * 0.04f
    val span = w - padX * 2f
    val stepX = span / (n - 1).coerceAtLeast(1)
    val nativeCanvas = drawContext.canvas.nativeCanvas

    // Línea base sutil
    st.baselinePaint.color = (0x24 shl 24) or (pal.light.toArgb() and 0x00FFFFFF)
    st.baselinePaint.strokeWidth = 1f * density
    nativeCanvas.drawLine(padX, cy, w - padX, cy, st.baselinePaint)

    // Capa trasera: cinta armónica espectral (baja densidad sin asignaciones)
    val harmPath = st.harmonicPath
    harmPath.rewind()
    val stepHarm = if (w < 420f) 4 else 2
    for (i in 0 until n step stepHarm) {
        val frac = i.toFloat() / (n - 1)
        val env = sin(frac * PI.toFloat())
        val bIdx = (frac * (BANDS - 1)).toInt().coerceIn(0, BANDS - 1)
        val sway = sin(frac * 12f - t * 3.4f) * bands[bIdx] * amp * 0.85f * env
        val x = padX + i * stepX
        val y = cy + sway
        if (i == 0) harmPath.moveTo(x, y) else harmPath.lineTo(x, y)
    }
    st.harmonicPaint.color = (0x5A shl 24) or (pal.deep.toArgb() and 0x00FFFFFF)
    st.harmonicPaint.strokeWidth = 4.2f * density
    nativeCanvas.drawPath(harmPath, st.harmonicPaint)

    // Capa principal: forma de onda viva suavizada con Catmull/quad Midpoints
    val pPath = st.primaryPath
    pPath.rewind()
    var prevX = padX
    var prevY = cy + waveform[0] * amp * 0.45f
    pPath.moveTo(prevX, prevY)
    val sampleStep = if (w < 420f) 2 else 1
    var idx = sampleStep
    while (idx < n) {
        val frac = idx.toFloat() / (n - 1)
        val env = 0.25f + 0.75f * sin(frac * PI.toFloat())
        val x = padX + idx * stepX
        val y = cy + waveform[idx] * amp * env
        val midX = (prevX + x) * 0.5f
        val midY = (prevY + y) * 0.5f
        pPath.quadTo(prevX, prevY, midX, midY)
        prevX = x
        prevY = y
        idx += sampleStep
    }
    pPath.lineTo(w - padX, cy + waveform[n - 1] * amp * 0.25f)

    st.glowPaint.color = (((0.26f + loud * 0.28f).coerceIn(0f, 0.55f) * 255f).toInt() shl 24) or
        (pal.accent.toArgb() and 0x00FFFFFF)
    st.glowPaint.strokeWidth = (8.5f + beatPulse * 4f) * density
    nativeCanvas.drawPath(pPath, st.glowPaint)

    st.corePaint.color = pal.light.toArgb()
    st.corePaint.strokeWidth = 2.4f * density
    nativeCanvas.drawPath(pPath, st.corePaint)
}

// ───────────────────────────── ÓRBITA (Radial 360°) ─────────────────────────────

private const val ORBIT_BARS = 72

class OrbitState {
    val linePts = FloatArray(ORBIT_BARS * 4)
    val tipPts = FloatArray(ORBIT_BARS * 2)
    val cosLut = FloatArray(ORBIT_BARS) { i -> cos(i / ORBIT_BARS.toFloat() * TWO_PI_F) }
    val sinLut = FloatArray(ORBIT_BARS) { i -> sin(i / ORBIT_BARS.toFloat() * TWO_PI_F) }
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
}

fun DrawScope.drawOrbita(
    t: Float,
    bands: FloatArray,
    loud: Float,
    beatPulse: Float,
    pal: VisualizerPalette,
    st: OrbitState,
) {
    val w = size.width
    val h = size.height
    drawRect(Color(0xFF07070D))

    val cx = w * 0.5f
    val cy = h * 0.47f
    val minDim = size.minDimension
    val innerR = minDim * 0.20f * (1f + beatPulse * 0.14f + loud * 0.05f)
    val maxBarLen = minDim * 0.21f
    val rot = t * 0.35f
    val cosR = cos(rot)
    val sinR = sin(rot)
    val bars = if (w < 420f) 48 else ORBIT_BARS
    val stride = ORBIT_BARS / bars

    val nativeCanvas = drawContext.canvas.nativeCanvas

    // Halo exterior reactivo al beat
    st.haloPaint.color = (((0.14f + beatPulse * 0.35f).coerceIn(0f, 0.55f) * 255f).toInt() shl 24) or
        (pal.deep.toArgb() and 0x00FFFFFF)
    st.haloPaint.strokeWidth = (6f + beatPulse * 8f) * density
    nativeCanvas.drawCircle(cx, cy, innerR * 0.96f, st.haloPaint)

    st.ringPaint.color = pal.accent.toArgb()
    st.ringPaint.strokeWidth = 2f * density
    nativeCanvas.drawCircle(cx, cy, innerR, st.ringPaint)

    var outIdx = 0
    var dotIdx = 0
    for (k in 0 until bars) {
        val lutI = k * stride
        val c0 = st.cosLut[lutI]
        val s0 = st.sinLut[lutI]
        val dx = c0 * cosR - s0 * sinR
        val dy = s0 * cosR + c0 * sinR

        // Simetría bilateral suave del espectro alrededor del círculo
        val halfRatio = if (k <= bars / 2) k / (bars / 2f) else (bars - k) / (bars / 2f)
        val bIdx = (halfRatio * (BANDS - 1)).toInt().coerceIn(0, BANDS - 1)
        val amp = bands[bIdx].coerceIn(0f, 1f)
        val len = (0.08f + amp) * maxBarLen
        val r0 = innerR + 4f * density
        val r1 = r0 + len

        st.linePts[outIdx++] = cx + dx * r0
        st.linePts[outIdx++] = cy + dy * r0
        st.linePts[outIdx++] = cx + dx * r1
        st.linePts[outIdx++] = cy + dy * r1

        val rTip = r1 + 5f * density
        st.tipPts[dotIdx++] = cx + dx * rTip
        st.tipPts[dotIdx++] = cy + dy * rTip
    }

    st.barPaint.color = pal.accent.toArgb()
    st.barPaint.strokeWidth = (if (w < 420f) 2.2f else 3.0f) * density
    nativeCanvas.drawLines(st.linePts, 0, outIdx, st.barPaint)

    st.tipPaint.color = pal.light.toArgb()
    st.tipPaint.strokeWidth = (if (w < 420f) 2.8f else 3.8f) * density
    nativeCanvas.drawPoints(st.tipPts, 0, dotIdx, st.tipPaint)
}
