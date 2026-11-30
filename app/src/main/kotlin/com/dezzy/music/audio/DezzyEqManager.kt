package com.dezzy.music.audio

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.dezzy.music.audio.models.EqBand
import com.dezzy.music.audio.models.FilterType
import com.dezzy.music.utils.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

data class AtmosphereState(
    val muffledAmount: Float = 0f,
    val reverbMix: Float = 0f,
    val reverbRoomSize: Float = 0.72f,
    val reverbDamping: Float = 0.50f,
) {
    val isActive: Boolean
        get() = muffledAmount >= 0.01f || reverbMix >= 0.01f

    val muffledCutoffHz: Int
        get() = if (muffledAmount < 0.01f) 20_000
        else (20_000.0 * (360.0 / 20_000.0).pow(muffledAmount.toDouble().coerceIn(0.0, 1.0))).roundToInt()
}

data class AudioDspSnapshot(
    val version: Long = 0L,
    val eqEnabled: Boolean = false,
    val bands: List<EqBand> = emptyList(),
    val bassBoostStrength: Float = 0f,
    val virtualizerStrength: Float = 0f,
    val outputGainDb: Float = 0f,
    val limiterEnabled: Boolean = true,
    /** -1f = 100% Instrumental (Karaoke), 0f = Original, +1f = 100% Solo Voz (Acapella) */
    val vocalMix: Float = 0f,
    val vocalBassGuard: Boolean = true,
    /** Surgical 4th-order Muffled Low-Pass filter [0f..1f] */
    val muffledAmount: Float = 0f,
    /** Stereo 4-ch Hadamard FDN Reverb mix [0f..1f] */
    val reverbMix: Float = 0f,
    val reverbRoomSize: Float = 0.72f,
    val reverbDamping: Float = 0.50f,
) {
    fun hasActiveProcessing(): Boolean {
        if (abs(vocalMix) >= 0.01f) return true
        if (muffledAmount >= 0.01f || reverbMix >= 0.01f) return true
        if (bassBoostStrength > 0.005f) return true
        if (virtualizerStrength > 0.005f) return true
        if (abs(outputGainDb) > 0.05f) return true
        if (!eqEnabled) return false
        return bands.any { band ->
            band.isEnabled && (
                band.type == FilterType.LOW_PASS ||
                    band.type == FilterType.HIGH_PASS ||
                    abs(band.gainDb) >= 0.05f
                )
        }
    }
}

object DezzyEqManager {
    val bands = MutableStateFlow(createDefaultBands())
    val isEqEnabled = MutableStateFlow(false)
    val limiterEnabled = MutableStateFlow(true)
    val limiterGainReductionDb = MutableStateFlow(0f)

    /** -1f (Solo Instrumental / Karaoke) .. 0f (Original) .. +1f (Solo Voz / Acapella) */
    val vocalMix = MutableStateFlow(0f)
    val vocalBassGuard = MutableStateFlow(true)
    val normalizationBoostDbFlow = MutableStateFlow(0f)
    val atmosphere = MutableStateFlow(AtmosphereState())

    @Volatile
    private var userOutputGainDb: Float = 0f
    @Volatile
    private var normalizationBoostDb: Float = 0f

    private val versionCounter = AtomicLong(1L)
    @Volatile
    private var lastTelemetryUpdateNs = 0L

    @Volatile
    var snapshot: AudioDspSnapshot = AudioDspSnapshot(
        version = 1L,
        eqEnabled = false,
        bands = bands.value,
        limiterEnabled = true,
    )
        private set

    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val BANDS_KEY = stringPreferencesKey("parametric_eq_bands")
    private val ENABLED_KEY = booleanPreferencesKey("parametric_eq_enabled")
    private val VOCAL_BASS_GUARD_KEY = booleanPreferencesKey("vocal_separator_bass_guard")
    private val MUFFLED_AMOUNT_KEY = floatPreferencesKey("atmosphere_muffled_amount")
    private val REVERB_MIX_KEY = floatPreferencesKey("atmosphere_reverb_mix")
    private val REVERB_ROOM_KEY = floatPreferencesKey("atmosphere_reverb_room")
    private val REVERB_DAMPING_KEY = floatPreferencesKey("atmosphere_reverb_damping")

