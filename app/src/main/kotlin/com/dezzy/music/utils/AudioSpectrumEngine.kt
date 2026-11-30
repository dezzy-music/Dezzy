/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.utils

import android.media.audiofx.Visualizer
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Tap lock-free de PCM en tiempo real dentro de `DezzyBiquadAudioProcessor`.
 * Cuando no hay ningún visualizador activo (`observerCount == 0`), aborta tras
 * leer un entero atómico (cero copias y cero asignaciones en el hilo de audio).
 */
object LiveAudioSpectrumTap {
    private const val RING_SIZE = 2048
    private const val RING_MASK = RING_SIZE - 1

    private val observerCount = AtomicInteger(0)
    private val monoRing = FloatArray(RING_SIZE)

    @Volatile
    private var writePos = 0

    @Volatile
    private var lastPushNanos = 0L

    @Volatile
    var sampleRateHz = 48000
        private set

    fun registerObserver() {
        observerCount.incrementAndGet()
    }

    fun unregisterObserver() {
        while (true) {
            val cur = observerCount.get()
            if (cur <= 0) return
            if (observerCount.compareAndSet(cur, cur - 1)) {
                if (cur == 1) lastPushNanos = 0L
                return
            }
        }
    }

    fun isActive(nowNanos: Long = System.nanoTime()): Boolean {
        val last = lastPushNanos
        return last != 0L && (nowNanos - last) < 350_000_000L
    }

    fun pushPcmBuffer(
        buffer: ByteBuffer,
        byteLength: Int,
        channels: Int,
        isFloat: Boolean,
        sampleRate: Int,
        byteOrder: ByteOrder = ByteOrder.nativeOrder(),
    ) {
        if (observerCount.get() <= 0 || byteLength <= 0 || channels <= 0) return

        val sampleBytes = if (isFloat) 4 else 2
        val frameBytes = channels * sampleBytes
        val frames = byteLength / frameBytes
        if (frames <= 0) return

        val nativeMatch = byteOrder == ByteOrder.nativeOrder()
        val chCount = min(channels, 8)
        val invCh = 1f / chCount
        val startFrame = max(0, frames - 1024)
        var pos = writePos

        if (isFloat) {
            for (f in startFrame until frames) {
                val base = f * frameBytes
                var mono = 0f
                for (c in 0 until chCount) {
                    val off = base + c * 4
                    val s = if (nativeMatch) {
                        buffer.getFloat(off)
                    } else {
                        java.lang.Float.intBitsToFloat(Integer.reverseBytes(buffer.getInt(off)))
                    }
                    mono += if (s.isFinite()) s else 0f
                }
                monoRing[pos and RING_MASK] = mono * invCh
                pos++
            }
        } else {
            val inv32768 = 1f / 32768f
            for (f in startFrame until frames) {
                val base = f * frameBytes
                var mono = 0f
                for (c in 0 until chCount) {
                    val off = base + c * 2
                    val raw = if (nativeMatch) {
                        buffer.getShort(off)
                    } else {
                        java.lang.Short.reverseBytes(buffer.getShort(off))
                    }
                    mono += raw.toFloat() * inv32768
                }
                monoRing[pos and RING_MASK] = mono * invCh
                pos++
            }
        }

        writePos = pos
        if (sampleRate > 0) sampleRateHz = sampleRate
        lastPushNanos = System.nanoTime()
    }

    fun copyLatestWindow(dstPcm: FloatArray, dstWave: FloatArray) {
        val snapWrite = writePos
        val nPcm = dstPcm.size
        val startPcm = snapWrite - nPcm
        for (i in 0 until nPcm) {
            dstPcm[i] = monoRing[(startPcm + i) and RING_MASK]
        }
        val nWave = dstWave.size
        val startWave = snapWrite - nWave
        for (i in 0 until nWave) {
            dstWave[i] = monoRing[(startWave + i) and RING_MASK]
        }
    }

    internal fun resetForTesting() {
        monoRing.fill(0f)
        writePos = 0
        lastPushNanos = 0L
        observerCount.set(0)
    }
}

enum class AudioSpectrumSource {
    IDLE,
    INTERNAL_DSP,
    SYSTEM_VISUALIZER,
}

/**
 * Motor de espectro y onda de alta fluidez (60–120 FPS sin stuttering):
 * - Prioriza [LiveAudioSpectrumTap] (PCM interno en vivo, cero latencia IPC y sin requerir micrófono).
 * - Respaldo automático con Android [Visualizer] (audio offload o sesiones externas como DJ).
 * - Suavizado exponencial normalizado por delta-time (`dt`), detección de transientes/beat y LUT logarítmica sin asignaciones por fotograma.
 */
