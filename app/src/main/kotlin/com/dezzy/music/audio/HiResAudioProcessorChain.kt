package com.dezzy.music.audio

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor

/**
 * Cadena de procesado del "Motor de audio Hi-Res" (Ajustes > Reproductor).
 *
 * Con la salida float activada, ExoPlayer entrega el audio a los procesadores
 * en PCM float de 32 bits. La cadena por defecto de Media3 incluye
 * SilenceSkippingAudioProcessor, que solo acepta PCM de 16 bits y haría fallar
 * la reproducción; esta cadena usa procesadores nativos en float de 32/64 bits:
 * DezzyBiquadAudioProcessor (EQ paramétrico C++20, Sub-Bass, Virtualizer M/S,
 * Ganancia y Limitador Anti-Clip) y Sonic (velocidad / tono).
 *
 * @param enableSonic cuando es false, Sonic queda inactivo si no se altera pitch/speed.
 */
class HiResAudioProcessorChain(
    private val includeSonic: Boolean = true,
) : AudioProcessorChain {

    private val sonic = SonicAudioProcessor()
    private val dezzyDsp = DezzyBiquadAudioProcessor()
    private val processors = if (includeSonic) {
        arrayOf<AudioProcessor>(dezzyDsp, sonic)
    } else {
        arrayOf<AudioProcessor>(dezzyDsp)
    }

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        val safeSpeed = if (kotlin.math.abs(playbackParameters.speed - 1f) < 0.005f) 1f else playbackParameters.speed
        val safePitch = if (kotlin.math.abs(playbackParameters.pitch - 1f) < 0.005f) 1f else playbackParameters.pitch
        if (includeSonic) {
            sonic.setSpeed(safeSpeed)
            sonic.setPitch(safePitch)
        }
        return if (safeSpeed == playbackParameters.speed && safePitch == playbackParameters.pitch) {
            playbackParameters
        } else {
            PlaybackParameters(safeSpeed, safePitch)
        }
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long =
        if (includeSonic && sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration

    override fun getSkippedOutputFrameCount(): Long = 0L
}
