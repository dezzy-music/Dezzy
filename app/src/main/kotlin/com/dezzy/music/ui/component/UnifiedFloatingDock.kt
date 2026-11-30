/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.dezzy.music.ui.component

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.extensions.togglePlayPause
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.ui.screens.Screens
import com.dezzy.music.ui.theme.LocalDisableBlur
import com.dezzy.music.ui.theme.LocalLiquidGlassIntensity
import com.dezzy.music.ui.theme.LocalLiquidGlassVsyncClock
import com.dezzy.music.ui.theme.NothingBoneWhite
import com.dezzy.music.ui.theme.NothingOledBlack
import com.dezzy.music.ui.theme.NothingVermilion
import com.dezzy.music.ui.theme.dezzyStyledSurface
import com.dezzy.music.ui.theme.isCustomStyledTheme
import com.dezzy.music.ui.theme.isLiquidGlassTheme
import com.dezzy.music.ui.theme.isNothingTheme
import com.dezzy.music.ui.theme.liquidGlassSurface
import com.dezzy.music.ui.theme.nothingSurface
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

/**
 * Scroll connection driving the unified dock collapse/expand transition (modeled after
 * BitChord's `FloatingTabBarScrollConnection`).
 */
@Stable
class DockScrollConnection(
    initialIsInline: Boolean = false,
    private val scrollThresholdPx: Float,
) : NestedScrollConnection {
    var isInline by mutableStateOf(initialIsInline)
        private set

    private var accumulatedScroll = 0f

    fun expand() {
        isInline = false
        accumulatedScroll = 0f
    }

    fun inline() {
        isInline = true
        accumulatedScroll = 0f
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val deltaY = available.y
        if ((accumulatedScroll > 0f && deltaY < 0f) || (accumulatedScroll < 0f && deltaY > 0f)) {
            accumulatedScroll = 0f
        }
        accumulatedScroll += deltaY

        if (accumulatedScroll <= -scrollThresholdPx && !isInline) {
            isInline = true
            accumulatedScroll = 0f
        } else if (accumulatedScroll >= scrollThresholdPx && isInline) {
            isInline = false
            accumulatedScroll = 0f
        }
        return Offset.Zero
    }
}

@Composable
fun rememberDockScrollConnection(
    initialIsInline: Boolean = false,
    scrollThreshold: Dp = 48.dp,
): DockScrollConnection {
    val thresholdPx = with(LocalDensity.current) { scrollThreshold.toPx() }
    return remember(thresholdPx) {
        DockScrollConnection(initialIsInline = initialIsInline, scrollThresholdPx = thresholdPx)
    }
}

/**
 * Unified collapsible Dock combining Navigation + MiniPlayer in one surface:
 * - Expanded: full-width MiniPlayer pill stacked above the navigation pill (with sliding lens/pill).
 * - Inline (collapsed on scroll): `[ActiveTabPill] [InlineMiniPlayer] [SearchCircle]`.
 *
 * Adapts to Dezzy's active theme (Liquid Glass droplet lens, Nothing OS monochrome, or
 * Material 3 Light/White/Dark).
 */
