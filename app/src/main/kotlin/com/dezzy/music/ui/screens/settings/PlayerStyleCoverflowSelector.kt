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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.constants.PlayerDesignStyle
import com.dezzy.music.ui.component.glass.DezzyButton
import com.dezzy.music.ui.theme.NothingBoneWhite
import com.dezzy.music.ui.theme.NothingCharcoal
import com.dezzy.music.ui.theme.NothingDotFontFamily
import com.dezzy.music.ui.theme.NothingDotRing
import com.dezzy.music.ui.theme.NothingVermilion
import com.dezzy.music.ui.theme.dezzyStyledSurface
import com.dezzy.music.ui.theme.isCustomStyledTheme
import com.dezzy.music.ui.theme.isNothingTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

private val PreviewOswaldFont = FontFamily(Font(R.font.oswald, weight = FontWeight.Bold))

internal data class PreviewTrackInfo(
    val title: String,
    val artist: String,
    val coverUrl: String?,
)

@Composable
internal fun rememberPreviewTrackInfo(): PreviewTrackInfo {
    val playerConnection = LocalPlayerConnection.current
    val liveMetadata = playerConnection?.mediaMetadata?.collectAsState()?.value
    return PreviewTrackInfo(
        title = liveMetadata?.title?.takeIf { it.isNotBlank() } ?: "Billie Jean",
        artist = liveMetadata?.artists
            ?.joinToString(", ") { it.name }
            ?.takeIf { it.isNotBlank() }
            ?: "Michael Jackson",
        coverUrl = liveMetadata?.thumbnailUrl,
    )
}

private data class PlayerStyleMeta(
    val gradientStart: Color,
    val gradientEnd: Color,
    val accent: Color,
    val isDarkStage: Boolean = true,
)

private fun metaForStyle(style: PlayerDesignStyle, darkSystem: Boolean): PlayerStyleMeta =
    when (style) {
        PlayerDesignStyle.V1 -> PlayerStyleMeta(Color(0xFF4338CA), Color(0xFF14122E), Color(0xFFA5B4FC))
        PlayerDesignStyle.V2 -> PlayerStyleMeta(Color(0xFF101828), Color(0xFF0A0F1A), Color(0xFF7DD3FC))
        PlayerDesignStyle.V3 -> if (darkSystem) {
            PlayerStyleMeta(Color(0xFF161616), Color(0xFF161616), Color(0xFFECE9E4), isDarkStage = true)
        } else {
            PlayerStyleMeta(Color(0xFFF6F3EE), Color(0xFFF6F3EE), Color(0xFF141414), isDarkStage = false)
        }
        PlayerDesignStyle.V4 -> PlayerStyleMeta(Color(0xFF581C87), Color(0xFF050507), Color(0xFFFFE9B8))
        PlayerDesignStyle.V5 -> PlayerStyleMeta(Color(0xFF3E2723), Color(0xFF1F120E), Color(0xFFFDBA74))
        PlayerDesignStyle.V6 -> PlayerStyleMeta(Color(0xFF0A241E), Color(0xFF050E0C), Color(0xFF5EEAD4))
        PlayerDesignStyle.V7 -> PlayerStyleMeta(Color(0xFFE9E7EE), Color(0xFFD8D5E0), Color(0xFF18181B), isDarkStage = false)
        PlayerDesignStyle.IPOD -> PlayerStyleMeta(Color(0xFFD5DCE4), Color(0xFF64748B), Color(0xFF1E293B), isDarkStage = false)
        PlayerDesignStyle.SPOTIFY -> PlayerStyleMeta(Color(0xFF2B2B2E), Color(0xFF121212), Color(0xFF1DB954))
        PlayerDesignStyle.CAR -> PlayerStyleMeta(Color(0xFF050505), Color(0xFF000000), Color(0xFFEF4444))
        PlayerDesignStyle.APPLE_MUSIC -> PlayerStyleMeta(Color(0xFF9F1239), Color(0xFF280510), Color(0xFFFF3B5C))
        PlayerDesignStyle.LIVE_MESH -> PlayerStyleMeta(Color(0xFFEFECE3), Color(0xFFE5E1D6), Color(0xFF141414), isDarkStage = false)
        PlayerDesignStyle.AURORA -> PlayerStyleMeta(Color(0xFF0D9488), Color(0xFF312E81), Color(0xFF5EEAD4))
    }

