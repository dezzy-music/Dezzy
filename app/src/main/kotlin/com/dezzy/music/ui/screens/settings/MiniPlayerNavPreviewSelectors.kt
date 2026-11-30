/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.screens.settings

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.dezzy.music.R
import com.dezzy.music.constants.MiniPlayerStyle
import com.dezzy.music.ui.component.glass.DezzyButton
import com.dezzy.music.ui.theme.NothingBoneWhite
import com.dezzy.music.ui.theme.NothingCharcoal
import com.dezzy.music.ui.theme.NothingDotFontFamily
import com.dezzy.music.ui.theme.NothingOledBlack
import com.dezzy.music.ui.theme.NothingVermilion
import com.dezzy.music.ui.theme.dezzyStyledSurface
import com.dezzy.music.ui.theme.isCustomStyledTheme
import com.dezzy.music.ui.theme.isLiquidGlassTheme
import com.dezzy.music.ui.theme.isNothingTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

internal enum class MiniPlayerPreset(
    val label: String,
    val subtitle: String,
    val useNewDesign: Boolean,
    val style: MiniPlayerStyle,
    val bgStyle: String,
) {
    PILL_DEFAULT("Cápsula", "Píldora flotante moderna", true, MiniPlayerStyle.PILL, "DEFAULT"),
    CARD_DEFAULT("Tarjeta", "Elevada con color dinámico", true, MiniPlayerStyle.CARD, "DEFAULT"),
    GLASS_BLUR("Cristal Blur", "Efecto esmerilado con borde", true, MiniPlayerStyle.GLASS, "BLUR"),
    GRADIENT("Gradiente", "Degradado de la carátula", true, MiniPlayerStyle.CARD, "GRADIENT"),
    GLOW("Glow Animado", "Halo luminoso dinámico", true, MiniPlayerStyle.GLOW_ANIMATED, "GLOW_ANIMATED"),
    DEZZY_MESH("Dezzy Style", "Malla viva saturada", true, MiniPlayerStyle.GLASS, "LIVE_MESH"),
    COMPACT("Compacto", "Mínimo: portada y pausa", true, MiniPlayerStyle.COMPACT, "DEFAULT"),
    CLASSIC("Clásico", "Barra inferior acoplada", false, MiniPlayerStyle.PILL, "DEFAULT"),
}

private fun resolvePreset(
    useNewDesign: Boolean,
    style: MiniPlayerStyle,
    bgStyle: String,
): MiniPlayerPreset {
    if (!useNewDesign) return MiniPlayerPreset.CLASSIC
    return when {
        bgStyle == "BLUR" -> MiniPlayerPreset.GLASS_BLUR
        bgStyle == "GRADIENT" -> MiniPlayerPreset.GRADIENT
        bgStyle == "GLOW_ANIMATED" -> MiniPlayerPreset.GLOW
        bgStyle == "LIVE_MESH" -> MiniPlayerPreset.DEZZY_MESH
        style == MiniPlayerStyle.COMPACT -> MiniPlayerPreset.COMPACT
        style == MiniPlayerStyle.GLOW_ANIMATED -> MiniPlayerPreset.GLOW
        style == MiniPlayerStyle.GLASS -> MiniPlayerPreset.GLASS_BLUR
        style == MiniPlayerStyle.CARD -> MiniPlayerPreset.CARD_DEFAULT
        else -> MiniPlayerPreset.PILL_DEFAULT
    }
}

/**
 * Selector visual realista para el estilo y fondo del Mini Reproductor.
 */
