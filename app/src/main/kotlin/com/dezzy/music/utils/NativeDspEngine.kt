package com.dezzy.music.utils

import timber.log.Timber
import java.nio.ByteBuffer

/**
 * C++20 JNI bridge for:
 *  - Real-time 64-bit TDF-II Parametric EQ, Sub-Bass, Mid/Side Virtualizer, Preamp,
 *    and Soft-Knee Anti-Clip Limiter (zero-copy over DirectByteBuffer).
 *  - High-speed audio spectrum FFT analysis and 3D spherical visualizer projection.
 */
object NativeDspEngine {

    private var isLoaded = false

    init {
        try {
            System.loadLibrary("dezzy_dsp")
            isLoaded = true
            Timber.i("[NativeDspEngine] libdezzy_dsp.so successfully loaded into memory")
        } catch (t: Throwable) {
            Timber.w(t, "[NativeDspEngine] Native library not found or failed to load. Using Kotlin fallback.")
            isLoaded = false
        }
    }

    fun isNativeSupported(): Boolean = isLoaded

    fun createAudioDspContext(): Long =
        if (isLoaded) runCatching { createAudioDspContextNative() }.getOrDefault(0L) else 0L

    fun destroyAudioDspContext(ctxPtr: Long) {
        if (isLoaded && ctxPtr != 0L) {
            runCatching { destroyAudioDspContextNative(ctxPtr) }
        }
    }

    fun resetAudioDspContext(ctxPtr: Long) {
        if (isLoaded && ctxPtr != 0L) {
            runCatching { resetAudioDspContextNative(ctxPtr) }
        }
    }

    fun configureAudioDspContext(
        ctxPtr: Long,
        sampleRate: Int,
        channels: Int,
        bandCount: Int,
        types: IntArray,
        freqs: FloatArray,
        gains: FloatArray,
        qs: FloatArray,
        enabledMask: BooleanArray,
        eqEnabled: Boolean,
        bassStrength: Float,
        virtualizerStrength: Float,
        outputGainDb: Float,
        limiterEnabled: Boolean,
        vocalMix: Float,
        vocalBassGuard: Boolean,
        muffledAmount: Float = 0f,
        reverbMix: Float = 0f,
        reverbRoomSize: Float = 0.72f,
        reverbDamping: Float = 0.50f,
    ) {
        if (!isLoaded || ctxPtr == 0L) return
        runCatching {
            configureAudioDspContextNative(
                ctxPtr = ctxPtr,
                sampleRate = sampleRate,
                channels = channels,
                bandCount = bandCount,
                typesArray = types,
                freqsArray = freqs,
                gainsArray = gains,
                qsArray = qs,
                enabledArray = enabledMask,
                eqEnabled = eqEnabled,
                bassStrength = bassStrength,
                virtualizerStrength = virtualizerStrength,
                outputGainDb = outputGainDb,
                limiterEnabled = limiterEnabled,
                vocalMix = vocalMix,
                vocalBassGuard = vocalBassGuard,
                muffledAmount = muffledAmount,
                reverbMix = reverbMix,
                reverbRoomSize = reverbRoomSize,
                reverbDamping = reverbDamping,
            )
        }
    }

    /**
     * Returns gain reduction in dB (>= 0), or -1f if direct buffer / native unavailable.
     */
    fun processAudioDirect(
        ctxPtr: Long,
        inBuffer: ByteBuffer,
        inOffsetBytes: Int,
        outBuffer: ByteBuffer,
        lengthBytes: Int,
        isFloat: Boolean,
    ): Float {
        if (!isLoaded || ctxPtr == 0L || !inBuffer.isDirect || !outBuffer.isDirect) return -1f
        return processAudioDirectNative(
            ctxPtr = ctxPtr,
            inDirectBuffer = inBuffer,
            inOffsetBytes = inOffsetBytes,
            outDirectBuffer = outBuffer,
            lengthBytes = lengthBytes,
            isFloat = isFloat,
        )
    }

    external fun createAudioDspContextNative(): Long

    external fun destroyAudioDspContextNative(ctxPtr: Long)

    external fun resetAudioDspContextNative(ctxPtr: Long)

    external fun configureAudioDspContextNative(
        ctxPtr: Long,
        sampleRate: Int,
        channels: Int,
        bandCount: Int,
        typesArray: IntArray,
        freqsArray: FloatArray,
        gainsArray: FloatArray,
        qsArray: FloatArray,
        enabledArray: BooleanArray,
        eqEnabled: Boolean,
        bassStrength: Float,
        virtualizerStrength: Float,
        outputGainDb: Float,
        limiterEnabled: Boolean,
        vocalMix: Float,
        vocalBassGuard: Boolean,
        muffledAmount: Float,
        reverbMix: Float,
        reverbRoomSize: Float,
        reverbDamping: Float,
    )

    external fun processAudioDirectNative(
        ctxPtr: Long,
        inDirectBuffer: ByteBuffer,
        inOffsetBytes: Int,
        outDirectBuffer: ByteBuffer,
        lengthBytes: Int,
        isFloat: Boolean,
    ): Float

    external fun initSphereNative(pointCount: Int)

    external fun computeSpherePointsNative(
        outBuffer: FloatArray,
        timeSec: Float,
        bandsArray: FloatArray,
        loudness: Float,
        cx: Float,
        cy: Float,
        baseR: Float,
        orbAlpha: Float
    )

    external fun processFftNative(
        fftByteArray: ByteArray,
        inOutBands: FloatArray,
        prevLoudness: Float
    ): Float
}