@Composable
internal fun playerDesignStyleLabel(style: PlayerDesignStyle): String =
    when (style) {
        PlayerDesignStyle.V1 -> stringResource(R.string.player_design_v1)
        PlayerDesignStyle.V2 -> stringResource(R.string.player_design_v2)
        PlayerDesignStyle.V3 -> stringResource(R.string.player_design_v3)
        PlayerDesignStyle.V4 -> stringResource(R.string.player_design_v4)
        PlayerDesignStyle.V5 -> stringResource(R.string.player_design_v5)
        PlayerDesignStyle.V6 -> stringResource(R.string.player_design_v6)
        PlayerDesignStyle.V7 -> "Deezer"
        PlayerDesignStyle.IPOD -> "iPod"
        PlayerDesignStyle.SPOTIFY -> "Spotify"
        PlayerDesignStyle.CAR -> "Car Mode"
        PlayerDesignStyle.APPLE_MUSIC -> stringResource(R.string.player_background_apple_music)
        PlayerDesignStyle.LIVE_MESH -> "Dezzy Style"
        PlayerDesignStyle.AURORA -> "Aurora"
    }

/**
 * Interactive 3D Coverflow player-style deck without bottom pill:
 * users glide sideways through visual previews rendered with their currently playing song
 * (or a Michael Jackson "Billie Jean" showcase when playback is idle), and an Apply button
 * appears whenever the centered card differs from the active player style.
 */
