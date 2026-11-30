/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.recognition

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import androidx.annotation.RequiresApi
import com.dezzy.music.innertube.YouTube
import com.dezzy.music.innertube.models.SongItem
import com.dezzy.music.shazamkit.Shazam
import com.dezzy.music.shazamkit.ShazamSignatureGenerator
import com.dezzy.music.shazamkit.models.RecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

enum class RecognitionCapturePhase {
    LISTENING,
    PROCESSING,
}

sealed interface RecognitionOutcome {
    data class Success(val result: RecognitionResult) : RecognitionOutcome
    data class NoMatch(val message: String) : RecognitionOutcome
    data object PermissionDenied : RecognitionOutcome
    data object SignatureFailed : RecognitionOutcome
    data object SilentInternalAudio : RecognitionOutcome
    data class Error(val message: String) : RecognitionOutcome
}

/**
 * Shared audio capture + acoustic fingerprinting + Shazam recognition engine used by both
 * the in-app recognition screen and the background [RecognitionBubbleService].
 */
object MusicRecognitionEngine {

    const val DEFAULT_SAMPLE_RATE_HZ = 16_000
    const val DEFAULT_RECORD_MS = 4_200L

    suspend fun recognizeFromMicrophone(
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
        recordMs: Long = DEFAULT_RECORD_MS,
        onPhase: (RecognitionCapturePhase) -> Unit = {},
        onAmplitude: (Float) -> Unit = {},
    ): RecognitionOutcome {
        onPhase(RecognitionCapturePhase.LISTENING)
        val capture = captureMicrophoneSamples(sampleRateHz, recordMs, onAmplitude)
        if (capture.permissionDenied) return RecognitionOutcome.PermissionDenied
        if (capture.errorMessage != null) return RecognitionOutcome.Error(capture.errorMessage)
        return recognizeSamples(capture.samples, onPhase = onPhase, isInternal = false)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun recognizeFromInternalAudio(
        mediaProjection: MediaProjection,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
        recordMs: Long = DEFAULT_RECORD_MS,
        onPhase: (RecognitionCapturePhase) -> Unit = {},
        onAmplitude: (Float) -> Unit = {},
    ): RecognitionOutcome {
        onPhase(RecognitionCapturePhase.LISTENING)
        val capture = captureInternalAudioSamples(mediaProjection, sampleRateHz, recordMs, onAmplitude)
        if (capture.permissionDenied) return RecognitionOutcome.PermissionDenied
        if (capture.errorMessage != null) return RecognitionOutcome.Error(capture.errorMessage)
        return recognizeSamples(capture.samples, onPhase = onPhase, isInternal = true)
    }

    /**
     * Generates a Shazam DejaVu signature from mono 16kHz PCM samples and queries Shazam.
     */
    suspend fun recognizeSamples(
        samples: ShortArray,
        onPhase: (RecognitionCapturePhase) -> Unit = {},
        isInternal: Boolean = false,
    ): RecognitionOutcome {
        if (samples.isEmpty()) return RecognitionOutcome.SignatureFailed
        if (isInternal && maxPeakAmplitude(samples) < 12) {
            return RecognitionOutcome.SilentInternalAudio
        }

        onPhase(RecognitionCapturePhase.PROCESSING)

        val signature = withContext(Dispatchers.Default) {
            ShazamSignatureGenerator().apply {
                feedPcm16Mono(samples)
            }.nextSignatureOrNull()
        } ?: return RecognitionOutcome.SignatureFailed

        val result = withContext(Dispatchers.IO) {
            Shazam.recognize(signature.uri, signature.sampleDurationMs)
        }

        return mapShazamResult(result)
    }

    /**
     * Maps a raw Shazam SDK result into a structured [RecognitionOutcome].
     */
    internal fun mapShazamResult(result: Result<RecognitionResult>): RecognitionOutcome =
        result.fold(
            onSuccess = { RecognitionOutcome.Success(it) },
            onFailure = { e ->
                val msg = e.message?.trim().orEmpty()
                if (msg.contains("no match", ignoreCase = true) || msg.contains("404")) {
                    RecognitionOutcome.NoMatch(msg)
                } else {
                    RecognitionOutcome.Error(msg)
                }
            },
        )

    internal fun maxPeakAmplitude(samples: ShortArray): Int {
        var peak = 0
        for (s in samples) {
            val v = abs(s.toInt())
            if (v > peak) peak = v
        }
        return peak
    }

    /** Resolves the recognized track on YouTube Music for in-app playback. */
    suspend fun resolveSongOnYouTube(title: String, artist: String): SongItem? =
        withContext(Dispatchers.IO) {
            runCatching {
                YouTube.search("$title $artist".trim(), YouTube.SearchFilter.FILTER_SONG)
                    .getOrNull()
                    ?.items
                    ?.filterIsInstance<SongItem>()
                    ?.firstOrNull()
            }.getOrNull()
        }

    private data class CaptureResult(
        val samples: ShortArray,
        val permissionDenied: Boolean = false,
        val errorMessage: String? = null,
    )

    @SuppressLint("MissingPermission")
    private suspend fun captureMicrophoneSamples(
        sampleRateHz: Int,
        recordMs: Long,
        onAmplitude: (Float) -> Unit,
    ): CaptureResult = withContext(Dispatchers.IO) {
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuffer = AudioRecord.getMinBufferSize(sampleRateHz, channel, encoding).coerceAtLeast(4096)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRateHz,
                channel,
                encoding,
                minBuffer,
            ).let { primary ->
                if (primary.state == AudioRecord.STATE_INITIALIZED) {
                    primary
                } else {
                    primary.release()
                    AudioRecord(
                        MediaRecorder.AudioSource.DEFAULT,
                        sampleRateHz,
                        channel,
                        encoding,
                        minBuffer,
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext CaptureResult(ShortArray(0), permissionDenied = true)
        } catch (e: Exception) {
            return@withContext CaptureResult(ShortArray(0), errorMessage = e.message)
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            return@withContext CaptureResult(ShortArray(0))
        }

        return@withContext drainAudioRecord(record, sampleRateHz, recordMs, minBuffer, onAmplitude)
    }

    @SuppressLint("MissingPermission")
    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun captureInternalAudioSamples(
        mediaProjection: MediaProjection,
        sampleRateHz: Int,
        recordMs: Long,
        onAmplitude: (Float) -> Unit,
    ): CaptureResult = withContext(Dispatchers.IO) {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRateHz)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val record = try {
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuffer)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()
        } catch (_: SecurityException) {
            return@withContext CaptureResult(ShortArray(0), permissionDenied = true)
        } catch (e: Exception) {
            return@withContext CaptureResult(ShortArray(0), errorMessage = e.message)
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            return@withContext CaptureResult(ShortArray(0))
        }

        return@withContext drainAudioRecord(record, sampleRateHz, recordMs, minBuffer, onAmplitude)
    }