class AudioSpectrumEngine {

    companion object {
        const val BANDS = 64
        const val WAVEFORM_SIZE = 128
        private const val FFT_SIZE = 1024
        private const val FFT_BINS = FFT_SIZE / 2
    }

    /** Bandas suavizadas 0..1, de graves (0) a agudos (63). */
    val bands = FloatArray(BANDS)

    /** Picos con caída por gravedad suavizada 0..1 para barras/espejo/órbita. */
    val peaks = FloatArray(BANDS)

    /** Forma de onda normalizada -1..1 para modo osciloscopio. */
    val waveform = FloatArray(WAVEFORM_SIZE)

    @Volatile
    var loudness = 0f
        private set

    @Volatile
    var bassEnergy = 0f
        private set

    @Volatile
    var midEnergy = 0f
        private set

    @Volatile
    var trebleEnergy = 0f
        private set

    /** Impulso de golpe/bombo 0..1 que reacciona al instante y decae suavemente. */
    @Volatile
    var beatPulse = 0f
        private set

    @Volatile
    var activeSource: AudioSpectrumSource = AudioSpectrumSource.IDLE
        private set

    private val targetBands = FloatArray(BANDS)
    private val targetWaveform = FloatArray(WAVEFORM_SIZE)
    private val rawFftBands = FloatArray(BANDS)
    private var rawFftLoudness = 0f