@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun PlayerStyleCoverflowSelector(
    selectedStyle: PlayerDesignStyle,
    onApplyStyle: (PlayerDesignStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val styles = PlayerDesignStyle.entries
    val currentAppliedIndex = styles.indexOf(selectedStyle).coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = currentAppliedIndex,
        pageCount = { styles.size },
    )
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density

    val track = rememberPreviewTrackInfo()
    val previewTitle = track.title
    val previewArtist = track.artist
    val previewCoverUrl = track.coverUrl

    // Sync pager if active preference changes externally
    LaunchedEffect(selectedStyle) {
        val target = styles.indexOf(selectedStyle)
        if (target >= 0 && pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    // Subtle haptic detent as each style snaps into center
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
    }

    val focusedStyle = styles[pagerState.currentPage.coerceIn(styles.indices)]
    val needsApply = focusedStyle != selectedStyle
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
        // Header row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.player_design_style),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "$previewTitle · $previewArtist",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${pagerState.currentPage + 1}/${styles.size}",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = if (isNothing) NothingDotFontFamily else MaterialTheme.typography.labelMedium.fontFamily,
                ),
                color = if (isNothing) NothingVermilion else MaterialTheme.colorScheme.primary,
            )
        }

        Spacer(Modifier.height(12.dp))

        // 3D Winged Coverflow Pager
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(256.dp),
            contentAlignment = Alignment.Center,
        ) {
            val cardWidth = 178.dp
            val sidePadding = ((maxWidth - cardWidth) / 2f).coerceAtLeast(16.dp)

            HorizontalPager(
                state = pagerState,
                pageSize = PageSize.Fixed(cardWidth),
                contentPadding = PaddingValues(horizontal = sidePadding),
                beyondViewportPageCount = 3,
                pageSpacing = (-28).dp,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = styles[page]
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                val absOff = abs(pageOffset)
                val clamped = absOff.coerceIn(0f, 2f)

                val cardScale = lerp(1f, 0.78f, (clamped / 1.6f).coerceIn(0f, 1f))
                val cardAlpha = lerp(1f, 0.62f, (clamped / 2f).coerceIn(0f, 1f))
                val cardRotY = (pageOffset * -24f).coerceIn(-36f, 36f)
                val shiftX = -pageOffset * 18f * density

                CoverflowPlayerStyleCard(
                    style = item,
                    styleLabel = playerDesignStyleLabel(item),
                    trackTitle = previewTitle,
                    trackArtist = previewArtist,
                    coverUrl = previewCoverUrl,
                    isActive = item == selectedStyle,
                    isCentered = page == pagerState.currentPage,
                    onClick = {
                        scope.launch {
                            pagerState.animateScrollToPage(page)
                        }
                    },
                    modifier = Modifier
                        .width(cardWidth)
                        .height(242.dp)
                        .zIndex(20f - clamped)
                        .graphicsLayer {
                            scaleX = cardScale
                            scaleY = cardScale
                            rotationY = cardRotY
                            translationX = shiftX
                            alpha = cardAlpha
                            cameraDistance = 14f * density
                        },
                )
            }
        }

        // Dynamic Apply CTA: visible only when centered card != saved style
        AnimatedVisibility(
            visible = needsApply,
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
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onApplyStyle(focusedStyle)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isNothing) NothingVermilion else MaterialTheme.colorScheme.primary,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${stringResource(R.string.player_style_apply)} · ${playerDesignStyleLabel(focusedStyle)}",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverflowPlayerStyleCard(
    style: PlayerDesignStyle,
    styleLabel: String,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    isActive: Boolean,
    isCentered: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkSystem = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val meta = metaForStyle(style, darkSystem)
    val cardShape = RoundedCornerShape(20.dp)
    val rimAlpha = if (isCentered) 0.56f else 0.28f
    val isNothing = isNothingTheme()

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(Brush.verticalGradient(listOf(meta.gradientStart, meta.gradientEnd)))
            .border(
                width = if (isCentered) 1.4.dp else 1.dp,
                color = if (isActive && isNothing) NothingVermilion else Color.White.copy(alpha = rimAlpha),
                shape = cardShape,
            )
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Visual Player Preview Stage (~72% height) faithful to each style's real layout
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                PlayerStylePreviewStage(
                    style = style,
                    meta = meta,
                    trackTitle = trackTitle,
                    trackArtist = trackArtist,
                    coverUrl = coverUrl,
                    isNothing = isNothing,
                    modifier = Modifier.fillMaxSize(),
                )

                if (isActive) {
                    Surface(
                        color = if (isNothing) NothingVermilion else Color.Black.copy(alpha = 0.56f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.player_style_in_use),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // Frosted footer strip
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xB3111014))
                    .border(
                        width = 0.6.dp,
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            ) {
                Text(
                    text = styleLabel,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = if (isNothing) NothingDotFontFamily else MaterialTheme.typography.titleSmall.fontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = NothingBoneWhite,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$trackTitle · $trackArtist",
                    fontSize = 10.5.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlayerStylePreviewStage(
    style: PlayerDesignStyle,
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    isNothing: Boolean,
    modifier: Modifier = Modifier,
) {
    when (style) {
        PlayerDesignStyle.V6 -> ExpressiveBentoMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.V4 -> CinematicPosterMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.V2 -> ModernGlassMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.V3 -> MinimalPaperMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.V5 -> LittleFillMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.IPOD -> IpodMiniPreview(trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.LIVE_MESH -> VinylTurntableMiniPreview(trackTitle, coverUrl, modifier)
        PlayerDesignStyle.AURORA -> AuroraMiniPreview(meta, trackTitle, trackArtist, coverUrl, isNothing, modifier)
        PlayerDesignStyle.SPOTIFY -> SpotifyMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.V7 -> DeezerMiniPreview(trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.CAR -> CarModeMiniPreview(meta, trackTitle, coverUrl, modifier)
        PlayerDesignStyle.APPLE_MUSIC -> AppleMusicMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
        PlayerDesignStyle.V1 -> ClassicMiniPreview(meta, trackTitle, trackArtist, coverUrl, modifier)
    }
}

@Composable
private fun MiniScrubber(activeColor: Color, trackColor: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(3.dp)
            .clip(CircleShape)
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.48f)
                .height(3.dp)
                .clip(CircleShape)
                .background(activeColor),
        )
    }
}

@Composable
private fun MiniTransportRow(
    iconTint: Color,
    playBg: Color,
    playIconTint: Color,
    playSize: Int = 22,
    cornerRadiusDp: Int = 50,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.skip_previous), null, tint = iconTint, modifier = Modifier.size(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(playSize.dp)
                .clip(if (cornerRadiusDp >= 50) CircleShape else RoundedCornerShape(cornerRadiusDp.dp))
                .background(playBg),
        ) {
            Icon(painterResource(R.drawable.play), null, tint = playIconTint, modifier = Modifier.size(12.dp))
        }
        Icon(painterResource(R.drawable.skip_next), null, tint = iconTint, modifier = Modifier.size(12.dp))
    }
}

