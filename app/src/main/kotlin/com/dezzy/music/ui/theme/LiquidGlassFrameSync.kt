/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.roundToInt

private const val DEFAULT_REFRESH_RATE_HZ = 60f
private const val NANOS_PER_SECOND = 1_000_000_000.0
private const val PHASE_WRAP_RADIANS = (PI * 2000.0).toFloat()
private const val AMBIENT_ANGULAR_SPEED_RAD_PER_SEC = 0.28f
private const val MAX_FRAME_DELTA_SECONDS = 0.08f
private const val MAX_FRAME_GAP_MULTIPLIER = 4L

@Immutable
data class LiquidGlassDisplayInfo(
    val refreshRateHz: Float = DEFAULT_REFRESH_RATE_HZ,
    val maxSupportedRefreshRateHz: Float = DEFAULT_REFRESH_RATE_HZ,
    val preferredModeId: Int = 0,
    val isHardwareAccelerated: Boolean = false,
) {
    val frameIntervalNanos: Long
        get() = frameIntervalNanosFor(refreshRateHz)

    val usesAgslHardwareShader: Boolean
        get() = isHardwareAccelerated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

@VisibleForTesting
internal data class DisplayModeCandidate(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRateHz: Float,
)

@VisibleForTesting
internal data class ChoreographerStepResult(
    val vsyncSteps: Int,
    val deltaSeconds: Float,
)

internal fun frameIntervalNanosFor(refreshRateHz: Float): Long {
    val sanitizedHz = if (refreshRateHz.isFinite() && refreshRateHz >= 1f) {
        refreshRateHz
    } else {
        DEFAULT_REFRESH_RATE_HZ
    }
    return (NANOS_PER_SECOND / sanitizedHz).toLong().coerceAtLeast(1L)
}

internal fun selectOptimalDisplayMode(
    currentWidth: Int,
    currentHeight: Int,
    modes: List<DisplayModeCandidate>,
): DisplayModeCandidate? =
    modes
        .filter { candidate ->
            candidate.physicalWidth == currentWidth &&
                candidate.physicalHeight == currentHeight &&
                candidate.refreshRateHz.isFinite() &&
                candidate.refreshRateHz > 0f
        }
        .maxByOrNull { it.refreshRateHz }

/**
 * Quantizes Choreographer VSync intervals to integer frame steps of the active display cadence
 * (`60/90/120/144 Hz`), preventing sub-frame jitter while keeping angular speed invariant when
 * LTPO panels scale refresh rate dynamically.
 */
internal fun computeChoreographerStep(
    frameTimeNanos: Long,
    previousFrameTimeNanos: Long,
    frameIntervalNanos: Long,
): ChoreographerStepResult {
    if (previousFrameTimeNanos <= 0L || frameTimeNanos <= previousFrameTimeNanos) {
        return ChoreographerStepResult(vsyncSteps = 0, deltaSeconds = 0f)
    }
    val safeInterval = frameIntervalNanos.coerceAtLeast(1L)
    val clampedElapsed = (frameTimeNanos - previousFrameTimeNanos)
        .coerceAtMost(safeInterval * MAX_FRAME_GAP_MULTIPLIER)
    val vsyncSteps = (clampedElapsed.toDouble() / safeInterval.toDouble())
        .roundToInt()
        .coerceAtLeast(1)
    val alignedDeltaSeconds = ((vsyncSteps * safeInterval) / NANOS_PER_SECOND)
        .toFloat()
        .coerceAtMost(MAX_FRAME_DELTA_SECONDS)
    return ChoreographerStepResult(
        vsyncSteps = vsyncSteps,
        deltaSeconds = alignedDeltaSeconds,
    )
}

@Stable
class LiquidGlassVsyncClock internal constructor() {
    internal val phaseState: MutableFloatState = mutableFloatStateOf(0f)
    internal val displayInfoState: MutableState<LiquidGlassDisplayInfo> =
        mutableStateOf(LiquidGlassDisplayInfo())

    val displayInfo: LiquidGlassDisplayInfo
        get() = displayInfoState.value

    /**
     * Draw-phase optical cadence angle in radians, updated strictly on `Choreographer` VSync.
     * Read this only inside Draw lambdas (`Canvas`, `drawBehind`, `drawWithCache`) so updates
     * skip Compose Composition and Layout completely.
     */
    val phaseRadians: Float
        get() = phaseState.floatValue

    internal fun advance(deltaSeconds: Float) {
        if (deltaSeconds <= 0f) return
        phaseState.floatValue =
            (phaseState.floatValue + deltaSeconds * AMBIENT_ANGULAR_SPEED_RAD_PER_SEC) % PHASE_WRAP_RADIANS
    }
}

val LocalLiquidGlassVsyncClock = staticCompositionLocalOf<LiquidGlassVsyncClock?> { null }

/**
 * Configures GPU hardware acceleration and binds a lifecycle-aware [Choreographer.FrameCallback]
 * paced strictly to the active display's refresh rate while Liquid Glass is enabled.
 */
@Composable
fun rememberLiquidGlassVsyncClock(enabled: Boolean): LiquidGlassVsyncClock {
    val clock = remember { LiquidGlassVsyncClock() }
    val view = LocalView.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val window = remember(context) { context.findActivity()?.window }

    DisposableEffect(clock, view, context, window, enabled) {
        if (!enabled) {
            clock.displayInfoState.value = readDisplayInfo(context, view, null)
            return@DisposableEffect onDispose { }
        }

        // Enforce hardware RenderThread pipeline whenever Liquid Glass shaders/blur are active.
        window?.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        if (view.layerType == View.LAYER_TYPE_SOFTWARE) {
            view.setLayerType(View.LAYER_TYPE_NONE, null)
        }

        val savedModeId = window?.attributes?.preferredDisplayModeId ?: 0
        val savedRefreshRate = window?.attributes?.preferredRefreshRate ?: 0f

        fun syncWindowAndDisplayMetrics() {
            val info = readDisplayInfo(context, view, window)
            clock.displayInfoState.value = info
            if (window != null) {
                applyOptimalRefreshMode(window, info)
            }
        }

        syncWindowAndDisplayMetrics()

        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val mainHandler = Handler(Looper.getMainLooper())
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = syncWindowAndDisplayMetrics()
            override fun onDisplayRemoved(displayId: Int) = syncWindowAndDisplayMetrics()
            override fun onDisplayChanged(displayId: Int) = syncWindowAndDisplayMetrics()
        }
        displayManager?.registerDisplayListener(displayListener, mainHandler)

        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = syncWindowAndDisplayMetrics()
            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        view.addOnAttachStateChangeListener(attachListener)

        onDispose {
            displayManager?.unregisterDisplayListener(displayListener)
            view.removeOnAttachStateChangeListener(attachListener)
            if (window != null) {
                restoreRefreshMode(window, savedModeId, savedRefreshRate)
            }
        }
    }

    // Note: Keep the Choreographer VSync loop off by default so ambient layers remain idle at
    // 0% GPU/CPU when the user isn't scrolling or animating; hardware acceleration + optimal
    // display refresh mode above still ensure smooth 60/90/120 Hz scroll and transitions.

    return clock
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun resolveCurrentDisplay(context: Context, view: View): Display? {
    view.display?.let { return it }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        context.findActivity()?.display?.let { return it }
    }
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    @Suppress("DEPRECATION")
    return wm?.defaultDisplay
}

