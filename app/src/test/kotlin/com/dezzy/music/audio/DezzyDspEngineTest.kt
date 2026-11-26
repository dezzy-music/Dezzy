package com.dezzy.music.audio

import com.dezzy.music.audio.models.EqBand
import com.dezzy.music.audio.models.FilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class DezzyDspEngineTest {

    private fun generateSine(freqHz: Double, sampleRate: Int, frames: Int, amp: Double = 0.5): FloatArray {
        val out = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val v = (amp * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat()
            out[i * 2] = v
            out[i * 2 + 1] = v
        }
        return out
    }

    private fun rmsLeft(samples: FloatArray, startFrame: Int = 500): Double {
        var sum = 0.0
        var count = 0
        var i = startFrame * 2
        while (i < samples.size) {
            val s = samples[i].toDouble()
            sum += s * s
            count++
            i += 2
        }
        return sqrt(sum / count.coerceAtLeast(1))
    }

    @Test
    fun `snapshot reports active processing accurately`() {
        val flat = AudioDspSnapshot(
            version = 1L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.PEAKING, 1000f, 0f, 0.707f)),
        )
        assertFalse(flat.hasActiveProcessing())

        val lowPassEnabled = AudioDspSnapshot(
            version = 2L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.LOW_PASS, 4000f, 0f, 0.707f)),
        )
        assertTrue(lowPassEnabled.hasActiveProcessing())

        val bassOnly = AudioDspSnapshot(version = 3L, eqEnabled = false, bassBoostStrength = 0.5f)
        assertTrue(bassOnly.hasActiveProcessing())

        val disabledBand = AudioDspSnapshot(
            version = 4L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.PEAKING, 1000f, 9f, 0.707f, isEnabled = false)),
        )
        assertFalse(disabledBand.hasActiveProcessing())
    }

    @Test
    fun `low pass filter attenuates high frequencies while preserving bass`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val snapshot = AudioDspSnapshot(
            version = 10L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.LOW_PASS, 800f, 0f, 0.707f)),
            limiterEnabled = false,
        )
        engine.configure(sr, 2, snapshot)

        val lowTone = generateSine(100.0, sr, 4096, amp = 0.5)
        engine.processFloatArray(lowTone, 4096, 2)
        val lowRms = rmsLeft(lowTone)

        engine.resetStates()
        val highTone = generateSine(8000.0, sr, 4096, amp = 0.5)
        engine.processFloatArray(highTone, 4096, 2)
        val highRms = rmsLeft(highTone)

        assertTrue("100Hz should pass strongly ($lowRms)", lowRms > 0.30)
        assertTrue("8kHz should be heavily attenuated ($highRms)", highRms < 0.03)
    }

    @Test
    fun `high pass filter attenuates sub-bass while passing treble`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val snapshot = AudioDspSnapshot(
            version = 11L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.HIGH_PASS, 1500f, 0f, 0.707f)),
            limiterEnabled = false,
        )
        engine.configure(sr, 2, snapshot)

        val subBass = generateSine(80.0, sr, 4096, amp = 0.5)
        engine.processFloatArray(subBass, 4096, 2)
        val subRms = rmsLeft(subBass)

        engine.resetStates()
        val treble = generateSine(6000.0, sr, 4096, amp = 0.5)
        engine.processFloatArray(treble, 4096, 2)
        val trebleRms = rmsLeft(treble)

        assertTrue("80Hz sub-bass should be attenuated ($subRms)", subRms < 0.02)
        assertTrue("6kHz treble should pass ($trebleRms)", trebleRms > 0.30)
    }

    @Test
    fun `soft-knee anti-clip limiter prevents clipping under extreme boost`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val snapshot = AudioDspSnapshot(
            version = 12L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.PEAKING, 1000f, 15f, 1.0f)),
            bassBoostStrength = 1.0f,
            outputGainDb = 15f,
            limiterEnabled = true,
        )
        engine.configure(sr, 2, snapshot)

        val hotSignal = generateSine(1000.0, sr, 4096, amp = 0.9)
        val grDb = engine.processFloatArray(hotSignal, 4096, 2)

        assertTrue("Limiter must engage and report positive gain reduction ($grDb dB)", grDb > 1.0f)
        for (sample in hotSignal) {
            assertTrue("Sample exceeded safe ceiling: $sample", sample.isFinite() && abs(sample) <= 1.0f)
        }
    }

    @Test
    fun `phase-coherent virtualizer keeps mono tight and widens high-frequency stereo`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val snapshot = AudioDspSnapshot(
            version = 13L,
            eqEnabled = false,
            virtualizerStrength = 1.0f,
            limiterEnabled = false,
        )
        engine.configure(sr, 2, snapshot)

        // Stereo high-frequency signal with L/R difference -> Side energy must grow
        val frames = 2048
        val stereoHigh = FloatArray(frames * 2)
        for (i in 0 until frames) {
            stereoHigh[i * 2] = (0.4 * sin(2.0 * PI * 4000.0 * i / sr)).toFloat()
            stereoHigh[i * 2 + 1] = 0f
        }
        engine.processFloatArray(stereoHigh, frames, 2)

        var widenedSideEnergy = 0.0
        for (i in 500 until frames) {
            val side = 0.5 * (stereoHigh[i * 2] - stereoHigh[i * 2 + 1])
            widenedSideEnergy += abs(side)
        }
        // Original mean |Side| for 0.4 sin vs 0 is ~0.2 * 0.636 = 0.127 per frame
        val avgSide = widenedSideEnergy / (frames - 500)
        assertTrue("Upper band stereo width should expand ($avgSide)", avgSide > 0.16)
    }

    @Test
    fun `multichannel processing handles 6 channels safely without NaN`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val ch = 6
        val frames = 512
        val snapshot = AudioDspSnapshot(
            version = 14L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.LOW_SHELF, 80f, 6f, 0.707f)),
            limiterEnabled = true,
        )
        engine.configure(sr, ch, snapshot)

        val pcm16 = ShortArray(frames * ch) { idx ->
            (sin(2.0 * PI * 60.0 * (idx / ch) / sr) * 16000.0).toInt().toShort()
        }
        engine.processShortArray(pcm16, frames, ch)

        assertEquals(frames * ch, pcm16.size)
        assertTrue(pcm16.any { it != 0.toShort() })
    }

    @Test
    fun `eq manager increments snapshot version on control updates`() {
        val initial = DezzyEqManager.snapshot.version
        DezzyEqManager.updateEngineControls(
            eqEnabled = true,
            newBands = listOf(EqBand(0, FilterType.PEAKING, 100f, 4f, 0.707f)),
            bassBoostEnabled = true,
            bassBoostStrength = 600,
            virtualizerEnabled = true,
            virtualizerStrength = 400,
            outputGainEnabled = true,
            outputGainMb = 300,
            limiter = true,
        )
        val updated = DezzyEqManager.snapshot
        assertTrue(updated.version > initial)
        assertEquals(0.6f, updated.bassBoostStrength, 0.001f)
        assertEquals(0.4f, updated.virtualizerStrength, 0.001f)
        assertEquals(3.0f, updated.outputGainDb, 0.001f)
        assertTrue(updated.hasActiveProcessing())
    }

    @Test
    fun `karaoke mode attenuates center vocals while preserving bass and stereo instruments`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val frames = 4096
        val snapshot = AudioDspSnapshot(
            version = 15L,
            eqEnabled = false,
            limiterEnabled = false,
            vocalMix = -1.0f,
            vocalBassGuard = true,
        )
        engine.configure(sr, 2, snapshot)

        // Center-panned 1 kHz vocal tone -> heavily suppressed in Karaoke
        val centerVocal = generateSine(1000.0, sr, frames, amp = 0.5)
        engine.processFloatArray(centerVocal, frames, 2)
        val vocalRms = rmsLeft(centerVocal)
        assertTrue("Center 1kHz vocal should be suppressed in Karaoke ($vocalRms)", vocalRms < 0.08)

        // Center-panned 70 Hz bass tone -> preserved by bass guard
        engine.resetStates()
        val centerBass = generateSine(70.0, sr, frames, amp = 0.5)
        engine.processFloatArray(centerBass, frames, 2)
        val bassRms = rmsLeft(centerBass)
        assertTrue("70Hz bass should survive Karaoke with bassGuard ($bassRms)", bassRms > 0.25)

        // Hard-panned stereo instrument (L = +s, R = -s) -> stays loud
        engine.resetStates()
        val sideSynth = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val v = (0.4 * sin(2.0 * PI * 1200.0 * i / sr)).toFloat()
            sideSynth[i * 2] = v
            sideSynth[i * 2 + 1] = -v
        }
        engine.processFloatArray(sideSynth, frames, 2)
        val sideRms = rmsLeft(sideSynth)
        assertTrue("Stereo side instruments should stay loud ($sideRms)", sideRms > 0.25)
    }

    @Test
    fun `acapella mode extracts center vocals and suppresses stereo and bass backing`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val frames = 4096
        val snapshot = AudioDspSnapshot(
            version = 16L,
            eqEnabled = false,
            limiterEnabled = false,
            vocalMix = 1.0f,
            vocalBassGuard = true,
        )
        engine.configure(sr, 2, snapshot)

        // Center-panned 1 kHz vocal tone -> stays prominent
        val centerVocal = generateSine(1000.0, sr, frames, amp = 0.4)
        engine.processFloatArray(centerVocal, frames, 2)
        val vocalRms = rmsLeft(centerVocal)
        assertTrue("Center 1kHz vocal should stay clear in Acapella ($vocalRms)", vocalRms > 0.25)

        // Center 70 Hz bass kick -> suppressed in Acapella
        engine.resetStates()
        val centerBass = generateSine(70.0, sr, frames, amp = 0.4)
        engine.processFloatArray(centerBass, frames, 2)
        val bassRms = rmsLeft(centerBass)
        assertTrue("70Hz kick/bass should be attenuated in Acapella ($bassRms)", bassRms < 0.08)

        // Pure stereo side signal (L = +s, R = -s) -> heavily attenuated in Acapella
        engine.resetStates()
        val sideSynth = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val v = (0.4 * sin(2.0 * PI * 1200.0 * i / sr)).toFloat()
            sideSynth[i * 2] = v
            sideSynth[i * 2 + 1] = -v
        }
        engine.processFloatArray(sideSynth, frames, 2)
        val sideRms = rmsLeft(sideSynth)
        assertTrue("Stereo backing should be suppressed in Acapella ($sideRms)", sideRms < 0.06)
    }
}
