/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dezzy.music.constants.AppInterfaceTheme
import com.dezzy.music.constants.LiquidGlassIntensity
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.roundToInt

val LocalAppInterfaceTheme = compositionLocalOf { AppInterfaceTheme.NORMAL }
val LocalLiquidGlassIntensity = compositionLocalOf { LiquidGlassIntensity.PURE }
val LocalLiquidGlassBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalLiquidGlassHazeState = compositionLocalOf<HazeState?> { null }
val LocalDisableBlur = compositionLocalOf { false }

@Composable
@ReadOnlyComposable
fun isLiquidGlassTheme(): Boolean = LocalAppInterfaceTheme.current == AppInterfaceTheme.LIQUID_GLASS

private const val BAKED_MESH_W = 144
private const val BAKED_MESH_H = 320

private fun isLowEndGlassDevice(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    if (am?.isLowRamDevice == true) return true
    return Runtime.getRuntime().availableProcessors() <= 4
}

private fun bakeAmbientMeshBitmap(
    baseColor: Color,
    primaryGlow: Color,
    tertiaryGlow: Color,
    isDark: Boolean,
    alphaScale: Float,
): ImageBitmap {
    val bmp = Bitmap.createBitmap(BAKED_MESH_W, BAKED_MESH_H, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    canvas.drawColor(baseColor.toArgb())

    val w = BAKED_MESH_W.toFloat()
    val h = BAKED_MESH_H.toFloat()
    val maxDim = maxOf(w, h)

    fun drawBloom(cx: Float, cy: Float, radius: Float, colors: IntArray, stops: FloatArray) {
        paint.shader = RadialGradient(cx, cy, radius, colors, stops, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius, paint)
    }

    drawBloom(
        cx = w * 0.18f,
        cy = h * 0.14f,
        radius = maxDim * 0.48f,
        colors = intArrayOf(
            primaryGlow.copy(alpha = (if (isDark) 0.30f else 0.34f) * alphaScale).toArgb(),
            Color(0xFF24A8FF).copy(alpha = (if (isDark) 0.14f else 0.18f) * alphaScale).toArgb(),
            Color.Transparent.toArgb(),
        ),
        stops = floatArrayOf(0f, 0.55f, 1f),
    )

    drawBloom(
        cx = w * 0.88f,
        cy = h * 0.28f,
        radius = maxDim * 0.44f,
        colors = intArrayOf(
            Color(0xFF4F7CFF).copy(alpha = (if (isDark) 0.26f else 0.28f) * alphaScale).toArgb(),
            Color.Transparent.toArgb(),
        ),
        stops = floatArrayOf(0f, 1f),
    )

    drawBloom(
        cx = w * 0.68f,
        cy = h * 0.78f,
        radius = maxDim * 0.50f,
        colors = intArrayOf(
            tertiaryGlow.copy(alpha = (if (isDark) 0.24f else 0.26f) * alphaScale).toArgb(),
            Color(0xFF28D68D).copy(alpha = (if (isDark) 0.12f else 0.16f) * alphaScale).toArgb(),
            Color.Transparent.toArgb(),
        ),
        stops = floatArrayOf(0f, 0.55f, 1f),
    )

    bmp.prepareToDraw()
    return bmp.asImageBitmap()
}

/**
 * Ambient luminous mesh backdrop placed behind NavHost screens when LiquidGlass is active.
 * Pre-baked once per theme palette into a tiny 144x320 GPU-filtered bitmap so Android 6 (API 23)
 * through Android 16+ renders it in a single zero-FBO draw pass without re-invalidating backdrops.
 */
@Composable
fun AmbientLiquidGlassBackground(
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val primaryGlow = colorScheme.primary
    val tertiaryGlow = colorScheme.tertiary

    val baseColor = when {
        pureBlack -> Color(0xFF030408)
        isDark -> Color(0xFF060911)
        else -> Color(0xFFE9EFF8)
    }
    val alphaScale = when {
        pureBlack -> 0.55f
        isDark -> 1f
        else -> 0.85f
    }

    val bakedMesh = remember(baseColor, primaryGlow, tertiaryGlow, isDark, alphaScale) {
        bakeAmbientMeshBitmap(
            baseColor = baseColor,
            primaryGlow = primaryGlow,
            tertiaryGlow = tertiaryGlow,
            isDark = isDark,
            alphaScale = alphaScale,
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawImage(
            image = bakedMesh,
            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/**
 * Resolves the adaptive surface tint & prismatic Fresnel border highlights for Apple iOS 26
 * Liquid Glass, calibrated for high center clarity (75–92%) and molded edge refraction.
 */
@Composable
fun rememberLiquidGlassPalette(
    prominent: Boolean = false,
    tintColor: Color = Color.Unspecified,
): LiquidGlassPalette {
    val colorScheme = MaterialTheme.colorScheme
    val intensity = LocalLiquidGlassIntensity.current
    val isDark = colorScheme.surface.luminance() < 0.5f

    val baseTint = when {
        tintColor != Color.Unspecified -> tintColor
        prominent -> colorScheme.primary
        else -> Color.White
    }

    // Ultra-clear center fill on dark; bright frosted milk on light so black text never muddies
    val topFillAlpha = when {
        prominent -> (0.14f + intensity.surfaceAlpha * 0.48f).coerceAtMost(0.42f)
        isDark -> (0.04f + intensity.surfaceAlpha * 0.26f).coerceAtMost(0.16f)
        else -> (0.58f + intensity.surfaceAlpha * 0.28f).coerceAtMost(0.84f)
    }
    val bottomFillAlpha = when {
        prominent -> (0.05f + intensity.surfaceAlpha * 0.24f).coerceAtMost(0.24f)
        isDark -> (0.015f + intensity.surfaceAlpha * 0.08f).coerceAtMost(0.06f)
        else -> (0.42f + intensity.surfaceAlpha * 0.26f).coerceAtMost(0.68f)
    }

    val rimTopAlpha = if (isDark) {
        (0.32f + intensity.rimAlpha * 0.72f).coerceAtMost(0.92f)
    } else {
        (0.76f + intensity.rimAlpha * 0.24f).coerceAtMost(0.98f)
    }
    val rimBottomAlpha = if (isDark) {
        (0.14f + intensity.rimAlpha * 0.36f).coerceAtMost(0.52f)
    } else {
        (0.48f + intensity.rimAlpha * 0.32f).coerceAtMost(0.84f)
    }
    val chromaAlpha = if (isDark) {
        (0.24f + intensity.rimAlpha * 0.72f).coerceAtMost(0.86f)
    } else {
        0.18f
    }

    val contentColor = when {
        prominent && tintColor == Color.Unspecified && !isDark -> Color(0xFF0A0F19)
        prominent && tintColor != Color.Unspecified -> Color.White
        isDark -> Color(0xFFF6F8FF)
        else -> Color(0xFF0B0E17)
    }

    // 135-degree prismatic Fresnel bevel matching Pin 1 & Pin 2 on dark, Pin 3 studio rim on light
    val borderBrush = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = rimTopAlpha),
                Color(0xFF68DEFF).copy(alpha = chromaAlpha),
                Color.White.copy(alpha = 0.07f),
                Color(0xFFFFC778).copy(alpha = chromaAlpha * 0.50f),
                Color(0xFF8BE2FF).copy(alpha = rimBottomAlpha),
            ),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = rimTopAlpha),
                Color.White.copy(alpha = 0.28f),
                Color(0xFFE2ECFF).copy(alpha = rimBottomAlpha),
            ),
        )
    }

    return LiquidGlassPalette(
        baseTint = baseTint,
        topFill = baseTint.copy(alpha = topFillAlpha),
        bottomFill = baseTint.copy(alpha = bottomFillAlpha),
        borderBrush = borderBrush,
        specularAlpha = if (isDark) (0.14f + intensity.rimAlpha * 0.36f) else (0.28f + intensity.rimAlpha * 0.42f),
        causticAlpha = if (isDark) (0.12f + intensity.rimAlpha * 0.30f) else 0.45f,
        contentColor = contentColor,
        isDark = isDark,
    )
}