@Composable
fun UnifiedFloatingDock(
    items: List<Screens>,
    scrollConnection: DockScrollConnection,
    pureBlack: Boolean,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    onExpandPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val isPlaying by playerConnection?.isPlaying?.collectAsState()
        ?: remember { mutableStateOf(false) }
    val playbackState by playerConnection?.playbackState?.collectAsState()
        ?: remember { mutableStateOf(Player.STATE_IDLE) }
    val canSkipNext by playerConnection?.canSkipNext?.collectAsState()
        ?: remember { mutableStateOf(false) }
    val canSkipPrevious by playerConnection?.canSkipPrevious?.collectAsState()
        ?: remember { mutableStateOf(false) }

    val searchTab = items.firstOrNull { it.route == Screens.Search.route }
    val mainTabs = remember(items) { items.filter { it.route != Screens.Search.route } }
    val expandedTabs = remember(mainTabs, searchTab) {
        if (searchTab != null) mainTabs + searchTab else mainTabs
    }

    // Track last active non-Search tab so the left inline pill remains anchored even on Search.
    val currentlySelectedMain = mainTabs.firstOrNull { isSelected(it) }
    var lastMainTab by remember { mutableStateOf(currentlySelectedMain ?: mainTabs.firstOrNull()) }
    if (currentlySelectedMain != null && currentlySelectedMain != lastMainTab) {
        lastMainTab = currentlySelectedMain
    }
    val inlineAnchorTab = currentlySelectedMain ?: lastMainTab ?: items.firstOrNull()

    SharedTransitionLayout(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp),
    ) {
        AnimatedContent(
            targetState = scrollConnection.isInline,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            contentAlignment = Alignment.BottomCenter,
            label = "unifiedDockInlineTransition",
        ) { isInline ->
            if (isInline) {
                InlineDockRow(
                    activeTab = inlineAnchorTab,
                    searchTab = searchTab,
                    mediaMetadata = mediaMetadata,
                    isPlaying = isPlaying,
                    isLoading = playbackState == Player.STATE_BUFFERING,
                    playbackState = playbackState,
                    pureBlack = pureBlack,
                    onActiveTabClick = {
                        scrollConnection.expand()
                        inlineAnchorTab?.let { onItemClick(it, isSelected(it)) }
                    },
                    onSearchClick = {
                        searchTab?.let { onItemClick(it, isSelected(it)) }
                    },
                    onPlayPause = {
                        val player = playerConnection?.player ?: return@InlineDockRow
                        if (playbackState == Player.STATE_ENDED) {
                            player.seekTo(0, 0)
                            player.playWhenReady = true
                        } else {
                            player.togglePlayPause()
                        }
                    },
                    onNext = { if (canSkipNext) playerConnection?.seekToNext() },
                    onPrevious = { if (canSkipPrevious) playerConnection?.seekToPrevious() },
                    onExpandPlayer = onExpandPlayer,
                    animatedVisibilityScope = this@AnimatedContent,
                )
            } else {
                ExpandedDockStack(
                    tabs = expandedTabs,
                    inlineTabKey = inlineAnchorTab?.route,
                    searchTab = searchTab,
                    mediaMetadata = mediaMetadata,
                    isPlaying = isPlaying,
                    isLoading = playbackState == Player.STATE_BUFFERING,
                    playbackState = playbackState,
                    canSkipNext = canSkipNext,
                    canSkipPrevious = canSkipPrevious,
                    pureBlack = pureBlack,
                    isSelected = isSelected,
                    onItemClick = onItemClick,
                    onPlayPause = {
                        val player = playerConnection?.player ?: return@ExpandedDockStack
                        if (playbackState == Player.STATE_ENDED) {
                            player.seekTo(0, 0)
                            player.playWhenReady = true
                        } else {
                            player.togglePlayPause()
                        }
                    },
                    onNext = { if (canSkipNext) playerConnection?.seekToNext() },
                    onPrevious = { if (canSkipPrevious) playerConnection?.seekToPrevious() },
                    onExpandPlayer = onExpandPlayer,
                    animatedVisibilityScope = this@AnimatedContent,
                )
            }
        }
    }
}