    private suspend fun drainAudioRecord(
        record: AudioRecord,
        sampleRateHz: Int,
        recordMs: Long,
        minBufferBytes: Int,
        onAmplitude: (Float) -> Unit,
    ): CaptureResult {
        val totalSamples = ((recordMs / 1000.0) * sampleRateHz).toInt().coerceAtLeast(sampleRateHz)
        val output = ShortArray(totalSamples)
        val buffer = ShortArray((minBufferBytes / 2).coerceAtLeast(512))
        val coroutineActive = currentCoroutineContext()

        return try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                return CaptureResult(ShortArray(0))
            }

            var written = 0
            while (written < output.size && coroutineActive.isActive) {
                val read = record.read(buffer, 0, minOf(buffer.size, output.size - written))
                if (read > 0) {
                    System.arraycopy(buffer, 0, output, written, read)
                    written += read

                    var peak = 0
                    for (i in 0 until read) {
                        val v = abs(buffer[i].toInt())
                        if (v > peak) peak = v
                    }
                    onAmplitude((peak / 18_000f).coerceIn(0f, 1f))
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION ||
                    read == AudioRecord.ERROR_BAD_VALUE
                ) {
                    break
                }
            }

            if (written <= 0) {
                CaptureResult(ShortArray(0))
            } else {
                CaptureResult(output.copyOf(written))
            }
        } catch (_: SecurityException) {
            CaptureResult(ShortArray(0), permissionDenied = true)
        } catch (e: Exception) {
            CaptureResult(ShortArray(0), errorMessage = e.message)
        } finally {
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            }
            runCatching { record.release() }
        }
    }
}