data class LiquidGlassPalette(
    val baseTint: Color,
    val topFill: Color,
    val bottomFill: Color,
    val borderBrush: Brush,
    val specularAlpha: Float,
    val causticAlpha: Float,
    val contentColor: Color,
    val isDark: Boolean,
)

/**
 * Pure Apple iOS 26 Liquid Glass Optical Modifier (Pro v2).
 *
 * - Tier 1 (API 33+ with [Backdrop]): Real optical `lens` meniscus refraction with
 *   `chromaticAberration = true`, `vibrancy`, `blur`, prismatic Fresnel rim, and caustic shadow.
 * - Tier 2 (API 31-32 with [HazeState]): Background frosted blur via `Haze` + molded bevel rim.
 * - Tier 3 (API 26-30, dialogs, or blur disabled): Translucent molded crystal sheen (never flat gray).
 */
fun Modifier.liquidGlassSurface(
    shape: Shape,
    prominent: Boolean = false,
    tintColor: Color = Color.Unspecified,
    useBackdrop: Boolean = true,
    enableShadow: Boolean = true,
    refractionScale: Float = 1f,
    borderWidth: Dp = 1.05.dp,
    chromaticRim: Boolean = true,
): Modifier = composed {
    val context = LocalContext.current
    val intensity = LocalLiquidGlassIntensity.current
    val backdrop = LocalLiquidGlassBackdrop.current
    val hazeState = LocalLiquidGlassHazeState.current
    val disableBlur = LocalDisableBlur.current
    val palette = rememberLiquidGlassPalette(prominent = prominent, tintColor = tintColor)
    val lowEndDevice = remember(context) { isLowEndGlassDevice(context) }

    val canUseBackdrop = useBackdrop && backdrop != null && !disableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val canUseHaze = useBackdrop && !canUseBackdrop && hazeState != null && !disableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    when {
        canUseBackdrop -> {
            // Adaptive LOD: keep blur & refraction sharp at 60/120fps and reserve chromatic aberration for primary chrome.
            val blurFactor = if (lowEndDevice) 0.42f else 0.54f
            val blurDp = (intensity.blurDp * blurFactor * refractionScale).coerceIn(6f, 16f).dp
            val refractionHeightDp = (intensity.refractionDp * 1.05f * refractionScale).dp
            val refractionAmountDp = (intensity.refractionDp * 1.60f * refractionScale).dp
            val surfaceBrush = remember(palette.topFill, palette.bottomFill) {
                Brush.verticalGradient(listOf(palette.topFill, palette.bottomFill))
            }
            val innerSheenBrush = remember(palette.specularAlpha, palette.causticAlpha) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = palette.specularAlpha * 0.45f),
                        Color.Transparent,
                        Color(0xFF7AD8FF).copy(alpha = palette.causticAlpha * 0.22f),
                    ),
                )
            }
            val useChromatic = chromaticRim && prominent && !lowEndDevice

            this
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (!lowEndDevice || prominent) vibrancy()
                        blur(blurDp.toPx(), TileMode.Clamp)
                        lens(
                            refractionHeight = refractionHeightDp.toPx(),
                            refractionAmount = refractionAmountDp.toPx(),
                            depthEffect = true,
                            chromaticAberration = useChromatic,
                        )
                    },
                    highlight = {
                        Highlight.Default.copy(alpha = (intensity.rimAlpha + 0.28f).coerceAtMost(0.95f))
                    },
                    shadow = if (enableShadow && prominent && !lowEndDevice) {
                        { Shadow.Default.copy(alpha = if (palette.isDark) 0.30f else 0.16f) }
                    } else {
                        null
                    },
                    onDrawSurface = {
                        drawRect(brush = surfaceBrush)
                        drawRect(brush = innerSheenBrush)
                    },
                )
                .border(width = borderWidth, brush = palette.borderBrush, shape = shape)
        }

        canUseHaze -> {
            val fallbackBase = if (prominent) palette.baseTint else MaterialTheme.colorScheme.surfaceContainer
            val blurFactor = if (lowEndDevice) 0.50f else 0.68f
            this
                .clip(shape)
                .hazeEffect(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = fallbackBase.copy(alpha = 0.28f),
                        tint = HazeTint(palette.topFill),
                        blurRadius = (intensity.blurDp * blurFactor).coerceIn(6f, 18f).dp,
                        noiseFactor = if (lowEndDevice) 0f else 0.025f,
                        fallbackTint = HazeTint(fallbackBase.copy(alpha = 0.72f)),
                    ),
                )
                .drawMoldedSpecularOverlay(palette.specularAlpha, palette.causticAlpha, palette.isDark)
                .border(width = borderWidth, brush = palette.borderBrush, shape = shape)
        }

        else -> {
            // Fast zero-FBO crystal path for inline controls & Android 6-11 (API 23-30):
            // 0 CompositingStrategy.Offscreen, 0 RenderEffect, all shaders cached cleanly via drawWithCache.
            val fallbackTint = remember(
                prominent,
                palette.baseTint,
                palette.isDark,
                intensity.surfaceAlpha,
            ) {
                when {
                    prominent -> Brush.verticalGradient(
                        listOf(
                            palette.baseTint.copy(alpha = if (palette.isDark) 0.34f else 0.48f),
                            palette.baseTint.copy(alpha = if (palette.isDark) 0.18f else 0.26f),
                        ),
                    )
                    palette.isDark -> Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.13f + intensity.surfaceAlpha * 0.14f),
                            Color(0xFF141824).copy(alpha = 0.48f + intensity.surfaceAlpha * 0.22f),
                        ),
                    )
                    else -> Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.72f),
                            Color(0xFFDCE6F4).copy(alpha = 0.46f),
                        ),
                    )
                }
            }

            this
                .clip(shape)
                .background(brush = fallbackTint, shape = shape)
                .drawMoldedSpecularOverlay(palette.specularAlpha, palette.causticAlpha, palette.isDark)
                .border(width = borderWidth, brush = palette.borderBrush, shape = shape)
        }
    }
}

private fun Modifier.drawMoldedSpecularOverlay(
    specularAlpha: Float,
    causticAlpha: Float,
    isDark: Boolean,
): Modifier =
    drawWithCache {
        val specularBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = specularAlpha * 0.58f),
                Color.Transparent,
            ),
            startY = 0f,
            endY = size.height * 0.42f,
        )
        val causticColor = if (isDark) Color(0xFF7AD8FF) else Color.White
        val causticBrush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                causticColor.copy(alpha = causticAlpha * 0.32f),
            ),
            startY = size.height * 0.64f,
            endY = size.height,
        )
        onDrawBehind {
            drawRect(brush = specularBrush, topLeft = Offset.Zero, size = size)
            drawRect(brush = causticBrush, topLeft = Offset.Zero, size = size)
        }
    }

/**
 * Tactile spring squish for Liquid Glass interactive controls (Apple iOS 26 `.interactive()`).
 */
fun Modifier.liquidGlassPressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.93f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "liquidGlassPress",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
