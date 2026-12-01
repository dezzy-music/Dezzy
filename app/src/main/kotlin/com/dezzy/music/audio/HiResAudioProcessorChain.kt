package com.dezzy.music.audio

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import kotlin.math.abs

internal fun normalizePlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
    val safeSpeed = if (abs(playbackParameters.speed - 1f) < 0.005f) 1f else playbackParameters.speed
    val safePitch = if (abs(playbackParameters.pitch - 1f) < 0.005f) 1f else playbackParameters.pitch
    return if (safeSpeed == playbackParameters.speed && safePitch == playbackParameters.pitch) {
        playbackParameters
    } else {
        PlaybackParameters(safeSpeed, safePitch)
    }
}

/**
 * Cadena de procesado del "Motor de audio Hi-Res" (Ajustes > Reproductor).
 *
 * Con la salida float activada, ExoPlayer entrega el audio a los procesadores
 * en PCM float de 32 bits. La cadena por defecto de Media3 incluye
 * SilenceSkippingAudioProcessor, que solo acepta PCM de 16 bits y haría fallar
 * la reproducción; esta cadena usa procesadores nativos en float de 32/64 bits:
 * DezzyBiquadAudioProcessor (EQ paramétrico C++20, Sub-Bass, Virtualizer M/S,
 * Ganancia y Limitador Anti-Clip) y Sonic (velocidad / tono).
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
        val normalized = normalizePlaybackParameters(playbackParameters)
        if (includeSonic) {
            sonic.setSpeed(normalized.speed)
            sonic.setPitch(normalized.pitch)
        }
        return normalized
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long =
        if (includeSonic && sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration

    override fun getSkippedOutputFrameCount(): Long = 0L
}

/**
 * Standard 16-bit PCM processor chain with conservative music silence-skipping
 * thresholds (avoids accelerating soft passages) and a deadzone around 1.0x speed/pitch.
 */
class StandardAudioProcessorChain : AudioProcessorChain {
    private val delegate = DefaultAudioSink.DefaultAudioProcessorChain(
        arrayOf<AudioProcessor>(DezzyBiquadAudioProcessor()),
        SilenceSkippingAudioProcessor(
            /* minimumSilenceDurationUs = */ 2_000_000L,
            /* silenceRetentionRatio = */ 0.35f,
            /* maxSilenceToKeepDurationUs = */ 650_000L,
            /* minVolumeToKeepPercentageWhenMuting = */ 10,
            /* silenceThresholdLevel = */ 150.toShort(),
        ),
        SonicAudioProcessor(),
    )

    override fun getAudioProcessors(): Array<AudioProcessor> = delegate.audioProcessors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters =
        delegate.applyPlaybackParameters(normalizePlaybackParameters(playbackParameters))

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean =
        delegate.applySkipSilenceEnabled(skipSilenceEnabled)

    override fun getMediaDuration(playoutDuration: Long): Long =
        delegate.getMediaDuration(playoutDuration)

    override fun getSkippedOutputFrameCount(): Long =
        delegate.skippedOutputFrameCount
}
