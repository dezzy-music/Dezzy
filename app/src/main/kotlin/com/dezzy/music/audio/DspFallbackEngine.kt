package com.dezzy.music.audio

import com.dezzy.music.audio.models.EqBand
import com.dezzy.music.audio.models.FilterType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin 64-bit TDF-II DSP engine mirroring `dezzy_dsp.cpp` so non-direct buffers
 * and JVM unit tests execute the exact same biquad + sub-bass + Mid/Side virtualizer +
 * soft-knee limiter mathematics as the native C++20 runtime.
 */
internal class DspFallbackEngine {

    private companion object {
        const val MAX_CHANNELS = 8
        const val LIMITER_CEILING = 0.965 // -0.31 dBFS clean headroom
        const val VOCAL_FFT_SIZE = 1024
        const val VOCAL_HOP_SIZE = 256
        const val VOCAL_MASK = VOCAL_FFT_SIZE - 1
        const val VOCAL_BINS = VOCAL_FFT_SIZE / 2 + 1
    }

    class BiquadState {
        var b0 = 1.0
        var b1 = 0.0
        var b2 = 0.0
        var a1 = 0.0
        var a2 = 0.0
        var active = false
        var lastType: FilterType? = null
        val z1 = DoubleArray(MAX_CHANNELS)
        val z2 = DoubleArray(MAX_CHANNELS)

        fun resetStates() {
            z1.fill(0.0)
            z2.fill(0.0)
        }

        fun processSample(x: Double, ch: Int): Double {
            val y = b0 * x + z1[ch]
            var nextZ1 = b1 * x - a1 * y + z2[ch]
            var nextZ2 = b2 * x - a2 * y
            if (abs(nextZ1) < 1e-24) nextZ1 = 0.0
            if (abs(nextZ2) < 1e-24) nextZ2 = 0.0
            z1[ch] = nextZ1
            z2[ch] = nextZ2
            return y
        }
    }

    private var vocalMix = 0.0
    private var vocalBassGuard = true

    private var muffledAmount = 0.0
    private val muffledLp1 = BiquadState()
    private val muffledLp2 = BiquadState()
    private val muffledWarmthBell = BiquadState()
    private val muffledSubHpf = BiquadState()
    private var muffledTargetWet = 0.0
    private var muffledCurrentWet = 0.0
    private var muffledWetSmoothCoeff = 0.002
    private var muffledGainTrim = 1.0

    private var reverbMix = 0.0
    private var reverbRoomSize = 0.72
    private var reverbDamping = 0.50
    private var reverbFeedbackGain = 0.72
    private var reverbDampCoeff = 0.45
    private var reverbTargetMix = 0.0
    private var reverbCurrentMix = 0.0
    private var reverbMixSmoothCoeff = 0.001
    private var reverbLfoPhase = 0.0
    private var reverbLfoInc = 0.00006
    private var reverbPreparedSr = 0
    private var reverbWetHpfAlpha = 0.985
    private var reverbWetHpfPrevInL = 0.0
    private var reverbWetHpfPrevInR = 0.0
    private var reverbWetHpfStateL = 0.0
    private var reverbWetHpfStateR = 0.0
    private var reverbPreDelayL = DoubleArray(0)
    private var reverbPreDelayR = DoubleArray(0)
    private var reverbPreDelayIdx = 0
    private var reverbPreDelayTapSamples = 600
    private val reverbErOffsetsL = IntArray(4)
    private val reverbErOffsetsR = IntArray(4)
    private val reverbDelays = Array(4) { DoubleArray(0) }
    private val reverbDelayIdx = IntArray(4)
    private val reverbDampState = DoubleArray(4)
    private val reverbApL = Array(2) { DoubleArray(0) }
    private val reverbApR = Array(2) { DoubleArray(0) }
    private val reverbApIdxL = IntArray(2)
    private val reverbApIdxR = IntArray(2)
    private val vocalWin = DoubleArray(VOCAL_FFT_SIZE) { i ->
        sin(Math.PI * (i + 0.5) / VOCAL_FFT_SIZE)
    }
    private val vocalCos = DoubleArray(VOCAL_FFT_SIZE) { i ->
        cos(-2.0 * Math.PI * i / VOCAL_FFT_SIZE)
    }
    private val vocalSin = DoubleArray(VOCAL_FFT_SIZE) { i ->
        sin(-2.0 * Math.PI * i / VOCAL_FFT_SIZE)
    }
    private val vocalBitRev = IntArray(VOCAL_FFT_SIZE) { i ->
        var rev = 0
        var x = i
        repeat(10) {
            rev = (rev shl 1) or (x and 1)
            x = x shr 1
        }
        rev
    }
    private val vocalInL = DoubleArray(VOCAL_FFT_SIZE)
    private val vocalInR = DoubleArray(VOCAL_FFT_SIZE)
    private val vocalOutL = DoubleArray(VOCAL_FFT_SIZE)
    private val vocalOutR = DoubleArray(VOCAL_FFT_SIZE)
    private val vocalFftRe = DoubleArray(VOCAL_FFT_SIZE)
    private val vocalFftIm = DoubleArray(VOCAL_FFT_SIZE)
    private val vocalBinMidRe = DoubleArray(VOCAL_BINS)
    private val vocalBinMidIm = DoubleArray(VOCAL_BINS)
    private val vocalBinSideRe = DoubleArray(VOCAL_BINS)
    private val vocalBinSideIm = DoubleArray(VOCAL_BINS)
    private val vocalBinPowerLSmooth = DoubleArray(VOCAL_BINS)
    private val vocalBinPowerRSmooth = DoubleArray(VOCAL_BINS)
    private val vocalBinCrossSmooth = DoubleArray(VOCAL_BINS)
    private val vocalBinPanRaw = DoubleArray(VOCAL_BINS)
    private val vocalBinCenterSmooth = DoubleArray(VOCAL_BINS)
    private var vocalWritePos = 0
    private var vocalHopCount = 0