@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun MiniPlayerStylePreviewSelector(
    useNewDesign: Boolean,
    miniPlayerStyle: MiniPlayerStyle,
    bgStyle: String,
    dynamicColor: Boolean,
    onApplyPreset: (useNewDesign: Boolean, style: MiniPlayerStyle, bgStyle: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val presets = MiniPlayerPreset.entries
    val activePreset = resolvePreset(useNewDesign, miniPlayerStyle, bgStyle)
    val initialIndex = presets.indexOf(activePreset).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { presets.size })
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val track = rememberPreviewTrackInfo()

    LaunchedEffect(activePreset) {
        val target = presets.indexOf(activePreset)
        if (target >= 0 && pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }

    val focusedPreset = presets[pagerState.currentPage.coerceIn(presets.indices)]
    val needsApply = focusedPreset != activePreset
    val isNothing = isNothingTheme()
    val isStyled = isCustomStyledTheme()
    val outerShape = RoundedCornerShape(24.dp)
    val outerBg = when {
        isNothing -> NothingCharcoal
        isStyled -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(outerShape)
            .background(outerBg)
            .then(
                if (isStyled) {
                    Modifier.dezzyStyledSurface(
                        shape = outerShape,
                        prominent = false,
                        useBackdrop = false,
                        enableShadow = false,
                    )
                } else {
                    Modifier
                },
            )
            .padding(vertical = 14.dp),
    ) {
        SelectorHeaderRow(
            title = "Estilo del mini reproductor",
            subtitle = "${track.title} · ${track.artist}",
            counterText = "${pagerState.currentPage + 1}/${presets.size}",
            isNothing = isNothing,
        )

        Spacer(Modifier.height(12.dp))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp),
            contentAlignment = Alignment.Center,
        ) {
            val cardWidth = (maxWidth * 0.78f).coerceIn(220.dp, 286.dp)
            val sidePadding = ((maxWidth - cardWidth) / 2f).coerceAtLeast(16.dp)

            HorizontalPager(
                state = pagerState,
                pageSize = PageSize.Fixed(cardWidth),
                contentPadding = PaddingValues(horizontal = sidePadding),
                beyondViewportPageCount = 2,
                pageSpacing = (-12).dp,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = presets[page]
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                val absOff = abs(pageOffset).coerceIn(0f, 2f)
                val cardScale = lerp(1f, 0.88f, absOff.coerceIn(0f, 1f))
                val cardAlpha = lerp(1f, 0.58f, absOff.coerceIn(0f, 1f))

                MiniPlayerPreviewCard(
                    preset = item,
                    track = track,
                    dynamicColor = dynamicColor,
                    isActive = item == activePreset,
                    isCentered = page == pagerState.currentPage,
                    onClick = { scope.launch { pagerState.animateScrollToPage(page) } },
                    modifier = Modifier
                        .width(cardWidth)
                        .height(154.dp)
                        .zIndex(10f - absOff)
                        .graphicsLayer {
                            scaleX = cardScale
                            scaleY = cardScale
                            alpha = cardAlpha
                            cameraDistance = 12f * density
                        },
                )
            }
        }

        AnimatedApplyBar(
            visible = needsApply,
            label = "${stringResource(R.string.player_style_apply)} · ${focusedPreset.label}",
            isNothing = isNothing,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onApplyPreset(focusedPreset.useNewDesign, focusedPreset.style, focusedPreset.bgStyle)
            },
        )
    }
}

@Composable
private fun MiniPlayerPreviewCard(
    preset: MiniPlayerPreset,
    track: PreviewTrackInfo,
    dynamicColor: Boolean,
    isActive: Boolean,
    isCentered: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isNothing = isNothingTheme()
    val isGlass = isLiquidGlassTheme()
    val cardShape = RoundedCornerShape(18.dp)

    val stageBg = when {
        isNothing -> if (isDark) NothingOledBlack else Color(0xFFF1F1ED)
        isGlass -> if (isDark) Color(0xFF0A111D) else Color(0xFFE7EEF9)
        isDark -> Color(0xFF14151A)
        else -> Color(0xFFF3F4F8)
    }
    val fakeListBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
    val rimColor = when {
        isActive && isNothing -> NothingVermilion
        isActive -> MaterialTheme.colorScheme.primary
        isCentered -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(stageBg)
            .border(if (isCentered) 1.4.dp else 1.dp, rimColor, cardShape)
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Mockup screen area behind MiniPlayer
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                // Subtle list rows behind so user sees translucency & floating distance
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(8.dp)).background(fakeListBg))
                        Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(8.dp)).background(fakeListBg))
                    }
                    Box(Modifier.fillMaxWidth(0.68f).height(12.dp).clip(CircleShape).background(fakeListBg))
                }

                if (isActive) {
                    ActiveBadgePill(isNothing = isNothing, modifier = Modifier.align(Alignment.TopEnd))
                }

                // Actual MiniPlayer miniature
                Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    MiniPlayerMiniatureBar(
                        preset = preset,
                        track = track,
                        dynamicColor = dynamicColor,
                        isDark = isDark,
                        isNothing = isNothing,
                        isGlass = isGlass,
                    )
                }
            }

            // Footer label strip
            PreviewCardFooter(
                title = preset.label,
                subtitle = preset.subtitle,
                isNothing = isNothing,
            )
        }
    }
}

