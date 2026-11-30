package com.dezzy.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class AudioSpectrumEngineTest {

    @Test
    fun `internal pcm tap drives frequency-selective spectrum bands and beat without system visualizer`() {
        LiveAudioSpectrumTap.resetForTesting()
        val engine = AudioSpectrumEngine()
        engine.start(audioSessionId = 0, hasRecordPermission = false)

        val sr = 48000
        val frames = 1024
        val buf = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val bass = (0.65 * sin(2.0 * PI * 140.0 * i / sr)).toFloat()
            buf.putFloat(bass)
            buf.putFloat(bass)
        }
        buf.flip()
        LiveAudioSpectrumTap.pushPcmBuffer(
            buffer = buf,
            byteLength = frames * 2 * 4,
            channels = 2,
            isFloat = true,
            sampleRate = sr,
        )

        repeat(4) {
            engine.stepFrame(dtSec = 1f / 60f, sensitivity = 1.2f, smoothing = 0.25f)
        }

        assertEquals(AudioSpectrumSource.INTERNAL_DSP, engine.activeSource)
        assertTrue("Bass energy should respond strongly (${engine.bassEnergy})", engine.bassEnergy > 0.20f)
        assertTrue("Treble energy on pure 140 Hz should stay quiet (${engine.trebleEnergy})", engine.trebleEnergy < 0.08f)
        assertTrue("Loudness must remain normalized 0..1", engine.loudness in 0.01f..1f)
        assertTrue("Waveform must track non-zero PCM signal", engine.waveform.any { kotlin.math.abs(it) > 0.1f })
        for (b in engine.bands) {
            assertTrue("All bands must be finite 0..1", b.isFinite() && b in 0f..1f)
        }

        engine.release()
        assertFalse(LiveAudioSpectrumTap.isActive())
        LiveAudioSpectrumTap.resetForTesting()
    }

    @Test
    fun `stepFrame decays cleanly to idle when audio stops without NaN`() {
        LiveAudioSpectrumTap.resetForTesting()
        val engine = AudioSpectrumEngine()
        engine.start(audioSessionId = 0, hasRecordPermission = false)
        repeat(10) {
            engine.stepFrame(dtSec = 1f / 60f, sensitivity = 1.0f, smoothing = 0.5f)
        }
        assertEquals(AudioSpectrumSource.IDLE, engine.activeSource)
        assertEquals(0f, engine.loudness, 0.001f)
        engine.release()
        LiveAudioSpectrumTap.resetForTesting()
    }
}