/** V6 · Expresivo: Monolith Bento D (Cover + Spectrum + Codec tile + static Oswald + Tactile keys). */
@Composable
private fun ExpressiveBentoMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.padding(10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
        ) {
            PreviewTrackArtwork(
                coverUrl = coverUrl,
                circular = false,
                accent = meta.accent,
                cornerRadiusDp = 10,
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxSize(),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(meta.accent.copy(alpha = 0.14f))
                        .border(0.6.dp, meta.accent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        .padding(4.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        listOf(0.45f, 0.9f, 0.65f, 1f, 0.5f).forEach { h ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height((14 * h).dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(meta.accent),
                            )
                        }
                    }
                }
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(meta.accent.copy(alpha = 0.14f))
                        .border(0.6.dp, meta.accent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp),
                ) {
                    Text(
                        text = "OPUS · 160",
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                        color = meta.accent,
                        maxLines = 1,
                    )
                }
            }
        }
        Column {
            Text(
                text = trackTitle.uppercase(),
                fontFamily = PreviewOswaldFont,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 15.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.68f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MiniScrubber(meta.accent, Color.White.copy(alpha = 0.2f), Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color.White.copy(alpha = 0.10f)),
            ) { Icon(painterResource(R.drawable.skip_previous), null, tint = Color.White, modifier = Modifier.size(11.dp)) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(meta.accent),
            ) { Icon(painterResource(R.drawable.play), null, tint = Color(0xFF04241E), modifier = Modifier.size(12.dp)) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color.White.copy(alpha = 0.10f)),
            ) { Icon(painterResource(R.drawable.skip_next), null, tint = Color.White, modifier = Modifier.size(11.dp)) }
        }
    }
}

/** V4 · Cinemático: Portada edge-to-edge a sangre fundida en negro + créditos estilo póster. */
@Composable
private fun CinematicPosterMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        PreviewTrackArtwork(
            coverUrl = coverUrl,
            circular = false,
            accent = meta.accent,
            cornerRadiusDp = 0,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.15f),
                        0.45f to Color.Black.copy(alpha = 0.45f),
                        1.0f to Color.Black.copy(alpha = 0.94f),
                    ),
                ),
        )
        Column(
            verticalArrangement = Arrangement.Bottom,
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
        ) {
            Text(
                text = "${trackArtist.uppercase()} PRESENTA",
                fontFamily = PreviewOswaldFont,
                fontSize = 7.sp,
                letterSpacing = 1.2.sp,
                color = meta.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = trackTitle.uppercase(),
                fontFamily = PreviewOswaldFont,
                fontSize = 15.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            MiniScrubber(Color.White, Color.White.copy(alpha = 0.25f), Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MiniTransportRow(Color.White.copy(alpha = 0.85f), Color.White, Color.Black, playSize = 20)
            }
        }
    }
}