    private var eqEnabled = false
    private var eqFilters = emptyArray<BiquadState>()
    private val bassShelf = BiquadState()
    private var virtualizerStrength = 0.0
    private var sideLpCoeff = 0.02
    private var sideLpState = 0.0
    private var targetOutputGain = 1.0
    private var currentOutputGain = 1.0
    private var gainSmoothCoeff = 0.005
    private var configuredSampleRate = 0
    private var configuredChannels = 0
    private var limiterEnabled = true
    private var limiterGain = 1.0
    private var limiterHoldSamples = 0
    private var limiterHoldWindowSamples = 2000
    private var limiterReleaseCoeff = 0.00012
    private var ditherState = 0x12345678

    fun resetStates() {
        vocalInL.fill(0.0)
        vocalInR.fill(0.0)
        vocalOutL.fill(0.0)
        vocalOutR.fill(0.0)
        vocalBinPowerLSmooth.fill(0.0)
        vocalBinPowerRSmooth.fill(0.0)
        vocalBinCrossSmooth.fill(0.0)
        vocalBinCenterSmooth.fill(0.0)
        vocalWritePos = 0
        vocalHopCount = 0
        for (f in eqFilters) f.resetStates()
        bassShelf.resetStates()
        muffledLp1.resetStates()
        muffledLp2.resetStates()
        muffledWarmthBell.resetStates()
        muffledSubHpf.resetStates()
        muffledCurrentWet = muffledTargetWet
        resetReverbBuffers()
        sideLpState = 0.0
        limiterGain = 1.0
        limiterHoldSamples = 0
        currentOutputGain = targetOutputGain
    }

    private fun prepareReverb(sampleRate: Int) {
        val safeSr = sampleRate.coerceIn(8000, 192000)
        if (reverbPreparedSr == safeSr && reverbPreDelayL.isNotEmpty()) return
        reverbPreparedSr = safeSr
        val ratio = safeSr.toDouble() / 44100.0
        val preBufLen = max(64, (0.042 * safeSr).toInt())
        reverbPreDelayTapSamples = (0.014 * safeSr).toInt().coerceIn(4, preBufLen - 2)
        reverbPreDelayL = DoubleArray(preBufLen)
        reverbPreDelayR = DoubleArray(preBufLen)
        reverbPreDelayIdx = 0

        reverbErOffsetsL[0] = (0.007 * safeSr).toInt().coerceIn(1, preBufLen - 2)
        reverbErOffsetsL[1] = (0.013 * safeSr).toInt().coerceIn(1, preBufLen - 2)
        reverbErOffsetsL[2] = (0.022 * safeSr).toInt().coerceIn(1, preBufLen - 2)
        reverbErOffsetsL[3] = (0.031 * safeSr).toInt().coerceIn(1, preBufLen - 2)
        reverbErOffsetsR[0] = (0.009 * safeSr).toInt().coerceIn(1, preBufLen - 2)
        reverbErOffsetsR[1] = (0.017 * safeSr).toInt().coerceIn(1, preBufLen - 2)
        reverbErOffsetsR[2] = (0.025 * safeSr).toInt().coerceIn(1, preBufLen - 2)
        reverbErOffsetsR[3] = (0.036 * safeSr).toInt().coerceIn(1, preBufLen - 2)

        val baseDelays = intArrayOf(1307, 1699, 2113, 2749)
        val baseApL = intArrayOf(149, 211)
        val baseApR = intArrayOf(163, 229)
        for (i in 0 until 4) {
            reverbDelays[i] = DoubleArray(max(48, (baseDelays[i] * ratio).roundToInt()))
            reverbDelayIdx[i] = 0
            reverbDampState[i] = 0.0
        }
        for (a in 0 until 2) {
            reverbApL[a] = DoubleArray(max(16, (baseApL[a] * ratio).roundToInt()))
            reverbApR[a] = DoubleArray(max(16, (baseApR[a] * ratio).roundToInt()))
            reverbApIdxL[a] = 0
            reverbApIdxR[a] = 0
        }
        val w = 2.0 * Math.PI * 115.0 / safeSr.toDouble()
        reverbWetHpfAlpha = 1.0 / (1.0 + w)
        reverbLfoInc = 2.0 * Math.PI * 0.42 / safeSr.toDouble()
        reverbMixSmoothCoeff = 1.0 - exp(-1.0 / (0.025 * safeSr.toDouble()))
        reverbWetHpfPrevInL = 0.0
        reverbWetHpfPrevInR = 0.0
        reverbWetHpfStateL = 0.0
        reverbWetHpfStateR = 0.0
    }