@Composable
private fun MiniPlayerMiniatureBar(
    preset: MiniPlayerPreset,
    track: PreviewTrackInfo,
    dynamicColor: Boolean,
    isDark: Boolean,
    isNothing: Boolean,
    isGlass: Boolean,
) {
    if (!preset.useNewDesign) {
        // Legacy docked bar
        val bg = if (isDark) Color(0xFF1D1E24) else Color.White
        val ink = if (isDark) Color.White else Color(0xFF141414)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(bg)
                .border(0.6.dp, ink.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                PreviewTrackArtwork(track.coverUrl, circular = false, accent = Color(0xFF6366F1), cornerRadiusDp = 6, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, fontSize = 8.sp, color = ink.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(painterResource(R.drawable.pause), null, tint = ink, modifier = Modifier.size(16.dp))
            }
            Box(Modifier.fillMaxWidth(0.45f).height(2.dp).background(MaterialTheme.colorScheme.primary))
        }
        return
    }

    val shapeCorner = when (preset.style) {
        MiniPlayerStyle.PILL -> 24.dp
        MiniPlayerStyle.CARD -> 14.dp
        MiniPlayerStyle.GLASS, MiniPlayerStyle.GLOW_ANIMATED -> 18.dp
        MiniPlayerStyle.COMPACT -> 12.dp
    }
    val barShape = RoundedCornerShape(shapeCorner)

    val barBrush = when {
        isNothing -> Brush.horizontalGradient(listOf(if (isDark) Color(0xFF1A1B20) else Color.White, if (isDark) Color(0xFF141519) else Color(0xFFF6F6F2)))
        isGlass -> Brush.verticalGradient(listOf(if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.85f), if (isDark) Color(0xFF161E2E).copy(alpha = 0.72f) else Color(0xFFE3ECFA).copy(alpha = 0.78f)))
        preset == MiniPlayerPreset.GRADIENT -> Brush.horizontalGradient(listOf(Color(0xFF4C1D95), Color(0xFF0F766E)))
        preset == MiniPlayerPreset.GLOW -> Brush.radialGradient(listOf(Color(0xFF0EA5E9).copy(alpha = 0.72f), Color(0xFF7C3AED).copy(alpha = 0.65f), Color(0xFF0B0F19)))
        preset == MiniPlayerPreset.DEZZY_MESH -> Brush.linearGradient(listOf(Color(0xFFBE123C), Color(0xFF7C2D12), Color(0xFF1E1B4B)))
        preset == MiniPlayerPreset.GLASS_BLUR -> Brush.verticalGradient(listOf(Color.White.copy(alpha = if (isDark) 0.18f else 0.72f), Color(0xFF1F2937).copy(alpha = if (isDark) 0.55f else 0.18f)))
        preset == MiniPlayerPreset.COMPACT -> Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
        dynamicColor -> Brush.horizontalGradient(listOf(Color(0xFF283593), Color(0xFF1E293B)))
        else -> Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.surfaceContainer))
    }

    val forceLightInk = preset == MiniPlayerPreset.GRADIENT ||
        preset == MiniPlayerPreset.GLOW ||
        preset == MiniPlayerPreset.DEZZY_MESH ||
        (dynamicColor && !isGlass && !isNothing && preset != MiniPlayerPreset.COMPACT)
    val contentInk = when {
        forceLightInk -> Color.White
        isDark -> Color.White
        else -> Color(0xFF111111)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (preset == MiniPlayerPreset.CARD_DEFAULT) Modifier.shadow(4.dp, barShape) else Modifier)
            .clip(barShape)
            .background(barBrush)
            .border(0.75.dp, Color.White.copy(alpha = if (isDark || forceLightInk) 0.24f else 0.55f), barShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        // Circular art with subtle progress arc
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(30.dp)) {
            PreviewTrackArtwork(track.coverUrl, circular = true, accent = Color(0xFF38BDF8), modifier = Modifier.size(25.dp))
            Canvas(Modifier.fillMaxSize()) {
                drawArc(
                    color = contentInk.copy(alpha = 0.85f),
                    startAngle = -90f,
                    sweepAngle = 195f,
                    useCenter = false,
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }
        }
        Spacer(Modifier.width(7.dp))
        if (preset != MiniPlayerPreset.COMPACT) {
            Column(Modifier.weight(1f)) {
                Text(track.title, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = contentInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, fontSize = 8.sp, color = contentInk.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.skip_previous), null, tint = contentInk.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isNothing) NothingVermilion else contentInk),
                ) {
                    Icon(
                        painterResource(R.drawable.pause),
                        null,
                        tint = if (isNothing) Color.White else if (contentInk == Color.White) Color.Black else Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
                Icon(painterResource(R.drawable.skip_next), null, tint = contentInk.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
            }
        } else {
            Spacer(Modifier.weight(1f))
            Icon(painterResource(R.drawable.pause), null, tint = contentInk, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Icon(painterResource(R.drawable.favorite), null, tint = Color(0xFFEF4444), modifier = Modifier.size(14.dp))
        }
    }
}