@Composable
private fun SharedTransitionScope.InlineDockRow(
    activeTab: Screens?,
    searchTab: Screens?,
    mediaMetadata: MediaMetadata?,
    isPlaying: Boolean,
    isLoading: Boolean,
    playbackState: Int,
    pureBlack: Boolean,
    onActiveTabClick: () -> Unit,
    onSearchClick: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpandPlayer: () -> Unit,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        if (activeTab != null) {
            val contentTint = dockContentColor(pureBlack)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .sharedElement(
                        sharedContentState = rememberSharedContentState("dock_tab_group"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        zIndexInOverlay = 1f,
                    )
                    .dockPillSurface(CircleShape, pureBlack = pureBlack)
                    .clickable(role = Role.Tab, onClick = onActiveTabClick),
            ) {
                Box(
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState("dock_tab_${activeTab.route}_icon"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        zIndexInOverlay = 1f,
                    )
                ) {
                    Icon(
                        painter = painterResource(activeTab.iconIdActive),
                        contentDescription = stringResource(activeTab.titleId),
                        tint = contentTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        if (mediaMetadata != null) {
            DockNowPlayingPill(
                mediaMetadata = mediaMetadata,
                isInline = true,
                isPlaying = isPlaying,
                isLoading = isLoading,
                playbackState = playbackState,
                pureBlack = pureBlack,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onExpandPlayer = onExpandPlayer,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .sharedElement(
                        sharedContentState = rememberSharedContentState("dock_accessory"),
                        animatedVisibilityScope = animatedVisibilityScope,
                    ),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        if (searchTab != null) {
            val contentTint = dockContentColor(pureBlack)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .sharedElement(
                        sharedContentState = rememberSharedContentState("dock_standalone_search"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        zIndexInOverlay = 1f,
                    )
                    .dockPillSurface(CircleShape, pureBlack = pureBlack)
                    .clickable(role = Role.Tab, onClick = onSearchClick),
            ) {
                Icon(
                    painter = painterResource(searchTab.iconIdActive),
                    contentDescription = stringResource(searchTab.titleId),
                    tint = contentTint,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun SharedTransitionScope.ExpandedDockStack(
    tabs: List<Screens>,
    inlineTabKey: String?,
    searchTab: Screens?,
    mediaMetadata: MediaMetadata?,
    isPlaying: Boolean,
    isLoading: Boolean,
    playbackState: Int,
    canSkipNext: Boolean,
    canSkipPrevious: Boolean,
    pureBlack: Boolean,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpandPlayer: () -> Unit,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (mediaMetadata != null) {
            DockNowPlayingPill(
                mediaMetadata = mediaMetadata,
                isInline = false,
                isPlaying = isPlaying,
                isLoading = isLoading,
                playbackState = playbackState,
                pureBlack = pureBlack,
                onPlayPause = onPlayPause,
                onNext = { if (canSkipNext) onNext() },
                onPrevious = { if (canSkipPrevious) onPrevious() },
                onExpandPlayer = onExpandPlayer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .sharedElement(
                        sharedContentState = rememberSharedContentState("dock_accessory"),
                        animatedVisibilityScope = animatedVisibilityScope,
                    ),
            )
        }

        val pillTabs = if (searchTab != null) tabs.filter { it.route != searchTab.route } else tabs
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .sharedElement(
                        sharedContentState = rememberSharedContentState("dock_tab_group"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        zIndexInOverlay = 1f,
                    )
                    .dockPillSurface(CircleShape, pureBlack = pureBlack)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                DockTabRowWithSlidingLens(
                    tabs = pillTabs,
                    inlineTabKey = inlineTabKey,
                    pureBlack = pureBlack,
                    isSelected = isSelected,
                    onItemClick = onItemClick,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }

            if (searchTab != null) {
                val searchSelected = isSelected(searchTab)
                val isNothing = isNothingTheme()
                val isGlass = isLiquidGlassTheme()
                val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                val bgTint = when {
                    isNothing && searchSelected -> NothingBoneWhite
                    isNothing -> Color.Unspecified
                    !isGlass && searchSelected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> Color.Unspecified
                }
                val iconTint = when {
                    isNothing && searchSelected -> NothingOledBlack
                    isNothing -> if (isDark) NothingBoneWhite else Color(0xFF141414)
                    !isGlass && searchSelected -> {
                        val c = MaterialTheme.colorScheme.secondaryContainer
                        if (c.luminance() < 0.45f) Color.White else Color(0xFF141414)
                    }
                    isGlass && searchSelected -> MaterialTheme.colorScheme.primary
                    else -> dockContentColor(pureBlack)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(56.dp)
                        .sharedElement(
                            sharedContentState = rememberSharedContentState("dock_standalone_search"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            zIndexInOverlay = 1f,
                        )
                        .dockPillSurface(CircleShape, pureBlack = pureBlack, tintOverride = bgTint)
                        .clickable(role = Role.Tab) { onItemClick(searchTab, searchSelected) },
                ) {
                    Icon(
                        painter = painterResource(searchTab.iconIdActive),
                        contentDescription = stringResource(searchTab.titleId),
                        tint = iconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedTransitionScope.DockTabRowWithSlidingLens(
    tabs: List<Screens>,
    inlineTabKey: String?,
    pureBlack: Boolean,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val density = LocalDensity.current
    val isGlass = isLiquidGlassTheme()
    val isNothing = isNothingTheme()
    val coroutineScope = rememberCoroutineScope()
    val itemWidths = remember { mutableStateMapOf<Screens, Dp>() }
    val itemPositions = remember { mutableStateMapOf<Screens, Dp>() }

    val activeScreen = tabs.find { isSelected(it) }
    val targetWidth = itemWidths[activeScreen] ?: 0.dp
    val targetPosition = itemPositions[activeScreen] ?: 0.dp

    var isDraggingLens by remember { mutableStateOf(false) }
    val dragOffsetPx = remember { Animatable(0f) }
    var dragVelocityStretch by remember { mutableFloatStateOf(0f) }
    var rowWidthPx by remember { mutableFloatStateOf(0f) }

    val targetPosPx = with(density) { targetPosition.toPx() }
    val targetWidthPx = with(density) { targetWidth.toPx() }

    val slidingPillWidth by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = spring(
            dampingRatio = if (isGlass) Spring.DampingRatioLowBouncy else Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "dockPillWidth",
    )
    val slidingPillOffset by animateDpAsState(
        targetValue = targetPosition,
        animationSpec = spring(
            dampingRatio = if (isGlass) Spring.DampingRatioLowBouncy else Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "dockPillOffset",
    )

    val isAnimatingLens =
        isGlass && (isDraggingLens || abs(slidingPillOffset.value - targetPosition.value) > 2f)

    val lensScaleX by animateFloatAsState(
        targetValue = if (isAnimatingLens) (1.16f + dragVelocityStretch).coerceAtMost(1.26f) else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "dockLensScaleX",
    )
    val lensScaleY by animateFloatAsState(
        targetValue = if (isAnimatingLens) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "dockLensScaleY",
    )

    val hoveredDragScreen: Screens? = if (isDraggingLens && tabs.isNotEmpty()) {
        val centerPx = dragOffsetPx.value + targetWidthPx / 2f
        tabs.minByOrNull { screen ->
            val posPx = with(density) { (itemPositions[screen] ?: 0.dp).toPx() }
            val wPx = with(density) { (itemWidths[screen] ?: 0.dp).toPx() }
            abs(centerPx - (posPx + wPx / 2f))
        }
    } else {
        null
    }

    val barBackdrop = rememberLayerBackdrop()
    val disableBlur = LocalDisableBlur.current
    val intensity = LocalLiquidGlassIntensity.current
    val vsyncClock = LocalLiquidGlassVsyncClock.current

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val flatPillBg = when {
        isNothing -> if (isDark) NothingBoneWhite else Color(0xFF141414)
        else -> MaterialTheme.colorScheme.secondaryContainer
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .onGloballyPositioned { coords -> rowWidthPx = coords.size.width.toFloat() }
            .pointerInput(tabs, activeScreen) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDraggingLens = true
                        dragVelocityStretch = 0.04f
                        val maxOffset = (rowWidthPx - targetWidthPx).coerceAtLeast(0f)
                        val clamped = (startOffset.x - targetWidthPx / 2f).coerceIn(0f, maxOffset)
                        coroutineScope.launch { dragOffsetPx.snapTo(clamped) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragVelocityStretch = (abs(dragAmount) / 60f).coerceIn(0f, 0.12f)
                        val maxOffset = (rowWidthPx - targetWidthPx).coerceAtLeast(0f)
                        val next = (dragOffsetPx.value + dragAmount).coerceIn(0f, maxOffset)
                        coroutineScope.launch { dragOffsetPx.snapTo(next) }
                    },
                    onDragEnd = {
                        val target = hoveredDragScreen
                        val snappedPx = if (target != null) {
                            with(density) { (itemPositions[target] ?: 0.dp).toPx() }
                        } else {
                            targetPosPx
                        }
                        coroutineScope.launch {
                            dragOffsetPx.animateTo(
                                targetValue = snappedPx,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                            )
                            isDraggingLens = false
                            dragVelocityStretch = 0f
                        }
                        if (target != null && target != activeScreen) {
                            onItemClick(target, false)
                        }
                    },
                    onDragCancel = {
                        isDraggingLens = false
                        dragVelocityStretch = 0f
                    },
                )
            },
    ) {
        if (!isGlass && targetWidth > 0.dp) {
            val activePillOffsetDp = if (isDraggingLens) {
                with(density) { dragOffsetPx.value.toDp() }
            } else {
                slidingPillOffset
            }
            Box(
                modifier = Modifier
                    .offset(x = activePillOffsetDp)
                    .width(slidingPillWidth)
                    .fillMaxHeight()
                    .background(color = flatPillBg, shape = CircleShape),
            )
        }

        Box(
            modifier = if (isGlass && !disableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Modifier.layerBackdrop(barBackdrop)
            } else {
                Modifier
            },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                tabs.forEach { screen ->
                    val selected = isSelected(screen)
                    val visuallySelected = if (isDraggingLens) hoveredDragScreen == screen else selected
                    val isInlineAnchor = screen.route == inlineTabKey
                    val itemColor by animateColorAsState(
                        targetValue = when {
                            isNothing && visuallySelected -> if (isDark) NothingOledBlack else Color.White
                            isNothing -> (if (isDark) NothingBoneWhite else Color(0xFF141414)).copy(alpha = 0.65f)
                            isGlass && visuallySelected -> MaterialTheme.colorScheme.primary
                            isGlass -> dockContentColor(pureBlack).copy(alpha = 0.72f)
                            visuallySelected -> if (flatPillBg.luminance() < 0.45f) Color.White else Color(0xFF141414)
                            else -> dockContentColor(pureBlack).copy(alpha = 0.70f)
                        },
                        label = "dockItemColor",
                    )

                    val iconModifier = if (isInlineAnchor) {
                        Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState("dock_tab_${screen.route}_icon"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            zIndexInOverlay = 1f,
                        )
                    } else {
                        Modifier.dockTabFadeBlur(animatedVisibilityScope = animatedVisibilityScope)
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { coords ->
                                itemWidths[screen] = with(density) { coords.size.width.toDp() }
                                itemPositions[screen] = with(density) { coords.positionInParent().x.toDp() }
                            }
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Tab,
                                onClick = { onItemClick(screen, selected) },
                            )
                            .padding(vertical = 7.dp),
                    ) {
                        Box(modifier = iconModifier) {
                            Icon(
                                painter = painterResource(if (visuallySelected) screen.iconIdActive else screen.iconIdInactive),
                                contentDescription = stringResource(screen.titleId),
                                tint = itemColor,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Box(
                            modifier = Modifier.dockTabFadeBlur(animatedVisibilityScope = animatedVisibilityScope),
                        ) {
                            Text(
                                text = stringResource(screen.titleId),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (visuallySelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = itemColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (isGlass && targetWidth > 0.dp) {
            val activePillOffsetDp = if (isDraggingLens) {
                with(density) { dragOffsetPx.value.toDp() }
            } else {
                slidingPillOffset
            }
            val dropletShape = CircleShape
            val lensScaleBoost = if (isDraggingLens) 1.04f else 1f
            val dropletModifier = if (!disableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Modifier
                    .offset(x = activePillOffsetDp)
                    .width(slidingPillWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScaleX * lensScaleBoost
                        scaleY = lensScaleY * lensScaleBoost
                    }
                    .drawBackdrop(
                        backdrop = barBackdrop,
                        shape = { dropletShape },
                        effects = {
                            vibrancy()
                            lens(
                                refractionHeight = (12f * (intensity.refractionDp / 14f)).dp.toPx(),
                                refractionAmount = (22f * (intensity.refractionDp / 14f)).dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default.copy(alpha = 0.92f) },
                        shadow = { Shadow.Default.copy(alpha = 0.22f) },
                        onDrawSurface = {
                            val phase = vsyncClock?.phaseRadians ?: 0f
                            val tintAlpha = if (vsyncClock != null) 0.035f + 0.02f * sin(phase) else 0.04f
                            drawRect(Color.White.copy(alpha = tintAlpha))
                        },
                    )
                    .border(
                        width = 1.1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.86f),
                                Color(0xFF62DEFF).copy(alpha = 0.70f),
                                Color.White.copy(alpha = 0.14f),
                                Color(0xFFFFC872).copy(alpha = 0.45f),
                                Color(0xFF7BE4FF).copy(alpha = 0.60f),
                            ),
                        ),
                        shape = dropletShape,
                    )
            } else {
                Modifier
                    .offset(x = activePillOffsetDp)
                    .width(slidingPillWidth)
                    .fillMaxHeight()
                    .background(
                        color = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f),
                        shape = dropletShape,
                    )
            }
            Box(modifier = dropletModifier)
        }
    }
}

@Composable
private fun DockNowPlayingPill(
    mediaMetadata: MediaMetadata,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    playbackState: Int,
    pureBlack: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpandPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor = dockContentColor(pureBlack)
    val pressSource = remember { MutableInteractionSource() }
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dockMiniPressScale",
    )
    var horizontalSwipe by remember { mutableFloatStateOf(0f) }
    var verticalDrag by remember { mutableFloatStateOf(0f) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .dockPillSurface(CircleShape, pureBlack = pureBlack)
            .pointerInput(mediaMetadata.id) {
                detectHorizontalDragGestures(
                    onDragStart = { horizontalSwipe = 0f },
                    onHorizontalDrag = { _, dragAmount -> horizontalSwipe += dragAmount },
                    onDragEnd = {
                        if (horizontalSwipe <= -80f) onNext()
                        else if (horizontalSwipe >= 80f) onPrevious()
                        horizontalSwipe = 0f
                    },
                    onDragCancel = { horizontalSwipe = 0f },
                )
            }
            .pointerInput(mediaMetadata.id) {
                detectVerticalDragGestures(
                    onDragStart = { verticalDrag = 0f },
                    onVerticalDrag = { _, dragAmount -> verticalDrag += dragAmount },
                    onDragEnd = {
                        if (verticalDrag <= -48f) onExpandPlayer()
                        verticalDrag = 0f
                    },
                    onDragCancel = { verticalDrag = 0f },
                )
            }
            .clickable(
                interactionSource = pressSource,
                indication = LocalIndication.current,
                onClick = onExpandPlayer,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isInline) 10.dp else 12.dp, vertical = 6.dp),
        ) {
            AsyncImage(
                model = mediaMetadata.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(if (isInline) 32.dp else 36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )

            Spacer(Modifier.width(9.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mediaMetadata.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text = mediaMetadata.artists.joinToString { it.name },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = contentColor.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(),
                )
            }

            Spacer(Modifier.width(4.dp))

            val buttonInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(if (isInline) 34.dp else 36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = buttonInteraction,
                        indication = LocalIndication.current,
                        onClick = onPlayPause,
                    ),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = contentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(
                        painter = painterResource(
                            when {
                                playbackState == Player.STATE_ENDED -> R.drawable.replay
                                isPlaying -> R.drawable.pause
                                else -> R.drawable.play
                            }
                        ),
                        contentDescription = stringResource(R.string.play),
                        tint = contentColor,
                        modifier = Modifier.size(if (isInline) 20.dp else 22.dp),
                    )
                }
            }

            if (!isInline) {
                Spacer(Modifier.width(2.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onNext),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.skip_next),
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun dockContentColor(pureBlack: Boolean): Color {
    val isStyled = isCustomStyledTheme()
    val isNothing = isNothingTheme()
    val isDark = pureBlack || MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when {
        isNothing -> if (isDark) NothingBoneWhite else NothingOledBlack
        isStyled -> if (isDark) Color.White else Color(0xFF141414)
        else -> {
            val bg = if (pureBlack) Color(0xFF141414) else MaterialTheme.colorScheme.surfaceContainerHigh
            if (bg.luminance() < 0.45f) Color.White else Color(0xFF141414)
        }
    }
}

@Composable
private fun Modifier.dockPillSurface(
    shape: Shape,
    pureBlack: Boolean,
    tintOverride: Color = Color.Unspecified,
): Modifier {
    val isStyled = isCustomStyledTheme()
    val isNothing = isNothingTheme()
    val isDark = pureBlack || MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when {
        isNothing -> {
            val baseTint = when {
                tintOverride != Color.Unspecified -> tintOverride
                isDark -> Color(0xFF0D0E11)
                else -> Color(0xFFF3F3F0)
            }
            this
                .clip(shape)
                .nothingSurface(shape = shape, prominent = false, tintColor = baseTint)
        }
        isStyled -> {
            val tint = when {
                tintOverride != Color.Unspecified -> tintOverride
                !isDark -> Color.White.copy(alpha = 0.70f)
                else -> Color.Unspecified
            }
            this
                .clip(shape)
                .dezzyStyledSurface(
                    shape = shape,
                    prominent = false,
                    tintColor = tint,
                    useBackdrop = true,
                    enableShadow = false,
                )
                .border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.25f else 0.45f),
                    shape = shape,
                )
        }
        else -> {
            val bg = when {
                tintOverride != Color.Unspecified -> tintOverride
                pureBlack -> Color(0xFF141414)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            this
                .clip(shape)
                .background(bg, shape)
                .border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.35f),
                    shape = shape,
                )
        }
    }
}

@Composable
private fun Modifier.dockTabFadeBlur(
    animatedVisibilityScope: AnimatedVisibilityScope,
): Modifier = with(animatedVisibilityScope) {
    val enterStartFraction = 0.45f
    val enterEndFraction = 0.85f
    val durationMs = 150

    val animatedAlpha by transition.animateFloat(
        transitionSpec = {
            keyframes {
                durationMillis = durationMs
                if (targetState == EnterExitState.Visible) {
                    0f atFraction enterStartFraction using FastOutSlowInEasing
                    1f atFraction enterEndFraction
                }
            }
        },
        label = "dockTabAlpha",
    ) { state ->
        if (state == EnterExitState.Visible) 1f else 0f
    }

    val blurRadiusPx = with(LocalDensity.current) { 10.dp.toPx() }
    val animatedBlur by transition.animateFloat(
        transitionSpec = {
            keyframes {
                durationMillis = durationMs
                if (targetState == EnterExitState.Visible) {
                    blurRadiusPx atFraction enterStartFraction using FastOutSlowInEasing
                    0f atFraction enterEndFraction
                }
            }
        },
        label = "dockTabBlur",
    ) { state ->
        if (state == EnterExitState.Visible) 0f else blurRadiusPx
    }

    this@dockTabFadeBlur.graphicsLayer {
        alpha = animatedAlpha
        renderEffect = if (animatedBlur > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BlurEffect(animatedBlur, animatedBlur)
        } else {
            null
        }
    }
}