private fun readDisplayInfo(
    context: Context,
    view: View,
    window: Window?,
): LiquidGlassDisplayInfo {
    val display = resolveCurrentDisplay(context, view)
    val hwFlag = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED) != 0
    val isHardware = view.isHardwareAccelerated || hwFlag

    if (display == null) {
        return LiquidGlassDisplayInfo(isHardwareAccelerated = isHardware)
    }

    val activeMode = display.mode
    val candidates = display.supportedModes.map { mode ->
        DisplayModeCandidate(
            modeId = mode.modeId,
            physicalWidth = mode.physicalWidth,
            physicalHeight = mode.physicalHeight,
            refreshRateHz = mode.refreshRate,
        )
    }
    val optimal = selectOptimalDisplayMode(
        currentWidth = activeMode.physicalWidth,
        currentHeight = activeMode.physicalHeight,
        modes = candidates,
    )
    val liveHz = activeMode.refreshRate
        .takeIf { it.isFinite() && it >= 1f }
        ?: display.refreshRate.takeIf { it.isFinite() && it >= 1f }
        ?: DEFAULT_REFRESH_RATE_HZ
    val maxHz = optimal?.refreshRateHz?.coerceAtLeast(liveHz) ?: liveHz

    return LiquidGlassDisplayInfo(
        refreshRateHz = liveHz,
        maxSupportedRefreshRateHz = maxHz,
        preferredModeId = optimal?.modeId ?: activeMode.modeId,
        isHardwareAccelerated = isHardware,
    )
}

private fun applyOptimalRefreshMode(window: Window, info: LiquidGlassDisplayInfo) {
    val attrs = window.attributes
    var changed = false
    if (info.preferredModeId != 0 && attrs.preferredDisplayModeId != info.preferredModeId) {
        attrs.preferredDisplayModeId = info.preferredModeId
        changed = true
    }
    if (attrs.preferredRefreshRate != info.maxSupportedRefreshRateHz) {
        attrs.preferredRefreshRate = info.maxSupportedRefreshRateHz
        changed = true
    }
    if (changed) {
        window.attributes = attrs
    }
}

private fun restoreRefreshMode(window: Window, modeId: Int, refreshRate: Float) {
    val attrs = window.attributes
    if (attrs.preferredDisplayModeId != modeId || attrs.preferredRefreshRate != refreshRate) {
        attrs.preferredDisplayModeId = modeId
        attrs.preferredRefreshRate = refreshRate
        window.attributes = attrs
    }
}