/**
 * Selector visual realista para la Barra de Navegación (Estándar vs Compacto Slim),
 * reflejando si el usuario usa barra acoplada (Normal) o píldora flotante (Liquid Glass / Nothing OS).
 */
@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun NavBarStylePreviewSelector(
    slimNav: Boolean,
    onSlimNavChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(false, true)
    val initialIndex = if (slimNav) 1 else 0
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { options.size })
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density

    LaunchedEffect(slimNav) {
        val target = if (slimNav) 1 else 0
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }

    val focusedSlim = options[pagerState.currentPage.coerceIn(options.indices)]
    val needsApply = focusedSlim != slimNav
    val isNothing = isNothingTheme()
    val isStyled = isCustomStyledTheme()
    val outerShape = RoundedCornerShape(24.dp)
    val outerBg = when {
        isNothing -> NothingCharcoal
        isStyled -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(outerShape)
            .background(outerBg)
            .then(
                if (isStyled) {
                    Modifier.dezzyStyledSurface(
                        shape = outerShape,
                        prominent = false,
                        useBackdrop = false,
                        enableShadow = false,
                    )
                } else {
                    Modifier
                },
            )
            .padding(vertical = 14.dp),
    ) {
        SelectorHeaderRow(
            title = stringResource(R.string.slim_navbar),
            subtitle = if (slimNav) "Compacta (solo iconos)" else "Estándar (iconos y etiquetas)",
            counterText = "${pagerState.currentPage + 1}/2",
            isNothing = isNothing,
        )

        Spacer(Modifier.height(12.dp))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
            contentAlignment = Alignment.Center,
        ) {
            val cardWidth = (maxWidth * 0.78f).coerceIn(220.dp, 286.dp)
            val sidePadding = ((maxWidth - cardWidth) / 2f).coerceAtLeast(16.dp)

            HorizontalPager(
                state = pagerState,
                pageSize = PageSize.Fixed(cardWidth),
                contentPadding = PaddingValues(horizontal = sidePadding),
                pageSpacing = (-10).dp,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val optionSlim = options[page]
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                val absOff = abs(pageOffset).coerceIn(0f, 1.5f)
                val cardScale = lerp(1f, 0.90f, absOff.coerceIn(0f, 1f))
                val cardAlpha = lerp(1f, 0.60f, absOff.coerceIn(0f, 1f))

                NavBarPreviewCard(
                    isSlim = optionSlim,
                    isActive = optionSlim == slimNav,
                    isCentered = page == pagerState.currentPage,
                    onClick = { scope.launch { pagerState.animateScrollToPage(page) } },
                    modifier = Modifier
                        .width(cardWidth)
                        .height(140.dp)
                        .zIndex(10f - absOff)
                        .graphicsLayer {
                            scaleX = cardScale
                            scaleY = cardScale
                            alpha = cardAlpha
                            cameraDistance = 12f * density
                        },
                )
            }
        }

        AnimatedApplyBar(
            visible = needsApply,
            label = if (focusedSlim) "${stringResource(R.string.player_style_apply)} · Compacta" else "${stringResource(R.string.player_style_apply)} · Estándar",
            isNothing = isNothing,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onSlimNavChange(focusedSlim)
            },
        )
    }
}