/** V2 · Moderno: Fondo oscuro + carátula centrada + panel de cristal flotante inferior. */
@Composable
private fun ModernGlassMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.padding(10.dp),
    ) {
        PreviewTrackArtwork(
            coverUrl = coverUrl,
            circular = false,
            accent = meta.accent,
            cornerRadiusDp = 12,
            modifier = Modifier
                .size(66.dp)
                .shadow(10.dp, RoundedCornerShape(12.dp)),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.13f))
                .border(0.7.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 7.dp),
        ) {
            Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            MiniScrubber(Color.White, Color.White.copy(alpha = 0.22f), Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            MiniTransportRow(Color.White.copy(alpha = 0.85f), Color.White, Color.Black, playSize = 20)
        }
    }
}

/** V3 · Mínimo: Papel plano crema/carbón sin degradado, barra fina y círculo fino. */
@Composable
private fun MinimalPaperMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    val ink = meta.accent
    val subInk = ink.copy(alpha = 0.58f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.padding(10.dp),
    ) {
        PreviewTrackArtwork(
            coverUrl = coverUrl,
            circular = false,
            accent = ink,
            cornerRadiusDp = 6,
            modifier = Modifier.size(68.dp),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trackArtist, fontSize = 8.sp, color = subInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MiniScrubber(ink, ink.copy(alpha = 0.18f), Modifier.fillMaxWidth(0.85f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.skip_previous), null, tint = subInk, modifier = Modifier.size(11.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .border(1.2.dp, ink, CircleShape),
            ) {
                Icon(painterResource(R.drawable.play), null, tint = ink, modifier = Modifier.size(11.dp))
            }
            Icon(painterResource(R.drawable.skip_next), null, tint = subInk, modifier = Modifier.size(11.dp))
        }
    }
}

/** V5 · Pequeño: Relleno vertical de progreso sobre la pantalla + controles centrados. */
@Composable
private fun LittleFillMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .background(meta.accent.copy(alpha = 0.24f)),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
        ) {
            PreviewTrackArtwork(coverUrl, circular = false, accent = meta.accent, cornerRadiusDp = 12, modifier = Modifier.size(72.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MiniTransportRow(Color.White.copy(alpha = 0.85f), meta.accent, Color(0xFF1F120E), playSize = 22)
        }
    }
}

/** IPOD · Pantalla LCD superior + Click Wheel clásica inferior. */
@Composable
private fun IpodMiniPreview(
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .height(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0E131B))
                .border(1.dp, Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                .padding(5.dp),
        ) {
            Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PreviewTrackArtwork(coverUrl, circular = false, accent = Color(0xFF38BDF8), cornerRadiusDp = 4, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(trackTitle, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                MiniScrubber(Color(0xFF38BDF8), Color.White.copy(alpha = 0.2f), Modifier.fillMaxWidth())
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(66.dp)
                .clip(CircleShape)
                .background(Color(0xFFF3F4F6))
                .border(1.dp, Color(0xFF94A3B8), CircleShape),
        ) {
            Text("MENU", fontSize = 6.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), modifier = Modifier.align(Alignment.TopCenter).padding(top = 5.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFCBD5E1)),
            )
        }
    }
}

/** LIVE_MESH · Dezzy Style: Tornamesa de vinilo con disco surcado y brazo fonocaptor. */
@Composable
private fun VinylTurntableMiniPreview(
    trackTitle: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.padding(10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFFF8F6EF))
                .border(0.8.dp, Color(0xFFD6D2C4), RoundedCornerShape(14.dp)),
        ) {
            // Black vinyl record with center label art
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF151515))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            ) {
                PreviewTrackArtwork(coverUrl, circular = true, accent = Color(0xFFF0A422), modifier = Modifier.size(34.dp))
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF8F6EF)),
                )
            }
            // Tonearm diagonal across top-right
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(color = Color(0xFF8C8A82), radius = 4.dp.toPx(), center = Offset(size.width * 0.84f, size.height * 0.18f))
                drawLine(
                    color = Color(0xFF555555),
                    start = Offset(size.width * 0.84f, size.height * 0.18f),
                    end = Offset(size.width * 0.64f, size.height * 0.56f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        Text(trackTitle, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF141414), maxLines = 1, overflow = TextOverflow.Ellipsis)
        MiniTransportRow(Color(0xFF333333), Color(0xFF141414), Color(0xFFEFECE3), playSize = 22)
    }
}

