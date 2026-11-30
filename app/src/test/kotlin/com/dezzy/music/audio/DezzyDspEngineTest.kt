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
            assertTrue("Sample exceeded safe ceiling: $sample", sample.isFinite() && abs(sample) <= 0.966f)
        }
    }

    @Test
    fun `brickwall hold limiter keeps 60Hz loud bass smooth without clipping or NaN`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val frames = 4096
        val snapshot = AudioDspSnapshot(
            version = 17L,
            eqEnabled = true,
            bands = listOf(EqBand(0, FilterType.LOW_SHELF, 60f, 9f, 0.707f)),
            bassBoostStrength = 1.0f,
            limiterEnabled = true,
        )
        engine.configure(sr, 2, snapshot)

        val loudBass = generateSine(60.0, sr, frames, amp = 0.95)
        val grDb = engine.processFloatArray(loudBass, frames, 2)
        assertTrue("Limiter should reduce extreme bass gain cleanly ($grDb dB)", grDb > 1.0f)
        for (s in loudBass) {
            assertTrue("Output must stay within brickwall ceiling: $s", s.isFinite() && abs(s) <= 0.966f)
        }
    }

    @Test
    fun `audio processor handles frame alignment cleanly in bypass and fallback modes`() {
        DezzyEqManager.updateEngineControls(
            eqEnabled = false,
            newBands = emptyList(),
            bassBoostEnabled = false,
            bassBoostStrength = 0,
            virtualizerEnabled = false,
            virtualizerStrength = 0,
            outputGainEnabled = false,
            outputGainMb = 0,
            limiter = true,
        )
        DezzyEqManager.setVocalIsolation(0f, true)

        val processor = DezzyBiquadAudioProcessor()
        val format = androidx.media3.common.audio.AudioProcessor.AudioFormat(
            48000,
            2,
            androidx.media3.common.C.ENCODING_PCM_16BIT,
        )
        processor.configure(format)

        // 10 frames (40 bytes) + 2 unaligned trailing bytes = 42 bytes
        val buf = java.nio.ByteBuffer.allocateDirect(42).order(java.nio.ByteOrder.nativeOrder())
        for (i in 0 until 21) {
            buf.putShort((i * 100).toShort())
        }
        buf.flip()

        processor.queueInput(buf)
        val out = processor.output
        assertEquals(40, out.remaining())
        assertEquals(2, buf.remaining())
        processor.reset()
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
        val vocalRms = rmsLeft(centerVocal, startFrame = 1200)
        assertTrue("Center 1kHz vocal should be suppressed in Karaoke ($vocalRms)", vocalRms < 0.08)

        // Center-panned 70 Hz bass tone -> preserved by bass guard
        engine.resetStates()
        val centerBass = generateSine(70.0, sr, frames, amp = 0.5)
        engine.processFloatArray(centerBass, frames, 2)
        val bassRms = rmsLeft(centerBass, startFrame = 1200)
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
        val sideRms = rmsLeft(sideSynth, startFrame = 1200)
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
        val vocalRms = rmsLeft(centerVocal, startFrame = 1200)
        assertTrue("Center 1kHz vocal should stay clear in Acapella ($vocalRms)", vocalRms > 0.25)

        // Center 70 Hz bass kick -> suppressed in Acapella
        engine.resetStates()
        val centerBass = generateSine(70.0, sr, frames, amp = 0.4)
        engine.processFloatArray(centerBass, frames, 2)
        val bassRms = rmsLeft(centerBass, startFrame = 1200)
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
        val sideRms = rmsLeft(sideSynth, startFrame = 1200)
        assertTrue("Stereo backing should be suppressed in Acapella ($sideRms)", sideRms < 0.06)
    }

    @Test
    fun `stft separator isolates vocal bin cleanly even when stereo instrument plays simultaneously`() {
        val sr = 48000
        val frames = 4096
        val engine = DspFallbackEngine()

        // Mix simultaneously: centered 1000Hz vocal (0.35) + hard-panned stereo 2400Hz guitar (L=+0.35, R=0)
        fun createMixedSong(): FloatArray {
            val buf = FloatArray(frames * 2)
            for (i in 0 until frames) {
                val vocal = 0.35 * sin(2.0 * PI * 1000.0 * i / sr)
                val guitar = 0.35 * sin(2.0 * PI * 2400.0 * i / sr)
                buf[i * 2] = (vocal + guitar).toFloat()
                buf[i * 2 + 1] = vocal.toFloat()
            }
            return buf
        }

        // Measure Goertzel bin energy at target frequency after STFT settles (frames 1024..4095)
        fun binAmplitude(samples: FloatArray, ch: Int, targetHz: Double): Double {
            val start = 1024
            val count = frames - start
            val w = 2.0 * PI * targetHz / sr
            var cosSum = 0.0
            var sinSum = 0.0
            for (i in start until frames) {
                val s = samples[i * 2 + ch].toDouble()
                cosSum += s * kotlin.math.cos(w * i)
                sinSum += s * sin(w * i)
            }
            return 2.0 * kotlin.math.hypot(cosSum, sinSum) / count
        }

        // 1) Karaoke on simultaneous mix: kills 1kHz centered vocal, preserves 2.4kHz panned guitar
        engine.configure(
            sr,
            2,
            AudioDspSnapshot(version = 20L, limiterEnabled = false, vocalMix = -1.0f, vocalBassGuard = true),
        )
        val karaokeMix = createMixedSong()
        engine.processFloatArray(karaokeMix, frames, 2)
        val voxInKaraoke = binAmplitude(karaokeMix, ch = 1, targetHz = 1000.0)
        val gtrInKaraoke = binAmplitude(karaokeMix, ch = 0, targetHz = 2400.0)
        assertTrue("1kHz vocal should be strongly cut in simultaneous mix ($voxInKaraoke)", voxInKaraoke < 0.03)
        assertTrue("2.4kHz panned guitar should remain intact ($gtrInKaraoke)", gtrInKaraoke > 0.25)

        // 2) Acapella on simultaneous mix: keeps 1kHz centered vocal, cuts 2.4kHz panned guitar
        engine.resetStates()
        engine.configure(
            sr,
            2,
            AudioDspSnapshot(version = 21L, limiterEnabled = false, vocalMix = 1.0f, vocalBassGuard = true),
        )
        val acapellaMix = createMixedSong()
        engine.processFloatArray(acapellaMix, frames, 2)
        val voxInAcapella = binAmplitude(acapellaMix, ch = 1, targetHz = 1000.0)
        val gtrInAcapella = binAmplitude(acapellaMix, ch = 0, targetHz = 2400.0)
        assertTrue("1kHz vocal should remain loud in Acapella ($voxInAcapella)", voxInAcapella > 0.25)
        assertTrue("2.4kHz panned guitar should be heavily suppressed ($gtrInAcapella)", gtrInAcapella < 0.05)
    }

    @Test
    fun `surgical 4th-order muffled filter attenuates highs steeply while keeping bass warm`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val frames = 4096
        engine.configure(
            sr,
            2,
            AudioDspSnapshot(
                version = 30L,
                eqEnabled = false,
                limiterEnabled = false,
                muffledAmount = 0.78f, // ~720 Hz underwater cutoff
                reverbMix = 0f,
            ),
        )

        // 180 Hz warm bass/low-mid stays strong
        val lowTone = generateSine(180.0, sr, frames, amp = 0.35)
        engine.processFloatArray(lowTone, frames, 2)
        val lowRms = rmsLeft(lowTone, startFrame = 1200)
        assertTrue("180 Hz warmth should stay strong in Muffled ($lowRms)", lowRms > 0.24)

        // 5000 Hz high frequency is crushed by -24 dB/oct 4th-order Butterworth cascade
        engine.resetStates()
        val highTone = generateSine(5000.0, sr, frames, amp = 0.35)
        engine.processFloatArray(highTone, frames, 2)
        val highRms = rmsLeft(highTone, startFrame = 1200)
        assertTrue("5 kHz highs must be heavily muffled ($highRms)", highRms < 0.015)
    }

    @Test
    fun `fdn stereo reverb generates smooth decorrelated decay tail without blowup or NaN`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val frames = 16384
        engine.configure(
            sr,
            2,
            AudioDspSnapshot(
                version = 31L,
                eqEnabled = false,
                limiterEnabled = true,
                muffledAmount = 0f,
                reverbMix = 0.55f,
                reverbRoomSize = 0.85f,
                reverbDamping = 0.40f,
            ),
        )

        // Feed a short 400 Hz burst followed by silence and inspect reverb tail
        val signal = FloatArray(frames * 2)
        for (i in 0 until 256) {
            val s = (0.5 * sin(2.0 * PI * 400.0 * i / sr)).toFloat()
            signal[i * 2] = s
            signal[i * 2 + 1] = s
        }
        engine.processFloatArray(signal, frames, 2)

        for (s in signal) {
            assertTrue("Reverb sample must be finite", s.isFinite())
            assertTrue("Reverb sample must never blow up", abs(s) <= 1.0f)
        }
        val earlyTailRms = rmsLeft(signal, startFrame = 2500)
        val lateTailRms = rmsLeft(signal, startFrame = 12000)
        assertTrue("Early reverb tail should carry energy ($earlyTailRms)", earlyTailRms > 0.008)
        assertTrue("FDN reverb tail must decay smoothly over time ($lateTailRms < $earlyTailRms)", lateTailRms < earlyTailRms)

        // Ensure L and R channels are genuinely stereo-decorrelated
        var diffSum = 0.0
        for (f in 2500 until 6000) {
            diffSum += abs(signal[f * 2] - signal[f * 2 + 1]).toDouble()
        }
        assertTrue("L/R reverb tail must be decorrelated in stereo ($diffSum)", diffSum > 1.0)
    }

    @Test
    fun `muffled and reverb bypass ramp smoothly without boundary step clicks`() {
        val engine = DspFallbackEngine()
        val sr = 48000
        val warmFrames = 4096
        val transitionFrames = 4096

        engine.configure(
            sr,
            2,
            AudioDspSnapshot(
                version = 32L,
                eqEnabled = false,
                limiterEnabled = true,
                muffledAmount = 0.82f,
                reverbMix = 0.50f,
                reverbRoomSize = 0.78f,
                reverbDamping = 0.45f,
            ),
        )
        val warmup = generateSine(1500.0, sr, warmFrames, amp = 0.35)
        engine.processFloatArray(warmup, warmFrames, 2)
        val lastWarmL = warmup[(warmFrames - 1) * 2]

        // Turn Muffled + Reverb OFF live and verify the transition stays finite and bounded
        engine.configure(
            sr,
            2,
            AudioDspSnapshot(
                version = 33L,
                eqEnabled = false,
                limiterEnabled = true,
                muffledAmount = 0f,
                reverbMix = 0f,
            ),
        )
        val transition = FloatArray(transitionFrames * 2)
        for (i in 0 until transitionFrames) {
            val phaseIdx = warmFrames + i
            val v = (0.35 * sin(2.0 * PI * 1500.0 * phaseIdx / sr)).toFloat()
            transition[i * 2] = v
            transition[i * 2 + 1] = v
        }
        engine.processFloatArray(transition, transitionFrames, 2)

        for (s in transition) {
            assertTrue("Transition sample must stay finite", s.isFinite())
            assertTrue("Transition sample must stay within ceiling", abs(s) <= 1.0f)
        }
        val firstJump = abs(transition[0] - lastWarmL)
        assertTrue("Live bypass transition must not produce a hard click jump ($firstJump)", firstJump < 0.12f)
        val endRms = rmsLeft(transition, startFrame = 3000)
        assertTrue("Clear 1.5 kHz signal should fully recover after fade-out ($endRms)", endRms > 0.22)
    }

    @Test
    fun `normalizePlaybackParameters snaps drift near 1x to unity and preserves intentional changes`() {
        val drifted = androidx.media3.common.PlaybackParameters(1.003f, 0.997f)
        val normalized = normalizePlaybackParameters(drifted)
        assertEquals(1f, normalized.speed, 0.0001f)
        assertEquals(1f, normalized.pitch, 0.0001f)

        val intentional = androidx.media3.common.PlaybackParameters(1.25f, 0.95f)
        val preserved = normalizePlaybackParameters(intentional)
        assertEquals(1.25f, preserved.speed, 0.0001f)
        assertEquals(0.95f, preserved.pitch, 0.0001f)
    }
}
