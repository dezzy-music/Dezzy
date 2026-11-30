package com.dezzy.music.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import com.dezzy.music.utils.NativeDspEngine
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * High-precision Dezzy DSP AudioProcessor powered natively by C++20 (`libdezzy_dsp.so`)
 * with lock-free config updates and an identical 64-bit Kotlin fallback.
 *
 * Handles:
 *  - Multi-band parametric Biquad EQ (64-bit TDF-II)
 *  - Analog sub-bass shelf (68 Hz)
 *  - Phase-coherent Mid/Side stereo virtualizer
 *  - Smoothed preamp output gain
 *  - Soft-knee true-peak anti-clip limiter & 16-bit TPDF dither
 */
class DezzyBiquadAudioProcessor : AudioProcessor {

    private var inputAudioFormat = AudioFormat.NOT_SET
    private var outputAudioFormat = AudioFormat.NOT_SET
    private var buffer = AudioProcessor.EMPTY_BUFFER
    private var outputBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    private var nativeCtxPtr: Long = 0L
    private var appliedVersion: Long = -1L
    private var currentSnapshot: AudioDspSnapshot = DezzyEqManager.snapshot

    private val fallbackEngine = DspFallbackEngine()
    private var scratchFloat = FloatArray(0)
    private var scratchShort = ShortArray(0)

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
        ) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        this.inputAudioFormat = inputAudioFormat
        this.outputAudioFormat = inputAudioFormat

        if (nativeCtxPtr == 0L && NativeDspEngine.isNativeSupported()) {
            nativeCtxPtr = NativeDspEngine.createAudioDspContext()
        } else if (nativeCtxPtr != 0L) {
            NativeDspEngine.resetAudioDspContext(nativeCtxPtr)
        }
        fallbackEngine.resetStates()
        appliedVersion = -1L
        syncConfigIfNeeded()
        return outputAudioFormat
    }

    override fun isActive(): Boolean = true

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        syncConfigIfNeeded()

        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frameBytes = channels * (if (isFloat) 4 else 2)
        val alignedBytes = (remaining / frameBytes) * frameBytes
        if (alignedBytes <= 0) return

        if (buffer.capacity() < alignedBytes) {
            buffer = ByteBuffer.allocateDirect(alignedBytes).order(ByteOrder.nativeOrder())
        } else {
            buffer.clear()
        }

        // Fast bit-perfect bypass when no DSP stage is active
        if (!currentSnapshot.hasActiveProcessing()) {
            val savedLimit = inputBuffer.limit()
            val inputOrder = inputBuffer.order()
            if (alignedBytes < remaining) {
                inputBuffer.limit(inputBuffer.position() + alignedBytes)
            }
            buffer.put(inputBuffer)
            inputBuffer.limit(savedLimit)
            buffer.flip()
            outputBuffer = buffer
            DezzyEqManager.reportLimiterGainReduction(0f)
            com.dezzy.music.utils.LiveAudioSpectrumTap.pushPcmBuffer(
                buffer = buffer,
                byteLength = alignedBytes,
                channels = channels,
                isFloat = isFloat,
                sampleRate = inputAudioFormat.sampleRate,
                byteOrder = inputOrder,
            )
            return
        }

        // Fast zero-copy C++20 native DSP path when buffer is direct & matches native byte order
        if (nativeCtxPtr != 0L && inputBuffer.isDirect && inputBuffer.order() == ByteOrder.nativeOrder()) {
            val grDb = NativeDspEngine.processAudioDirect(
                ctxPtr = nativeCtxPtr,
                inBuffer = inputBuffer,
                inOffsetBytes = inputBuffer.position(),
                outBuffer = buffer,
                lengthBytes = alignedBytes,
                isFloat = isFloat,
            )
            if (grDb >= 0f) {
                inputBuffer.position(inputBuffer.position() + alignedBytes)
                buffer.limit(alignedBytes)
                buffer.position(0)
                outputBuffer = buffer
                DezzyEqManager.reportLimiterGainReduction(grDb)
                com.dezzy.music.utils.LiveAudioSpectrumTap.pushPcmBuffer(
                    buffer = buffer,
                    byteLength = alignedBytes,
                    channels = channels,
                    isFloat = isFloat,
                    sampleRate = inputAudioFormat.sampleRate,
                )
                return
            }
        }

        // Clean Kotlin 64-bit TDF-II fallback (for non-direct / big-endian buffers / JVM tests)
        processWithFallback(inputBuffer, alignedBytes, isFloat)
        com.dezzy.music.utils.LiveAudioSpectrumTap.pushPcmBuffer(
            buffer = buffer,
            byteLength = alignedBytes,
            channels = channels,
            isFloat = isFloat,
            sampleRate = inputAudioFormat.sampleRate,
        )
    }

    private fun processWithFallback(inputBuffer: ByteBuffer, alignedBytes: Int, isFloat: Boolean) {
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        if (isFloat) {
            val totalFloats = alignedBytes / 4
            val frames = totalFloats / channels
            if (scratchFloat.size < totalFloats) {
                scratchFloat = FloatArray(totalFloats)
            }
            inputBuffer.asFloatBuffer().get(scratchFloat, 0, totalFloats)
            val grDb = fallbackEngine.processFloatArray(scratchFloat, frames, channels)
            buffer.asFloatBuffer().put(scratchFloat, 0, totalFloats)
            DezzyEqManager.reportLimiterGainReduction(grDb)
        } else {
            val totalShorts = alignedBytes / 2
            val frames = totalShorts / channels
            if (scratchShort.size < totalShorts) {
                scratchShort = ShortArray(totalShorts)
            }
            inputBuffer.asShortBuffer().get(scratchShort, 0, totalShorts)
            val grDb = fallbackEngine.processShortArray(scratchShort, frames, channels)
            buffer.asShortBuffer().put(scratchShort, 0, totalShorts)
            DezzyEqManager.reportLimiterGainReduction(grDb)
        }

        inputBuffer.position(inputBuffer.position() + alignedBytes)
        buffer.limit(alignedBytes)
        buffer.position(0)
        outputBuffer = buffer
    }

    private fun syncConfigIfNeeded() {
        val latest = DezzyEqManager.snapshot
        if (latest.version == appliedVersion || inputAudioFormat == AudioFormat.NOT_SET) return

        appliedVersion = latest.version
        currentSnapshot = latest

        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val ch = inputAudioFormat.channelCount.coerceIn(1, 8)
        fallbackEngine.configure(sr, ch, latest)

        val ctx = nativeCtxPtr
        if (ctx != 0L) {
            val bands = latest.bands
            val count = bands.size.coerceAtMost(32)
            val types = IntArray(count) { bands[it].type.ordinal }
            val freqs = FloatArray(count) { bands[it].frequencyHz }
            val gains = FloatArray(count) { bands[it].gainDb }
            val qs = FloatArray(count) { bands[it].qFactor }
            val enabledMask = BooleanArray(count) { bands[it].isEnabled }

            NativeDspEngine.configureAudioDspContext(
                ctxPtr = ctx,
                sampleRate = sr,
                channels = ch,
                bandCount = count,
                types = types,
                freqs = freqs,
                gains = gains,
                qs = qs,
                enabledMask = enabledMask,
                eqEnabled = latest.eqEnabled,
                bassStrength = latest.bassBoostStrength,
                virtualizerStrength = latest.virtualizerStrength,
                outputGainDb = latest.outputGainDb,
                limiterEnabled = latest.limiterEnabled,
                vocalMix = latest.vocalMix,
                vocalBassGuard = latest.vocalBassGuard,
                muffledAmount = latest.muffledAmount,
                reverbMix = latest.reverbMix,
                reverbRoomSize = latest.reverbRoomSize,
                reverbDamping = latest.reverbDamping,
            )
        }
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val output = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return output
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        fallbackEngine.resetStates()
        if (nativeCtxPtr != 0L) {
            NativeDspEngine.resetAudioDspContext(nativeCtxPtr)
        }
        DezzyEqManager.reportLimiterGainReduction(0f)
    }

    override fun reset() {
        flush()
        if (nativeCtxPtr != 0L) {
            NativeDspEngine.destroyAudioDspContext(nativeCtxPtr)
            nativeCtxPtr = 0L
        }
        appliedVersion = -1L
        inputAudioFormat = AudioFormat.NOT_SET
        outputAudioFormat = AudioFormat.NOT_SET
    }
}