/** AURORA · Orbes duales turquesa/índigo + carátula circular con halo y píldora Conectar. */
@Composable
private fun AuroraMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    isNothing: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.padding(10.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isNothing) {
                NothingDotRing(isPlaying = false, ringCount = 3, modifier = Modifier.size(92.dp))
            }
            PreviewTrackArtwork(
                coverUrl = coverUrl,
                circular = true,
                accent = meta.accent,
                modifier = Modifier
                    .size(76.dp)
                    .border(1.5.dp, meta.accent.copy(alpha = 0.7f), CircleShape),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.74f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MiniScrubber(meta.accent, Color.White.copy(alpha = 0.25f), Modifier.fillMaxWidth(0.85f))
        MiniTransportRow(Color.White.copy(alpha = 0.85f), Color.White, Color.Black, playSize = 22)
    }
}

/** SPOTIFY · Fondo oscuro carbón + título alineado a la izquierda + verde #1DB954 + tarjeta de Letras. */
@Composable
private fun SpotifyMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.padding(10.dp),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PreviewTrackArtwork(coverUrl, circular = false, accent = meta.accent, cornerRadiusDp = 6, modifier = Modifier.size(66.dp))
        }
        Column(Modifier.fillMaxWidth()) {
            Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MiniScrubber(Color.White, Color.White.copy(alpha = 0.22f), Modifier.fillMaxWidth())
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(painterResource(R.drawable.shuffle), null, tint = meta.accent, modifier = Modifier.size(11.dp))
            MiniTransportRow(Color.White, Color.White, Color.Black, playSize = 22)
            Icon(painterResource(R.drawable.repeat), null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(11.dp))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF1F1F1F))
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("Letras", fontSize = 7.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

/** V7 · Deezer: Superficie piedra clara #E9E7EE + controles blancos y tinta oscura. */
@Composable
private fun DeezerMiniPreview(
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.padding(10.dp),
    ) {
        PreviewTrackArtwork(coverUrl, circular = false, accent = Color(0xFFA238FF), cornerRadiusDp = 8, modifier = Modifier.size(72.dp))
        Column(Modifier.fillMaxWidth()) {
            Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF18181B), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trackArtist, fontSize = 8.sp, color = Color(0xFF52525B), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MiniScrubber(Color(0xFF18181B), Color.Black.copy(alpha = 0.14f), Modifier.fillMaxWidth())
        MiniTransportRow(Color(0xFF18181B), Color.White, Color(0xFF18181B), playSize = 24)
    }
}

/** CAR · Modo conducción OLED negro + botones gigantes de alto contraste. */
@Composable
private fun CarModeMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.padding(10.dp),
    ) {
        PreviewTrackArtwork(coverUrl, circular = false, accent = meta.accent, cornerRadiusDp = 14, modifier = Modifier.size(64.dp))
        Text(trackTitle, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.15f)),
            ) { Icon(painterResource(R.drawable.skip_previous), null, tint = Color.White, modifier = Modifier.size(14.dp)) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(meta.accent),
            ) { Icon(painterResource(R.drawable.play), null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.15f)),
            ) { Icon(painterResource(R.drawable.skip_next), null, tint = Color.White, modifier = Modifier.size(14.dp)) }
        }
    }
}