    private fun resetReverbBuffers() {
        for (i in 0 until 4) {
            reverbDelays[i].fill(0.0)
            reverbDelayIdx[i] = 0
            reverbDampState[i] = 0.0
        }
        reverbPreDelayL.fill(0.0)
        reverbPreDelayR.fill(0.0)
        reverbPreDelayIdx = 0
        for (a in 0 until 2) {
            reverbApL[a].fill(0.0)
            reverbApR[a].fill(0.0)
            reverbApIdxL[a] = 0
            reverbApIdxR[a] = 0
        }
        reverbWetHpfPrevInL = 0.0
        reverbWetHpfPrevInR = 0.0
        reverbWetHpfStateL = 0.0
        reverbWetHpfStateR = 0.0
        reverbCurrentMix = reverbTargetMix
    }

    fun configure(sampleRate: Int, channels: Int, snapshot: AudioDspSnapshot) {
        val safeSrInt = max(8000, sampleRate)
        val safeSr = safeSrInt.toDouble()
        val safeCh = channels.coerceIn(1, MAX_CHANNELS)
        val formatChanged = configuredSampleRate != safeSrInt || configuredChannels != safeCh
        configuredSampleRate = safeSrInt
        configuredChannels = safeCh
        eqEnabled = snapshot.eqEnabled

        gainSmoothCoeff = 1.0 - exp(-1.0 / (0.008 * safeSr))
        limiterHoldWindowSamples = max(1, (0.045 * safeSr).roundToInt())
        limiterReleaseCoeff = 1.0 - exp(-1.0 / (0.180 * safeSr))
        sideLpCoeff = 1.0 - exp((-2.0 * Math.PI * 160.0) / safeSr)

        if (formatChanged) {
            resetStates()
        }

        val prevMix = vocalMix
        vocalMix = snapshot.vocalMix.toDouble().coerceIn(-1.0, 1.0)
        vocalBassGuard = snapshot.vocalBassGuard
        if (abs(vocalMix) < 0.01 && abs(prevMix) >= 0.01) {
            vocalInL.fill(0.0)
            vocalInR.fill(0.0)
            vocalOutL.fill(0.0)
            vocalOutR.fill(0.0)
            vocalBinPowerLSmooth.fill(0.0)
            vocalBinPowerRSmooth.fill(0.0)
            vocalBinCrossSmooth.fill(0.0)
            vocalBinCenterSmooth.fill(0.0)
            vocalWritePos = 0
            vocalHopCount = 0
        }

        val bassNorm = snapshot.bassBoostStrength.toDouble().coerceIn(0.0, 1.0)
        muffledWetSmoothCoeff = 1.0 - exp(-1.0 / (0.015 * safeSr))
        muffledAmount = snapshot.muffledAmount.toDouble().coerceIn(0.0, 1.0)
        if (muffledAmount < 0.01) {
            muffledTargetWet = 0.0
        } else {
            muffledTargetWet = 1.0
            muffledGainTrim = 10.0.pow((-1.2 * muffledAmount) / 20.0)
            val cutoffHz = 20000.0 * (360.0 / 20000.0).pow(muffledAmount)
            computeBiquad(muffledLp1, FilterType.LOW_PASS, cutoffHz, 0.0, 0.54119610, true, safeSr)
            computeBiquad(muffledLp2, FilterType.LOW_PASS, cutoffHz, 0.0, 1.30656296, true, safeSr)
            val warmthDb = 2.4 * muffledAmount * (1.0 - 0.45 * bassNorm)
            computeBiquad(muffledWarmthBell, FilterType.PEAKING, 185.0, warmthDb, 0.85, true, safeSr)
            computeBiquad(muffledSubHpf, FilterType.HIGH_PASS, 24.0, 0.0, 0.70710678, true, safeSr)
        }

        reverbMix = snapshot.reverbMix.toDouble().coerceIn(0.0, 1.0)
        reverbRoomSize = snapshot.reverbRoomSize.toDouble().coerceIn(0.0, 1.0)
        reverbDamping = snapshot.reverbDamping.toDouble().coerceIn(0.0, 1.0)
        if (reverbMix < 0.01) {
            reverbTargetMix = 0.0
        } else {
            prepareReverb(safeSrInt)
            reverbTargetMix = reverbMix
            reverbFeedbackGain = 0.48 + 0.42 * reverbRoomSize
            reverbDampCoeff = 0.08 + 0.70 * reverbDamping
        }

        virtualizerStrength = snapshot.virtualizerStrength.toDouble().coerceIn(0.0, 1.0)
        val outDb = snapshot.outputGainDb.toDouble().coerceIn(-15.0, 15.0)
        targetOutputGain = 10.0.pow(outDb / 20.0)
        limiterEnabled = snapshot.limiterEnabled

        if (snapshot.bassBoostStrength > 0.005f) {
            computeBiquad(
                target = bassShelf,
                type = FilterType.LOW_SHELF,
                freqHz = 68.0,
                gainDb = bassNorm * 9.0,
                q = 0.68,
                enabled = true,
                sampleRate = safeSr,
            )
        } else {
            bassShelf.active = false
        }

        val bands = snapshot.bands
        val newFilters = Array(bands.size) { idx ->
            val old = if (idx < eqFilters.size) eqFilters[idx] else BiquadState()
            val band = bands[idx]
            computeBiquad(
                target = old,
                type = band.type,
                freqHz = band.frequencyHz.toDouble(),
                gainDb = band.gainDb.toDouble(),
                q = band.qFactor.toDouble(),
                enabled = band.isEnabled,
                sampleRate = safeSr,
            )
            old
        }
        eqFilters = newFilters
    }