    fun initAndLoad(context: Context) {
        scope.launch {
            try {
                val prefs = context.dataStore.data.first()
                isEqEnabled.value = prefs[ENABLED_KEY] ?: false
                vocalBassGuard.value = prefs[VOCAL_BASS_GUARD_KEY] ?: true
                val loadedAtm = AtmosphereState(
                    muffledAmount = (prefs[MUFFLED_AMOUNT_KEY] ?: 0f).coerceIn(0f, 1f),
                    reverbMix = (prefs[REVERB_MIX_KEY] ?: 0f).coerceIn(0f, 1f),
                    reverbRoomSize = (prefs[REVERB_ROOM_KEY] ?: 0.72f).coerceIn(0f, 1f),
                    reverbDamping = (prefs[REVERB_DAMPING_KEY] ?: 0.50f).coerceIn(0f, 1f),
                )
                atmosphere.value = loadedAtm

                val bandsJson = prefs[BANDS_KEY]
                if (!bandsJson.isNullOrEmpty()) {
                    try {
                        val loadedBands = Json.decodeFromString<List<EqBand>>(bandsJson)
                        if (loadedBands.isNotEmpty()) {
                            bands.value = loadedBands
                        }
                    } catch (_: Exception) {
                    }
                }
                publishSnapshot(
                    eqEnabled = isEqEnabled.value,
                    bandsList = bands.value,
                    bassBoostStrength = snapshot.bassBoostStrength,
                    virtualizerStrength = snapshot.virtualizerStrength,
                    outputGainDb = snapshot.outputGainDb,
                    limiter = limiterEnabled.value,
                    vMix = vocalMix.value,
                    vBassGuard = vocalBassGuard.value,
                    atm = loadedAtm,
                )
            } catch (_: Exception) {
            }

            launch {
                bands.collectLatest { currentBands ->
                    try {
                        val json = Json.encodeToString(currentBands)
                        context.dataStore.edit { it[BANDS_KEY] = json }
                    } catch (_: Exception) {
                    }
                }
            }
            launch {
                isEqEnabled.collectLatest { enabled ->
                    try {
                        context.dataStore.edit { it[ENABLED_KEY] = enabled }
                    } catch (_: Exception) {
                    }
                }
            }
            launch {
                vocalBassGuard.collectLatest { guard ->
                    try {
                        context.dataStore.edit { it[VOCAL_BASS_GUARD_KEY] = guard }
                    } catch (_: Exception) {
                    }
                }
            }
            launch {
                atmosphere.collectLatest { atm ->
                    try {
                        context.dataStore.edit {
                            it[MUFFLED_AMOUNT_KEY] = atm.muffledAmount
                            it[REVERB_MIX_KEY] = atm.reverbMix
                            it[REVERB_ROOM_KEY] = atm.reverbRoomSize
                            it[REVERB_DAMPING_KEY] = atm.reverbDamping
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun setAtmosphere(
        muffledAmount: Float = atmosphere.value.muffledAmount,
        reverbMix: Float = atmosphere.value.reverbMix,
        reverbRoomSize: Float = atmosphere.value.reverbRoomSize,
        reverbDamping: Float = atmosphere.value.reverbDamping,
    ) {
        val next = AtmosphereState(
            muffledAmount = muffledAmount.coerceIn(0f, 1f).let { if (it < 0.01f) 0f else it },
            reverbMix = reverbMix.coerceIn(0f, 1f).let { if (it < 0.01f) 0f else it },
            reverbRoomSize = reverbRoomSize.coerceIn(0f, 1f),
            reverbDamping = reverbDamping.coerceIn(0f, 1f),
        )
        atmosphere.value = next
        val cur = snapshot
        publishSnapshot(
            eqEnabled = cur.eqEnabled,
            bandsList = cur.bands,
            bassBoostStrength = cur.bassBoostStrength,
            virtualizerStrength = cur.virtualizerStrength,
            outputGainDb = cur.outputGainDb,
            limiter = cur.limiterEnabled,
            vMix = cur.vocalMix,
            vBassGuard = cur.vocalBassGuard,
            atm = next,
        )
    }

    fun setVocalIsolation(mix: Float, bassGuard: Boolean = vocalBassGuard.value) {
        val clamped = mix.coerceIn(-1f, 1f).let { if (abs(it) < 0.02f) 0f else it }
        vocalMix.value = clamped
        vocalBassGuard.value = bassGuard
        val cur = snapshot
        publishSnapshot(
            eqEnabled = cur.eqEnabled,
            bandsList = cur.bands,
            bassBoostStrength = cur.bassBoostStrength,
            virtualizerStrength = cur.virtualizerStrength,
            outputGainDb = cur.outputGainDb,
            limiter = cur.limiterEnabled,
            vMix = clamped,
            vBassGuard = bassGuard,
        )
    }

    fun cycleVocalIsolationPreset() {
        val current = vocalMix.value
        val next = when {
            current > -0.3f && current < 0.3f -> -1f // Original -> Instrumental (Karaoke)
            current <= -0.3f -> 1f                   // Karaoke -> Solo Voz (Acapella)
            else -> 0f                               // Acapella -> Original
        }
        setVocalIsolation(next, vocalBassGuard.value)
    }

    fun setNormalizationBoostDb(boostDb: Float) {
        val clamped = boostDb.coerceIn(0f, 12f).let { if (it < 0.05f) 0f else it }
        if (abs(normalizationBoostDb - clamped) < 0.02f) return
        normalizationBoostDb = clamped
        normalizationBoostDbFlow.value = clamped
        val cur = snapshot
        publishSnapshot(
            eqEnabled = cur.eqEnabled,
            bandsList = cur.bands,
            bassBoostStrength = cur.bassBoostStrength,
            virtualizerStrength = cur.virtualizerStrength,
            outputGainDb = (userOutputGainDb + clamped).coerceIn(-15f, 15f),
            limiter = cur.limiterEnabled,
            vMix = cur.vocalMix,
            vBassGuard = cur.vocalBassGuard,
        )
    }

    fun setLimiterEnabled(enabled: Boolean) {
        limiterEnabled.value = enabled
        val cur = snapshot
        publishSnapshot(
            eqEnabled = cur.eqEnabled,
            bandsList = cur.bands,
            bassBoostStrength = cur.bassBoostStrength,
            virtualizerStrength = cur.virtualizerStrength,
            outputGainDb = cur.outputGainDb,
            limiter = enabled,
            vMix = cur.vocalMix,
            vBassGuard = cur.vocalBassGuard,
        )
    }

    fun updateFromParametric(enabled: Boolean, newBands: List<EqBand>) {
        isEqEnabled.value = enabled
        val finalBands = if (newBands.isNotEmpty()) newBands.map { it.copy() } else bands.value
        if (newBands.isNotEmpty()) {
            bands.value = finalBands
        }
        val cur = snapshot
        publishSnapshot(
            eqEnabled = enabled,
            bandsList = finalBands,
            bassBoostStrength = cur.bassBoostStrength,
            virtualizerStrength = cur.virtualizerStrength,
            outputGainDb = cur.outputGainDb,
            limiter = limiterEnabled.value,
            vMix = cur.vocalMix,
            vBassGuard = cur.vocalBassGuard,
        )
    }

    fun updateFromSystemSettings(enabled: Boolean, levelsMb: List<Int>) {
        isEqEnabled.value = enabled
        val defaultFrequencies = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

        val newBands = levelsMb.mapIndexed { index, levelMb ->
            val freq = defaultFrequencies.getOrElse(index) { 1000f }
            val gainDb = (levelMb / 100f).coerceIn(-24f, 24f)
            val type = when {
                index == 0 -> FilterType.LOW_SHELF
                index == levelsMb.lastIndex -> FilterType.HIGH_SHELF
                else -> FilterType.PEAKING
            }

            EqBand(
                id = index,
                type = type,
                frequencyHz = freq,
                gainDb = gainDb,
                qFactor = 0.707f,
            )
        }

        val finalBands = if (newBands.isNotEmpty()) newBands else bands.value
        if (newBands.isNotEmpty()) {
            bands.value = finalBands
        }
        val cur = snapshot
        publishSnapshot(
            eqEnabled = enabled,
            bandsList = finalBands,
            bassBoostStrength = cur.bassBoostStrength,
            virtualizerStrength = cur.virtualizerStrength,
            outputGainDb = cur.outputGainDb,
            limiter = limiterEnabled.value,
            vMix = cur.vocalMix,
            vBassGuard = cur.vocalBassGuard,
        )
    }

    fun updateEngineControls(
        eqEnabled: Boolean,
        newBands: List<EqBand>,
        bassBoostEnabled: Boolean,
        bassBoostStrength: Int,
        virtualizerEnabled: Boolean,
        virtualizerStrength: Int,
        outputGainEnabled: Boolean,
        outputGainMb: Int,
        limiter: Boolean = limiterEnabled.value,
    ) {
        isEqEnabled.value = eqEnabled
        limiterEnabled.value = limiter
        val finalBands = if (newBands.isNotEmpty()) newBands.map { it.copy() } else bands.value
        if (newBands.isNotEmpty()) {
            bands.value = finalBands
        }
        val bassNorm = if (bassBoostEnabled) (bassBoostStrength / 1000f).coerceIn(0f, 1f) else 0f
        val virtNorm = if (virtualizerEnabled) (virtualizerStrength / 1000f).coerceIn(0f, 1f) else 0f
        val gainDb = if (outputGainEnabled) (outputGainMb / 100f).coerceIn(-15f, 15f) else 0f
        userOutputGainDb = gainDb
        val combinedOutputGainDb = (gainDb + normalizationBoostDb).coerceIn(-15f, 15f)
        val cur = snapshot

        publishSnapshot(
            eqEnabled = eqEnabled,
            bandsList = finalBands,
            bassBoostStrength = bassNorm,
            virtualizerStrength = virtNorm,
            outputGainDb = combinedOutputGainDb,
            limiter = limiter,
            vMix = cur.vocalMix,
            vBassGuard = cur.vocalBassGuard,
        )
    }

    fun reportLimiterGainReduction(grDb: Float) {
        val next = grDb.coerceIn(0f, 24f)
        val current = limiterGainReductionDb.value
        if (next == 0f && current == 0f) return
        val nowNs = System.nanoTime()
        if (next > 0f && nowNs - lastTelemetryUpdateNs < 80_000_000L && abs(current - next) < 1.0f) {
            return
        }
        if (abs(current - next) >= 0.15f || (next == 0f && current != 0f)) {
            lastTelemetryUpdateNs = nowNs
            limiterGainReductionDb.value = next
        }
    }

    @Synchronized
    private fun publishSnapshot(
        eqEnabled: Boolean,
        bandsList: List<EqBand>,
        bassBoostStrength: Float,
        virtualizerStrength: Float,
        outputGainDb: Float,
        limiter: Boolean,
        vMix: Float,
        vBassGuard: Boolean,
        atm: AtmosphereState = atmosphere.value,
    ) {
        snapshot = AudioDspSnapshot(
            version = versionCounter.incrementAndGet(),
            eqEnabled = eqEnabled,
            bands = bandsList.map { it.copy() },
            bassBoostStrength = bassBoostStrength,
            virtualizerStrength = virtualizerStrength,
            outputGainDb = outputGainDb,
            limiterEnabled = limiter,
            vocalMix = vMix,
            vocalBassGuard = vBassGuard,
            muffledAmount = atm.muffledAmount,
            reverbMix = atm.reverbMix,
            reverbRoomSize = atm.reverbRoomSize,
            reverbDamping = atm.reverbDamping,
        )
    }

    private fun createDefaultBands(): List<EqBand> {
        val defaultFrequencies = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        return defaultFrequencies.mapIndexed { index, freq ->
            EqBand(
                id = index,
                type = when (index) {
                    0 -> FilterType.LOW_SHELF
                    defaultFrequencies.lastIndex -> FilterType.HIGH_SHELF
                    else -> FilterType.PEAKING
                },
                frequencyHz = freq,
                gainDb = 0f,
                qFactor = 0.707f,
            )
        }
    }
}