@Composable
private fun NavBarPreviewCard(
    isSlim: Boolean,
    isActive: Boolean,
    isCentered: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isNothing = isNothingTheme()
    val isGlass = isLiquidGlassTheme()
    val floating = isNothing || isGlass
    val cardShape = RoundedCornerShape(18.dp)

    val stageBg = when {
        isNothing -> if (isDark) NothingOledBlack else Color(0xFFF1F1ED)
        isGlass -> if (isDark) Color(0xFF0A111D) else Color(0xFFE7EEF9)
        isDark -> Color(0xFF14151A)
        else -> Color(0xFFF3F4F8)
    }
    val rimColor = when {
        isActive && isNothing -> NothingVermilion
        isActive -> MaterialTheme.colorScheme.primary
        isCentered -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }

    val navItems = listOf(
        R.drawable.home_filled to "Inicio",
        R.drawable.library_outlined to "Biblioteca",
        R.drawable.group to "Salas",
    )

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(stageBg)
            .border(if (isCentered) 1.4.dp else 1.dp, rimColor, cardShape)
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (floating) 10.dp else 0.dp, vertical = if (floating) 8.dp else 0.dp),
            ) {
                if (isActive) {
                    ActiveBadgePill(
                        isNothing = isNothing,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (floating) 0.dp else 8.dp),
                    )
                }

                // Miniature NavBar docked (Normal) or floating pill + search FAB (LiquidGlass / Nothing)
                val barInk = if (isDark) Color.White else Color(0xFF141414)
                val pillBg = when {
                    isNothing -> if (isDark) Color(0xFF1C1D22) else Color.White
                    isGlass -> if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.82f)
                    isDark -> Color(0xFF1E2028)
                    else -> Color.White
                }
                val activeIndicator = when {
                    isNothing -> NothingVermilion
                    isGlass -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    else -> MaterialTheme.colorScheme.secondaryContainer
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .height(if (isSlim) 34.dp else 44.dp)
                            .clip(if (floating) CircleShape else RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                            .background(pillBg)
                            .border(
                                width = if (floating) 0.8.dp else 0.dp,
                                color = if (floating) Color.White.copy(alpha = if (isDark) 0.25f else 0.65f) else Color.Transparent,
                                shape = if (floating) CircleShape else RoundedCornerShape(0.dp),
                            )
                            .padding(horizontal = 6.dp),
                    ) {
                        navItems.forEachIndexed { idx, (iconRes, text) ->
                            val selected = idx == 0
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) activeIndicator else Color.Transparent)
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            ) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = null,
                                    tint = if (selected && isNothing) Color.White else barInk.copy(alpha = if (selected) 1f else 0.65f),
                                    modifier = Modifier.size(14.dp),
                                )
                                if (!isSlim) {
                                    Text(
                                        text = text,
                                        fontSize = 7.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected && isNothing) Color.White else barInk.copy(alpha = if (selected) 1f else 0.72f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    if (floating) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(if (isSlim) 34.dp else 44.dp)
                                .clip(CircleShape)
                                .background(pillBg)
                                .border(0.8.dp, Color.White.copy(alpha = if (isDark) 0.25f else 0.65f), CircleShape),
                        ) {
                            Icon(painterResource(R.drawable.search), null, tint = barInk, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            PreviewCardFooter(
                title = if (isSlim) "Compacta (Slim)" else "Estándar",
                subtitle = if (isSlim) "Solo iconos · barra delgada" else "Iconos + nombres de sección",
                isNothing = isNothing,
            )
        }
    }
}

@Composable
private fun SelectorHeaderRow(
    title: String,
    subtitle: String,
    counterText: String,
    isNothing: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = counterText,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = if (isNothing) NothingDotFontFamily else MaterialTheme.typography.labelMedium.fontFamily,
            ),
            color = if (isNothing) NothingVermilion else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun AnimatedApplyBar(
    visible: Boolean,
    label: String,
    isNothing: Boolean,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp),
        ) {
            DezzyButton(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isNothing) NothingVermilion else MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Icon(painterResource(R.drawable.check), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ActiveBadgePill(isNothing: Boolean, modifier: Modifier = Modifier) {
    Surface(
        color = if (isNothing) NothingVermilion else Color.Black.copy(alpha = 0.58f),
        shape = CircleShape,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.player_style_in_use),
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PreviewCardFooter(
    title: String,
    subtitle: String,
    isNothing: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xB3111014))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = if (isNothing) NothingDotFontFamily else MaterialTheme.typography.titleSmall.fontFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = NothingBoneWhite,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            fontSize = 10.sp,
            color = Color.White.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