/** APPLE_MUSIC · Malla carmesí + carátula flotante + favorito rosa #FF3B5C. */
@Composable
private fun AppleMusicMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.padding(10.dp),
    ) {
        PreviewTrackArtwork(
            coverUrl,
            circular = false,
            accent = meta.accent,
            cornerRadiusDp = 10,
            modifier = Modifier
                .size(76.dp)
                .shadow(12.dp, RoundedCornerShape(10.dp)),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.weight(1f)) {
                Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.favorite), null, tint = Color(0xFFFF3B5C), modifier = Modifier.size(11.dp))
        }
        MiniScrubber(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.25f), Modifier.fillMaxWidth())
        MiniTransportRow(Color.White, Color.White.copy(alpha = 0.18f), Color.White, playSize = 24)
    }
}

/** V1 · Clásico: Degradado vivo + portada redondeada + controles M3. */
@Composable
private fun ClassicMiniPreview(
    meta: PlayerStyleMeta,
    trackTitle: String,
    trackArtist: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.padding(10.dp),
    ) {
        PreviewTrackArtwork(coverUrl, circular = false, accent = meta.accent, cornerRadiusDp = 12, modifier = Modifier.size(76.dp))
        Column(Modifier.fillMaxWidth()) {
            Text(trackTitle, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trackArtist, fontSize = 8.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MiniScrubber(meta.accent, Color.White.copy(alpha = 0.22f), Modifier.fillMaxWidth())
        MiniTransportRow(Color.White.copy(alpha = 0.85f), Color.White, Color.Black, playSize = 22, cornerRadiusDp = 8)
    }
}

@Composable
internal fun PreviewTrackArtwork(
    coverUrl: String?,
    circular: Boolean,
    accent: Color,
    cornerRadiusDp: Int = 14,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = if (circular) CircleShape else RoundedCornerShape(cornerRadiusDp.dp)

    if (!coverUrl.isNullOrBlank()) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(coverUrl)
                .allowHardware(false)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .clip(shape)
                .border(0.8.dp, Color.White.copy(alpha = 0.3f), shape),
        )
    } else {
        // Michael Jackson "Billie Jean" Thriller-era iconic fedora & spotlight fallback art
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .clip(shape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            Color(0xFF3A1E08),
                            Color(0xFF150A04),
                            Color(0xFF070709),
                        ),
                    ),
                )
                .border(1.dp, Color(0x66FACC15), shape),
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                val w = size.width
                val h = size.height
                // Golden stage spotlight halo
                drawCircle(
                    color = Color(0x38FACC15),
                    radius = w * 0.42f,
                    center = Offset(w * 0.5f, h * 0.46f),
                )
                drawCircle(
                    color = accent.copy(alpha = 0.35f),
                    radius = w * 0.42f,
                    center = Offset(w * 0.5f, h * 0.46f),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                // Iconic MJ angled fedora silhouette
                val crown = Path().apply {
                    moveTo(w * 0.24f, h * 0.50f)
                    lineTo(w * 0.34f, h * 0.24f)
                    lineTo(w * 0.52f, h * 0.28f)
                    lineTo(w * 0.68f, h * 0.24f)
                    lineTo(w * 0.76f, h * 0.50f)
                    close()
                }
                drawPath(crown, color = Color(0xFFF4F4F0))
                // Wide slanted hat brim
                drawRoundRect(
                    color = Color(0xFFFACC15),
                    topLeft = Offset(w * 0.10f, h * 0.48f),
                    size = Size(w * 0.80f, h * 0.08f),
                    cornerRadius = CornerRadius(h * 0.04f, h * 0.04f),
                )
                // Subtle sequin glove / spotlight glint below
                drawCircle(color = Color(0xFFF4F4F0), radius = 2.5.dp.toPx(), center = Offset(w * 0.32f, h * 0.74f))
                drawCircle(color = Color(0xFFFACC15), radius = 2.dp.toPx(), center = Offset(w * 0.50f, h * 0.70f))
                drawCircle(color = Color(0xFFF4F4F0), radius = 2.5.dp.toPx(), center = Offset(w * 0.68f, h * 0.74f))
            }
        }
    }
}