    private val pcmScratch = FloatArray(FFT_SIZE)
    private val waveScratch = FloatArray(WAVEFORM_SIZE)
    private val fftRe = FloatArray(FFT_SIZE)
    private val fftIm = FloatArray(FFT_SIZE)
    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / (FFT_SIZE - 1))).toFloat()
    }
    private val fftCos = FloatArray(FFT_SIZE / 2) { i ->
        cos(-2.0 * PI * i / FFT_SIZE).toFloat()
    }
    private val fftSin = FloatArray(FFT_SIZE / 2) { i ->
        sin(-2.0 * PI * i / FFT_SIZE).toFloat()
    }
    private val fftBitRev = IntArray(FFT_SIZE) { i ->
        var rev = 0
        var x = i
        repeat(10) {
            rev = (rev shl 1) or (x and 1)
            x = x shr 1
        }
        rev
    }
    private val internalStartBins = IntArray(BANDS)
    private val internalEndBins = IntArray(BANDS)

    init {
        val binsMinusOne = (FFT_BINS - 1).toDouble()
        for (b in 0 until BANDS) {
            val s = binsMinusOne.pow(b.toDouble() / BANDS).toInt().coerceAtLeast(1)
            val e = binsMinusOne.pow((b + 1).toDouble() / BANDS).toInt().coerceIn(s + 1, FFT_BINS)
            internalStartBins[b] = s
            internalEndBins[b] = e
        }
    }

    private var visualizer: Visualizer? = null
    private var currentSessionId = 0
    private var observingTap = false
    private var hasVisualizerData = false
    private var lastVisualizerPacketNanos = 0L
    private var runningBassAvg = 0.05f

    /** Inicia la observación del tap interno y (si hay sesión y permiso) del Visualizer del sistema. */
    fun start(audioSessionId: Int, hasRecordPermission: Boolean = true): Boolean {
        if (!observingTap) {
            LiveAudioSpectrumTap.registerObserver()
            observingTap = true
        }
        if (audioSessionId > 0 && hasRecordPermission) {
            attachSystemVisualizer(audioSessionId)
        } else {
            detachSystemVisualizer()
        }
        return true
    }

    private fun attachSystemVisualizer(audioSessionId: Int) {
        if (visualizer != null && currentSessionId == audioSessionId) return
        detachSystemVisualizer()
        currentSessionId = audioSessionId
        runCatching {
            val captureMax = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            visualizer = Visualizer(audioSessionId).apply {
                captureSize = captureMax
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveformBytes: ByteArray?,
                            samplingRate: Int,
                        ) {
                            if (waveformBytes == null || LiveAudioSpectrumTap.isActive()) return
                            val step = max(1, waveformBytes.size / WAVEFORM_SIZE)
                            for (i in 0 until WAVEFORM_SIZE) {
                                val raw = (waveformBytes[min(i * step, waveformBytes.lastIndex)].toInt() and 0xFF) - 128
                                targetWaveform[i] = (raw / 128f).coerceIn(-1f, 1f)
                            }
                            hasVisualizerData = true
                            lastVisualizerPacketNanos = System.nanoTime()
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int,
                        ) {
                            if (fft == null || LiveAudioSpectrumTap.isActive()) return
                            processSystemFft(fft)
                            hasVisualizerData = true
                            lastVisualizerPacketNanos = System.nanoTime()
                        }
                    },
                    Visualizer.getMaxCaptureRate(),
                    true,
                    true,
                )
                enabled = true
            }
        }.onFailure {
            Timber.w(it, "Visualizer del sistema no disponible (usando tap DSP interno)")
            detachSystemVisualizer()
        }
    }

    private fun detachSystemVisualizer() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        currentSessionId = 0
        hasVisualizerData = false
    }

    private fun processSystemFft(fft: ByteArray) {
        if (NativeDspEngine.isNativeSupported()) {
            rawFftLoudness = NativeDspEngine.processFftNative(fft, rawFftBands, rawFftLoudness)
            rawFftBands.copyInto(targetBands)
            return
        }
        val bins = fft.size / 2
        if (bins < 2) return
        val binsMinusOne = (bins - 1).toDouble()
        for (b in 0 until BANDS) {
            val startBin = binsMinusOne.pow(b / BANDS.toDouble()).toInt().coerceAtLeast(1)
            val endBin = binsMinusOne.pow((b + 1) / BANDS.toDouble()).toInt()
                .coerceIn(startBin + 1, bins)
            var sum = 0f
            var count = 0
            for (i in startBin until endBin) {
                val re = fft[2 * i].toFloat()
                val im = fft[2 * i + 1].toFloat()
                sum += hypot(re, im)
                count++
            }
            val raw = if (count > 0) (sum / count) / 128f else 0f
            targetBands[b] = (raw * (1f + b * 0.025f)).coerceIn(0f, 1f)
        }
    }

    private fun computeInternalFft(sensitivity: Float) {
        LiveAudioSpectrumTap.copyLatestWindow(pcmScratch, waveScratch)

        // DC removal suave en la forma de onda y copia al target
        var mean = 0f
        for (i in 0 until WAVEFORM_SIZE) mean += waveScratch[i]
        mean /= WAVEFORM_SIZE
        val waveGain = (1.35f * sensitivity).coerceIn(0.5f, 3.0f)
        for (i in 0 until WAVEFORM_SIZE) {
            targetWaveform[i] = ((waveScratch[i] - mean) * waveGain).coerceIn(-1f, 1f)
        }

        // Ventana Hann + carga en arreglos FFT preasignados
        for (i in 0 until FFT_SIZE) {
            fftRe[i] = pcmScratch[i] * hannWindow[i]
            fftIm[i] = 0f
        }
        runRealRadix2Fft(fftRe, fftIm)

        // Normalización por longitud + ganancia perceptual por frecuencia
        val invNorm = 3.6f * sensitivity / (FFT_SIZE * 0.25f)
        for (b in 0 until BANDS) {
            val start = internalStartBins[b]
            val end = internalEndBins[b]
            var sum = 0f
            var peak = 0f
            val count = end - start
            for (i in start until end) {
                val mag = hypot(fftRe[i], fftIm[i]) * invNorm
                sum += mag
                if (mag > peak) peak = mag
            }
            val avg = if (count > 0) sum / count else 0f
            // Mezcla energía media + pico del bin para reflejar transientes sin aplastar agudos
            val combined = avg * 0.55f + peak * 0.45f
            val tilt = 1f + b * 0.028f
            val compressed = (combined * tilt).let { v ->
                if (v <= 0f) 0f else (v / (1f + v * 0.45f)).coerceIn(0f, 1f)
            }
            targetBands[b] = compressed
        }
    }

    private fun runRealRadix2Fft(re: FloatArray, im: FloatArray) {
        for (i in 0 until FFT_SIZE) {
            val j = fftBitRev[i]
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var half = 1
        while (half < FFT_SIZE) {
            val step = half shl 1
            val stride = FFT_SIZE / step
            for (k in 0 until half) {
                val tw = k * stride
                val wRe = fftCos[tw]
                val wIm = fftSin[tw]
                var i = k
                while (i < FFT_SIZE) {
                    val j = i + half
                    val tRe = wRe * re[j] - wIm * im[j]
                    val tIm = wRe * im[j] + wIm * re[j]
                    re[j] = re[i] - tRe
                    im[j] = im[i] - tIm
                    re[i] += tRe
                    im[i] += tIm
                    i += step
                }
            }
            half = step
        }
    }

    /**
     * Avanza el estado visual sincronizado con el VSync de pantalla (`dtSec`).
     * Garantiza animación continua sin tirones tanto a 60 Hz como a 120 Hz.
     */
    fun stepFrame(
        dtSec: Float,
        sensitivity: Float = 1.0f,
        smoothing: Float = 0.5f,
    ) {
        val now = System.nanoTime()
        val safeDt = dtSec.coerceIn(0.001f, 0.05f)
        val sens = sensitivity.coerceIn(0.4f, 2.5f)
        val smooth = smoothing.coerceIn(0f, 1f)

        val internalLive = LiveAudioSpectrumTap.isActive(now)
        val sysLive = !internalLive && hasVisualizerData && (now - lastVisualizerPacketNanos) < 600_000_000L

        activeSource = when {
            internalLive -> {
                computeInternalFft(sens)
                AudioSpectrumSource.INTERNAL_DSP
            }
            sysLive -> AudioSpectrumSource.SYSTEM_VISUALIZER
            else -> {
                targetBands.fill(0f)
                targetWaveform.fill(0f)
                AudioSpectrumSource.IDLE
            }
        }

        val attackTau = 0.010f + smooth * 0.024f
        val releaseTau = 0.055f + smooth * 0.240f
        val attackAlpha = 1f - exp(-safeDt / attackTau)
        val releaseAlpha = 1f - exp(-safeDt / releaseTau)
        val waveAlpha = 1f - exp(-safeDt / (0.012f + smooth * 0.022f))
        val peakDrop = safeDt * (0.28f - smooth * 0.14f)

        var total = 0f
        var bassSum = 0f
        var bassMax = 0f
        var midSum = 0f
        var trebleSum = 0f

        for (b in 0 until BANDS) {
            val tgt = if (activeSource == AudioSpectrumSource.SYSTEM_VISUALIZER) {
                (targetBands[b] * sens).coerceIn(0f, 1f)
            } else {
                targetBands[b]
            }
            val cur = bands[b]
            val k = if (tgt > cur) attackAlpha else releaseAlpha
            val next = (cur + (tgt - cur) * k).coerceIn(0f, 1f)
            bands[b] = next

            peaks[b] = if (next >= peaks[b]) next else max(next, peaks[b] - peakDrop)

            total += next
            when {
                b < 18 -> {
                    bassSum += next
                    if (next > bassMax) bassMax = next
                }
                b < 42 -> midSum += next
                else -> trebleSum += next
            }
        }

        for (i in 0 until WAVEFORM_SIZE) {
            waveform[i] += (targetWaveform[i] - waveform[i]) * waveAlpha
        }

        val bass = ((bassSum / 18f) * 0.45f + bassMax * 0.55f).coerceIn(0f, 1f)
        val mid = (midSum / 24f).coerceIn(0f, 1f)
        val treble = (trebleSum / (BANDS - 42).toFloat()).coerceIn(0f, 1f)
        bassEnergy = bass
        midEnergy = mid
        trebleEnergy = treble

        val rawLoud = ((total / BANDS) * 2.6f).coerceIn(0f, 1f)
        val loudAlpha = 1f - exp(-safeDt / 0.065f)
        loudness = (loudness + (rawLoud - loudness) * loudAlpha).coerceIn(0f, 1f)

        // Detección de transientes de bombo / golpe para latidos nítidos
        val bassAvgAlpha = 1f - exp(-safeDt / 0.35f)
        runningBassAvg += (bass - runningBassAvg) * bassAvgAlpha
        val onset = ((bass - runningBassAvg * 1.18f) * 3.8f).coerceIn(0f, 1f)
        val beatDecay = 1f - exp(-safeDt / 0.15f)
        beatPulse = if (onset > beatPulse) onset else (beatPulse * (1f - beatDecay)).coerceIn(0f, 1f)
    }

    fun release() {
        if (observingTap) {
            LiveAudioSpectrumTap.unregisterObserver()
            observingTap = false
        }
        detachSystemVisualizer()
        activeSource = AudioSpectrumSource.IDLE
        bands.fill(0f)
        peaks.fill(0f)
        targetBands.fill(0f)
        waveform.fill(0f)
        targetWaveform.fill(0f)
        loudness = 0f
        bassEnergy = 0f
        midEnergy = 0f
        trebleEnergy = 0f
        beatPulse = 0f
    }
}