    fun processFloatArray(samples: FloatArray, frameCount: Int, channels: Int): Float {
        val ch = channels.coerceIn(1, MAX_CHANNELS)
        val scratch = DoubleArray(ch)
        for (f in 0 until frameCount) {
            val base = f * ch
            for (c in 0 until ch) {
                scratch[c] = samples[base + c].toDouble()
            }
            processFrame(scratch, ch)
            for (c in 0 until ch) {
                samples[base + c] = scratch[c].toFloat()
            }
        }
        return currentGainReductionDb()
    }

    fun processShortArray(samples: ShortArray, frameCount: Int, channels: Int): Float {
        val ch = channels.coerceIn(1, MAX_CHANNELS)
        val scratch = DoubleArray(ch)
        val invScale = 1.0 / 32768.0
        for (f in 0 until frameCount) {
            val base = f * ch
            for (c in 0 until ch) {
                scratch[c] = samples[base + c].toDouble() * invScale
            }
            processFrame(scratch, ch)
            for (c in 0 until ch) {
                val dither = nextTpdfDither()
                val quantized = kotlin.math.round(scratch[c] * 32767.0 + dither).toInt()
                samples[base + c] = quantized.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return currentGainReductionDb()
    }

    private fun smoothStep(edge0: Double, edge1: Double, x: Double): Double {
        if (edge1 <= edge0) return if (x >= edge1) 1.0 else 0.0
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    private fun runFft512(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = VOCAL_FFT_SIZE
        for (i in 0 until n) {
            val j = vocalBitRev[i]
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var half = 1
        while (half < n) {
            val step = half shl 1
            val stride = n / step
            for (k in 0 until half) {
                val twIdx = k * stride
                val wRe = vocalCos[twIdx]
                val wIm = if (inverse) -vocalSin[twIdx] else vocalSin[twIdx]
                var i = k
                while (i < n) {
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
        if (inverse) {
            val invN = 1.0 / n
            for (i in 0 until n) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }

    private fun applyVocalSeparator(chSamples: DoubleArray) {
        val mix = vocalMix
        if (abs(mix) < 0.01) return

        vocalInL[vocalWritePos] = chSamples[0]
        vocalInR[vocalWritePos] = chSamples[1]
        vocalWritePos = (vocalWritePos + 1) and VOCAL_MASK
        vocalHopCount++

        val outL = vocalOutL[vocalWritePos]
        val outR = vocalOutR[vocalWritePos]
        vocalOutL[vocalWritePos] = 0.0
        vocalOutR[vocalWritePos] = 0.0

        if (vocalHopCount >= VOCAL_HOP_SIZE) {
            vocalHopCount = 0
            for (i in 0 until VOCAL_FFT_SIZE) {
                val idx = (vocalWritePos + i) and VOCAL_MASK
                val w = vocalWin[i]
                vocalFftRe[i] = vocalInL[idx] * w
                vocalFftIm[i] = vocalInR[idx] * w
            }
            runFft512(vocalFftRe, vocalFftIm, inverse = false)

            for (k in 0 until VOCAL_BINS) {
                val mk = (VOCAL_FFT_SIZE - k) and VOCAL_MASK
                val a = vocalFftRe[k]
                val b = vocalFftIm[k]
                val c = vocalFftRe[mk]
                val d = vocalFftIm[mk]

                val lRe = 0.5 * (a + c)
                val lIm = 0.5 * (b - d)
                val rRe = 0.5 * (b + d)
                val rIm = -0.5 * (a - c)

                vocalBinMidRe[k] = 0.5 * (lRe + rRe)
                vocalBinMidIm[k] = 0.5 * (lIm + rIm)
                vocalBinSideRe[k] = 0.5 * (lRe - rRe)
                vocalBinSideIm[k] = 0.5 * (lIm - rIm)

                val pL = lRe * lRe + lIm * lIm
                val pR = rRe * rRe + rIm * rIm
                val crossRe = lRe * rRe + lIm * rIm
                vocalBinPowerLSmooth[k] += 0.45 * (pL - vocalBinPowerLSmooth[k])
                vocalBinPowerRSmooth[k] += 0.45 * (pR - vocalBinPowerRSmooth[k])
                vocalBinCrossSmooth[k] += 0.45 * (crossRe - vocalBinCrossSmooth[k])
                val rawPan = (2.0 * vocalBinCrossSmooth[k]) / (vocalBinPowerLSmooth[k] + vocalBinPowerRSmooth[k] + 1e-12)
                vocalBinPanRaw[k] = max(0.0, rawPan)
            }

            val binHz = configuredSampleRate.coerceAtLeast(8000).toDouble() / VOCAL_FFT_SIZE
            for (k in 0 until VOCAL_BINS) {
                val pPrev = vocalBinPanRaw[max(0, k - 1)]
                val pCurr = vocalBinPanRaw[k]
                val pNext = vocalBinPanRaw[minOf(VOCAL_BINS - 1, k + 1)]
                val freqSmoothed = 0.2 * pPrev + 0.6 * pCurr + 0.2 * pNext
                vocalBinCenterSmooth[k] += 0.55 * (freqSmoothed - vocalBinCenterSmooth[k])
                val center = vocalBinCenterSmooth[k].coerceIn(0.0, 1.0)
                val freqHz = k * binHz

                var outMRe = vocalBinMidRe[k]
                var outMIm = vocalBinMidIm[k]
                var outSRe = vocalBinSideRe[k]
                var outSIm = vocalBinSideIm[k]

                if (mix < 0.0) {
                    val kAmt = -mix
                    val bassFade = if (vocalBassGuard) {
                        smoothStep(135.0, 220.0, freqHz)
                    } else {
                        smoothStep(55.0, 130.0, freqHz)
                    }
                    val airTaper = 1.0 - 0.55 * smoothStep(5200.0, 11500.0, freqHz)
                    val vocalProb = center.pow(2.2) * bassFade * airTaper
                    val midGain = 1.0 - kAmt * (0.985 * vocalProb)
                    val sideGain = 1.0 + 0.06 * kAmt * vocalProb
                    outMRe *= midGain
                    outMIm *= midGain
                    outSRe *= sideGain
                    outSIm *= sideGain
                } else {
                    val kAmt = mix
                    val lowCut = smoothStep(125.0, 210.0, freqHz)
                    val airCut = 1.0 - 0.72 * smoothStep(5800.0, 12000.0, freqHz)
                    val voxMask = center.pow(1.8) * (0.02 + 0.98 * lowCut) * airCut
                    val midGain = (1.0 - kAmt) + kAmt * (1.12 * voxMask)
                    val sideGain = (1.0 - kAmt) + kAmt * (0.03 + 0.08 * voxMask)
                    outMRe *= midGain
                    outMIm *= midGain
                    outSRe *= sideGain
                    outSIm *= sideGain
                }

                val oLRe = outMRe + outSRe
                val oLIm = outMIm + outSIm
                val oRRe = outMRe - outSRe
                val oRIm = outMIm - outSIm

                if (k == 0 || k == VOCAL_BINS - 1) {
                    vocalFftRe[k] = oLRe
                    vocalFftIm[k] = oRRe
                } else {
                    vocalFftRe[k] = oLRe - oRIm
                    vocalFftIm[k] = oLIm + oRRe
                    vocalFftRe[VOCAL_FFT_SIZE - k] = oLRe + oRIm
                    vocalFftIm[VOCAL_FFT_SIZE - k] = -oLIm + oRRe
                }
            }

            runFft512(vocalFftRe, vocalFftIm, inverse = true)
            for (i in 0 until VOCAL_FFT_SIZE) {
                val idx = (vocalWritePos + i) and VOCAL_MASK
                val synW = vocalWin[i] * 0.5
                vocalOutL[idx] += vocalFftRe[i] * synW
                vocalOutR[idx] += vocalFftIm[i] * synW
            }
        }

        chSamples[0] = outL
        chSamples[1] = outR
    }

    private fun applyMuffledFilter(chSamples: DoubleArray, ch: Int) {
        muffledCurrentWet += muffledWetSmoothCoeff * (muffledTargetWet - muffledCurrentWet)
        if (muffledCurrentWet < 0.001 && muffledTargetWet < 0.001) {
            muffledCurrentWet = 0.0
            muffledLp1.active = false
            muffledLp2.active = false
            muffledWarmthBell.active = false
            muffledSubHpf.active = false
            return
        }

        val wetMix = muffledCurrentWet
        val dryMix = 1.0 - wetMix
        for (c in 0 until ch) {
            val dry = chSamples[c]
            var w = dry
            if (muffledSubHpf.active) w = muffledSubHpf.processSample(w, c)
            if (muffledWarmthBell.active) w = muffledWarmthBell.processSample(w, c)
            if (muffledLp1.active) w = muffledLp1.processSample(w, c)
            if (muffledLp2.active) w = muffledLp2.processSample(w, c)
            w *= muffledGainTrim
            chSamples[c] = dry * dryMix + w * wetMix
        }
    }

    private fun tankSoftKnee(x: Double): Double {
        val ax = abs(x)
        if (ax <= 0.85) return x
        val over = ax - 0.85
        val comp = 0.85 + over / (1.0 + over * 2.5)
        return if (x >= 0.0) comp else -comp
    }

    private fun readModulatedDelay(dl: DoubleArray, writeIdx: Int, extraSamples: Double): Double {
        val len = dl.size
        val i0 = extraSamples.toInt()
        val frac = extraSamples - i0.toDouble()
        var idx0 = writeIdx + i0
        if (idx0 >= len) idx0 -= len
        var idx1 = idx0 + 1
        if (idx1 >= len) idx1 = 0
        return dl[idx0] * (1.0 - frac) + dl[idx1] * frac
    }

    private fun applyStereoFdnReverb(chSamples: DoubleArray) {
        reverbCurrentMix += reverbMixSmoothCoeff * (reverbTargetMix - reverbCurrentMix)
        if (reverbCurrentMix < 0.001 && reverbTargetMix < 0.001) {
            if (reverbCurrentMix != 0.0) {
                reverbCurrentMix = 0.0
                resetReverbBuffers()
            }
            return
        }
        if (reverbPreDelayL.isEmpty()) return

        val mix = reverbCurrentMix
        val dryL = chSamples[0]
        val dryR = chSamples[1]

        val preLen = reverbPreDelayL.size
        reverbPreDelayL[reverbPreDelayIdx] = tankSoftKnee(dryL)
        reverbPreDelayR[reverbPreDelayIdx] = tankSoftKnee(dryR)

        fun readPre(buf: DoubleArray, offset: Int): Double {
            var idx = reverbPreDelayIdx - offset
            if (idx < 0) idx += preLen
            return buf[idx]
        }

        var pL = readPre(reverbPreDelayL, reverbPreDelayTapSamples)
        var pR = readPre(reverbPreDelayR, reverbPreDelayTapSamples)

        val erL = 0.38 * readPre(reverbPreDelayL, reverbErOffsetsL[0]) +
            0.26 * readPre(reverbPreDelayR, reverbErOffsetsL[1]) +
            0.18 * readPre(reverbPreDelayL, reverbErOffsetsL[2]) +
            0.12 * readPre(reverbPreDelayR, reverbErOffsetsL[3])
        val erR = 0.38 * readPre(reverbPreDelayR, reverbErOffsetsR[0]) +
            0.26 * readPre(reverbPreDelayL, reverbErOffsetsR[1]) +
            0.18 * readPre(reverbPreDelayR, reverbErOffsetsR[2]) +
            0.12 * readPre(reverbPreDelayL, reverbErOffsetsR[3])

        reverbPreDelayIdx = (reverbPreDelayIdx + 1) % preLen

        val hpfInL = pL
        val hpfInR = pR
        val cleanL = reverbWetHpfAlpha * (reverbWetHpfStateL + hpfInL - reverbWetHpfPrevInL)
        val cleanR = reverbWetHpfAlpha * (reverbWetHpfStateR + hpfInR - reverbWetHpfPrevInR)
        reverbWetHpfPrevInL = hpfInL
        reverbWetHpfPrevInR = hpfInR
        reverbWetHpfStateL = if (abs(cleanL) < 1e-24) 0.0 else cleanL
        reverbWetHpfStateR = if (abs(cleanR) < 1e-24) 0.0 else cleanR
        pL = reverbWetHpfStateL
        pR = reverbWetHpfStateR

        val kApGain = 0.56
        for (a in 0 until 2) {
            val bL = reverbApL[a]
            val idxL = reverbApIdxL[a]
            val zL = bL[idxL]
            val fL = pL + kApGain * zL
            bL[idxL] = if (abs(fL) < 1e-24) 0.0 else fL
            pL = zL - kApGain * fL
            reverbApIdxL[a] = (idxL + 1) % bL.size

            val bR = reverbApR[a]
            val idxR = reverbApIdxR[a]
            val zR = bR[idxR]
            val fR = pR + kApGain * zR
            bR[idxR] = if (abs(fR) < 1e-24) 0.0 else fR
            pR = zR - kApGain * fR
            reverbApIdxR[a] = (idxR + 1) % bR.size
        }

        val twoPi = 2.0 * Math.PI
        reverbLfoPhase += reverbLfoInc
        if (reverbLfoPhase >= twoPi) reverbLfoPhase -= twoPi
        val mod0 = 5.0 * (1.0 + sin(reverbLfoPhase))
        val mod2 = 5.0 * (1.0 + cos(reverbLfoPhase))

        val damp = reverbDampCoeff
        val oneMinusDamp = 1.0 - damp
        for (i in 0 until 4) {
            val dl = reverbDelays[i]
            val raw = when (i) {
                0 -> readModulatedDelay(dl, reverbDelayIdx[i], mod0)
                2 -> readModulatedDelay(dl, reverbDelayIdx[i], mod2)
                else -> dl[reverbDelayIdx[i]]
            }
            val filtered = oneMinusDamp * raw + damp * reverbDampState[i]
            reverbDampState[i] = if (abs(filtered) < 1e-24) 0.0 else filtered
        }

        val a0 = reverbDampState[0]
        val a1 = reverbDampState[1]
        val a2 = reverbDampState[2]
        val a3 = reverbDampState[3]
        val fb = reverbFeedbackGain
        val h0 = 0.5 * (a0 + a1 + a2 + a3)
        val h1 = 0.5 * (a0 - a1 + a2 - a3)
        val h2 = 0.5 * (a0 + a1 - a2 - a3)
        val h3 = 0.5 * (a0 - a1 - a2 + a3)

        val in0 = fb * h0 + 0.35 * pL
        val in1 = fb * h1 + 0.35 * pR
        val in2 = fb * h2 + 0.25 * (pL + pR)
        val in3 = fb * h3 + 0.25 * (pL - pR)

        fun writeDelay(lineIdx: Int, v: Double) {
            val dl = reverbDelays[lineIdx]
            val idx = reverbDelayIdx[lineIdx]
            dl[idx] = if (abs(v) < 1e-24) 0.0 else v
            reverbDelayIdx[lineIdx] = (idx + 1) % dl.size
        }
        writeDelay(0, in0)
        writeDelay(1, in1)
        writeDelay(2, in2)
        writeDelay(3, in3)

        val wetL = 0.24 * erL + 0.54 * (a0 + a2) - 0.22 * (a1 - a3)
        val wetR = 0.24 * erR + 0.54 * (a1 + a3) + 0.22 * (a0 - a2)
        val dryGain = 1.0 - 0.36 * mix
        val wetGain = 0.85 * mix
        chSamples[0] = dryL * dryGain + wetL * wetGain
        chSamples[1] = dryR * dryGain + wetR * wetGain
    }

    private fun processFrame(chSamples: DoubleArray, ch: Int) {
        if (ch >= 2 && abs(vocalMix) >= 0.01) {
            applyVocalSeparator(chSamples)
        }

        if (eqEnabled) {
            for (filter in eqFilters) {
                if (!filter.active) continue
                for (c in 0 until ch) {
                    chSamples[c] = filter.processSample(chSamples[c], c)
                }
            }
        }

        if (muffledTargetWet > 0.0 || muffledCurrentWet > 0.001) {
            applyMuffledFilter(chSamples, ch)
        }

        if (bassShelf.active) {
            for (c in 0 until ch) {
                chSamples[c] = bassShelf.processSample(chSamples[c], c)
            }
        }

        if (ch >= 2 && virtualizerStrength > 0.001) {
            val mid = 0.5 * (chSamples[0] + chSamples[1])
            val side = 0.5 * (chSamples[0] - chSamples[1])
            sideLpState += sideLpCoeff * (side - sideLpState)
            if (abs(sideLpState) < 1e-24) sideLpState = 0.0
            val sideHigh = side - sideLpState
            val widenedSide = sideLpState * (1.0 - 0.18 * virtualizerStrength) +
                sideHigh * (1.0 + 0.58 * virtualizerStrength)
            val balancedMid = mid * (1.0 - 0.06 * virtualizerStrength)
            chSamples[0] = balancedMid + widenedSide
            chSamples[1] = balancedMid - widenedSide
        }

        if (ch >= 2 && (reverbTargetMix > 0.0 || reverbCurrentMix > 0.001)) {
            applyStereoFdnReverb(chSamples)
        }

        currentOutputGain += gainSmoothCoeff * (targetOutputGain - currentOutputGain)
        var framePeak = 0.0
        for (c in 0 until ch) {
            if (!chSamples[c].isFinite()) chSamples[c] = 0.0
            chSamples[c] *= currentOutputGain
            framePeak = max(framePeak, abs(chSamples[c]))
        }

        if (limiterEnabled) {
            if (framePeak > LIMITER_CEILING) {
                val neededGain = LIMITER_CEILING / framePeak
                if (neededGain < limiterGain) {
                    limiterGain = neededGain
                }
                limiterHoldSamples = limiterHoldWindowSamples
            } else if (limiterHoldSamples > 0) {
                limiterHoldSamples--
            } else if (limiterGain < 1.0) {
                limiterGain += limiterReleaseCoeff * (1.0 - limiterGain)
                if (limiterGain > 0.9995) {
                    limiterGain = 1.0
                }
            }

            for (c in 0 until ch) {
                chSamples[c] = (chSamples[c] * limiterGain).coerceIn(-LIMITER_CEILING, LIMITER_CEILING)
            }
        }
    }

    private fun currentGainReductionDb(): Float {
        if (!limiterEnabled || limiterGain >= 0.999) return 0f
        val ratio = limiterGain.coerceIn(0.05, 1.0)
        return (-20.0 * kotlin.math.log10(ratio)).toFloat()
    }

    private fun nextTpdfDither(): Double {
        var s = ditherState
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        val u1 = ((s ushr 16) and 0xFFFF) / 65535.0
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        val u2 = ((s ushr 16) and 0xFFFF) / 65535.0
        ditherState = if (s == 0) 0x12345678 else s
        return (u1 - u2) * 0.5
    }

    internal fun computeBiquad(
        target: BiquadState,
        type: FilterType,
        freqHz: Double,
        gainDb: Double,
        q: Double,
        enabled: Boolean,
        sampleRate: Double,
    ) {
        if (!enabled || sampleRate <= 0.0) {
            target.active = false
            return
        }
        val safeSr = max(8000.0, sampleRate)
        val safeFreq = freqHz.coerceIn(12.0, safeSr * 0.485)
        val safeQ = q.coerceIn(0.05, 24.0)
        val safeGain = gainDb.coerceIn(-24.0, 24.0)

        val isShelfOrPeak = type == FilterType.PEAKING ||
            type == FilterType.LOW_SHELF ||
            type == FilterType.HIGH_SHELF
        if (isShelfOrPeak && abs(safeGain) < 0.01) {
            target.active = false
            return
        }

        val w0 = 2.0 * Math.PI * safeFreq / safeSr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * safeQ)
        val a = 10.0.pow(safeGain / 40.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        var b0 = 1.0
        var b1 = 0.0
        var b2 = 0.0
        var a0 = 1.0
        var a1 = 0.0
        var a2 = 0.0

        when (type) {
            FilterType.PEAKING -> {
                b0 = 1.0 + alpha * a
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * a
                a0 = 1.0 + alpha / a
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / a
            }
            FilterType.LOW_SHELF -> {
                b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
            }
            FilterType.HIGH_SHELF -> {
                b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
            }
            FilterType.LOW_PASS -> {
                b0 = (1.0 - cosW0) * 0.5
                b1 = 1.0 - cosW0
                b2 = (1.0 - cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            FilterType.HIGH_PASS -> {
                b0 = (1.0 + cosW0) * 0.5
                b1 = -(1.0 + cosW0)
                b2 = (1.0 + cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
        }

        if (abs(a0) < 1e-12 || !a0.isFinite()) {
            target.active = false
            return
        }

        val invA0 = 1.0 / a0
        val nb0 = b0 * invA0
        val nb1 = b1 * invA0
        val nb2 = b2 * invA0
        val na1 = a1 * invA0
        val na2 = a2 * invA0
        if (!nb0.isFinite() || !nb1.isFinite() || !nb2.isFinite() || !na1.isFinite() || !na2.isFinite()) {
            target.active = false
            return
        }

        val wasActive = target.active
        val prevType = target.lastType

        target.b0 = nb0
        target.b1 = nb1
        target.b2 = nb2
        target.a1 = na1
        target.a2 = na2
        target.lastType = type
        target.active = true

        if (!wasActive || prevType != type) {
            target.resetStates()
        }
    }
}
