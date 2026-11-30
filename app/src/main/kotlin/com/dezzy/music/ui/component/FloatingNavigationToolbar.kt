/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.component

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.dezzy.music.ui.component.glass.DezzyFloatingActionButton
import com.dezzy.music.ui.theme.LocalDisableBlur
import com.dezzy.music.ui.theme.LocalLiquidGlassIntensity
import com.dezzy.music.ui.theme.LocalLiquidGlassVsyncClock
import androidx.compose.ui.graphics.CompositingStrategy
import kotlin.math.sin
import com.dezzy.music.ui.theme.NothingBoneWhite
import com.dezzy.music.ui.theme.NothingDotFontFamily
import com.dezzy.music.ui.theme.NothingOledBlack
import com.dezzy.music.ui.theme.NothingVermilion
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.dezzy.music.ui.component.glass.DezzyFloatingActionButton as FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dezzy.music.R
import com.dezzy.music.ui.screens.Screens
import kotlin.text.get

@Composable
fun FloatingNavigationToolbar(
    items: List<Screens>,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    onFabClick: (() -> Unit)? = null,
    fabIconRes: Int? = null,
    fabContentDescription: String = "",
    onShuffleClick: (() -> Unit)? = null,
    shuffleIconRes: Int? = null,
    shuffleContentDescription: String = "",
    onMusicRecognitionClick: (() -> Unit)? = null,
    musicRecognitionContentDescription: String = "",
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    liquidGlass: Boolean = false,
    hazeState: HazeState? = null,
) {
    val toolbarContainerColor = floatingToolbarContainerColor(pureBlack = pureBlack)
    val hasOverflowAction = onShuffleClick != null && shuffleIconRes != null
    val hasFabAction = onFabClick != null && fabIconRes != null

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val showSelectedLabels = maxWidth >= 360.dp

        val trailing: (@Composable () -> Unit)? = when {
            hasOverflowAction -> {
                {
                    FloatingToolbarOverflowAction(
                        pureBlack = pureBlack,
                        onShuffleClick = onShuffleClick,
                        shuffleIconRes = shuffleIconRes,
                        shuffleContentDescription = shuffleContentDescription,
                        onMusicRecognitionClick = onMusicRecognitionClick,
                        musicRecognitionContentDescription = musicRecognitionContentDescription,
                    )
                }
            }
            hasFabAction -> {
                {
                    FloatingToolbarFabAction(
                        pureBlack = pureBlack,
                        onClick = onFabClick,
                        iconRes = fabIconRes,
                        contentDescription = fabContentDescription,
                    )
                }
            }
            else -> null
        }
        val toolbarMaxWidth = if (trailing != null) 480.dp else 420.dp
        val toolbarItems: @Composable () -> Unit = {
            ToolbarItemsContainer(
                items = items,
                pureBlack = pureBlack,
                showSelectedLabels = showSelectedLabels,
                isSelected = isSelected,
                onItemClick = onItemClick
            )
        }

        if (liquidGlass) {
            // Liquid Glass: píldora de cristal (desenfoque real del contenido de
            // fondo con Haze) y la acción secundaria como botón flotante aparte.
            LiquidGlassToolbar(
                hazeState = hazeState,
                pureBlack = pureBlack,
                maxWidth = toolbarMaxWidth,
                trailing = trailing,
                content = toolbarItems,
            )
        } else if (isNothingTheme()) {
            LiquidGlassToolbar(
                hazeState = null,
                pureBlack = true,
                maxWidth = toolbarMaxWidth,
                trailing = trailing,
                content = toolbarItems,
            )
        } else {
            StandardFloatingToolbar(
                containerColor = toolbarContainerColor,
                maxWidth = toolbarMaxWidth,
                trailing = trailing,
                content = toolbarItems,
            )
        }
    }
}

/**
 * Barra flotante con componentes estándar de Material 3 (Surface + FAB),
 * sin la HorizontalFloatingToolbar de Material 3 Expressive.
 */
@Composable
private fun StandardFloatingToolbar(
    containerColor: Color,
    maxWidth: Dp,
    trailing: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.widthIn(max = maxWidth),
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            shadowElevation = 6.dp,
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                content()
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun ToolbarItemsContainer(
    items: List<Screens>,
    pureBlack: Boolean,
    showSelectedLabels: Boolean,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit
) {
    val density = LocalDensity.current
    val isGlass = isLiquidGlassTheme()
    val isNothing = isNothingTheme()
    val coroutineScope = rememberCoroutineScope()
    val itemWidths = remember { mutableStateMapOf<Screens, Dp>() }
    val itemPositions = remember { mutableStateMapOf<Screens, Dp>() }

    val activeScreen = items.find { isSelected(it) }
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
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pillWidth"
    )

    val slidingPillOffset by animateDpAsState(
        targetValue = targetPosition,
        animationSpec = spring(
            dampingRatio = if (isGlass) Spring.DampingRatioLowBouncy else Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pillOffset"
    )

    val isAnimatingLens = isGlass && (isDraggingLens || abs(slidingPillOffset.value - targetPosition.value) > 2f)

    val lensScaleX by animateFloatAsState(
        targetValue = if (isAnimatingLens) (1.16f + dragVelocityStretch).coerceAtMost(1.26f) else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "lensStretchX",
    )
    val lensScaleY by animateFloatAsState(
        targetValue = if (isAnimatingLens) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "lensStretchY",
    )

    // Determine which item the dragged lens is hovering over for live 1.08x magnification
    val hoveredDragScreen: Screens? = if (isDraggingLens && items.isNotEmpty()) {
        val centerPx = dragOffsetPx.value + targetWidthPx / 2f
        items.minByOrNull { screen ->
            val posPx = with(density) { (itemPositions[screen] ?: 0.dp).toPx() }
            val wPx = with(density) { (itemWidths[screen] ?: 0.dp).toPx() }
            abs(centerPx - (posPx + wPx / 2f))
        }
    } else null

    val barBackdrop = rememberLayerBackdrop()
    val disableBlur = LocalDisableBlur.current
    val intensity = LocalLiquidGlassIntensity.current
    val vsyncClock = LocalLiquidGlassVsyncClock.current

    Box(
        modifier = Modifier
            .height(IntrinsicSize.Min)
            .onGloballyPositioned { coords ->
                rowWidthPx = coords.size.width.toFloat()
            }
            .then(
                if (isGlass) {
                    Modifier.pointerInput(items, activeScreen) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                isDraggingLens = true
                                dragVelocityStretch = 0.04f
                                val maxOffset = (rowWidthPx - targetWidthPx).coerceAtLeast(0f)
                                val clamped = (startOffset.x - targetWidthPx / 2f).coerceIn(0f, maxOffset)
                                coroutineScope.launch {
                                    dragOffsetPx.snapTo(clamped)
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                dragVelocityStretch = (abs(dragAmount) / 60f).coerceIn(0f, 0.12f)
                                val maxOffset = (rowWidthPx - targetWidthPx).coerceAtLeast(0f)
                                val next = (dragOffsetPx.value + dragAmount).coerceIn(0f, maxOffset)
                                coroutineScope.launch {
                                    dragOffsetPx.snapTo(next)
                                }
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
                    }
                } else {
                    Modifier
                }
            )
    ) {
        if (!isGlass && targetWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .offset(x = slidingPillOffset)
                    .width(slidingPillWidth)
                    .fillMaxHeight()
                    .background(
                        color = if (isNothing) NothingBoneWhite else floatingToolbarSelectedItemContainerColor(pureBlack),
                        shape = RoundedCornerShape(24.dp),
                    ),
            )
        }

        // Capture tabs into barBackdrop so the clear droplet ON TOP refracts and magnifies
        // the icon/label underneath with chromatic fringes (Pin 2 iOS 26 behavior).
        Box(
            modifier = if (isGlass && !disableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Modifier.layerBackdrop(barBackdrop)
            } else {
                Modifier
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                items.forEach { screen ->
                    val selected = isSelected(screen)
                    val visuallyHighlighted = if (isDraggingLens) hoveredDragScreen == screen else selected
                    FloatingNavigationToolbarItem(
                        screen = screen,
                        selected = visuallyHighlighted,
                        showSelectedLabel = showSelectedLabels,
                        pureBlack = pureBlack,
                        onClick = { onItemClick(screen, selected) },
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            itemWidths[screen] = with(density) { coordinates.size.width.toDp() }
                            itemPositions[screen] =
                                with(density) { coordinates.positionInParent().x.toDp() }
                        },
                    )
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
                        shadow = { Shadow.Default.copy(alpha = 0.24f) },
                        onDrawSurface = {
                            val phase = vsyncClock?.phaseRadians ?: 0f
                            val tintAlpha = if (vsyncClock != null) 0.035f + 0.02f * sin(phase) else 0.04f
                            drawRect(Color.White.copy(alpha = tintAlpha))
                        },
                    )
                    .border(
                        width = 1.15.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.88f),
                                Color(0xFF62DEFF).copy(alpha = 0.72f),
                                Color.White.copy(alpha = 0.12f),
                                Color(0xFFFFC872).copy(alpha = 0.48f),
                                Color(0xFF7BE4FF).copy(alpha = 0.62f),
                            ),
                        ),
                        shape = dropletShape,
                    )
            } else {
                Modifier
                    .offset(x = activePillOffsetDp)
                    .width(slidingPillWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    }
                    .liquidGlassSurface(
                        shape = dropletShape,
                        prominent = false,
                        useBackdrop = false,
                        enableShadow = false,
                    )
            }
            Box(modifier = dropletModifier)
        }
    }
}

@Composable
private fun FloatingToolbarOverflowAction(
    pureBlack: Boolean,
    onShuffleClick: (() -> Unit)?,
    shuffleIconRes: Int?,
    shuffleContentDescription: String,
    onMusicRecognitionClick: (() -> Unit)?,
    musicRecognitionContentDescription: String,
) {
    var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }

    Box {
        DezzyFloatingActionButton(
            onClick = { fabMenuExpanded = !fabMenuExpanded },
            shape = CircleShape,
            containerColor = Color.Black,
            contentColor = Color.White,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.more_horiz),
                contentDescription =
                    shuffleContentDescription.ifEmpty {
                        stringResource(R.string.more)
                    },
            )
        }

        DropdownMenu(
            expanded = fabMenuExpanded,
            onDismissRequest = { fabMenuExpanded = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.music_recognition)) },
                onClick = {
                    fabMenuExpanded = false
                    onMusicRecognitionClick?.invoke()
                },
                leadingIcon = {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = floatingToolbarMenuIconContainerColor(pureBlack = pureBlack),
                        contentColor = floatingToolbarMenuIconContentColor(pureBlack = pureBlack),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.mic),
                                contentDescription =
                                    musicRecognitionContentDescription.ifEmpty {
                                        stringResource(R.string.music_recognition)
                                    },
                            )
                        }
                    }
                },
                enabled = onMusicRecognitionClick != null,
                colors =
                    MenuDefaults.itemColors(
                        textColor = if (pureBlack) Color.White else MaterialTheme.colorScheme.onSurface,
                        leadingIconColor = if (pureBlack) Color.White.copy(alpha = 0.82f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledTextColor = if (pureBlack) Color.White.copy(alpha = 0.38f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        disabledLeadingIconColor = if (pureBlack) Color.White.copy(alpha = 0.38f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    ),
            )

            if (onShuffleClick != null && shuffleIconRes != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.shuffle)) },
                    onClick = {
                        fabMenuExpanded = false
                        onShuffleClick()
                    },
                    leadingIcon = {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = CircleShape,
                            color = floatingToolbarMenuIconContainerColor(pureBlack = pureBlack),
                            contentColor = floatingToolbarMenuIconContentColor(pureBlack = pureBlack),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(shuffleIconRes),
                                    contentDescription =
                                        shuffleContentDescription.ifEmpty {
                                            stringResource(R.string.shuffle)
                                        },
                                )
                            }
                        }
                    },
                    colors =
                        MenuDefaults.itemColors(
                            textColor = if (pureBlack) Color.White else MaterialTheme.colorScheme.onSurface,
                            leadingIconColor = if (pureBlack) Color.White.copy(alpha = 0.82f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                )
            }
        }
    }
}

@Composable
private fun FloatingToolbarFabAction(
    pureBlack: Boolean,
    onClick: (() -> Unit)?,
    iconRes: Int?,
    contentDescription: String,
) {
    if (onClick == null || iconRes == null) return

    DezzyFloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = floatingToolbarFabContainerColor(pureBlack = pureBlack),
        contentColor = floatingToolbarFabContentColor(pureBlack = pureBlack),
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription =
                contentDescription.ifEmpty {
                    stringResource(R.string.create_playlist)
                },
        )
    }
}

@Composable
private fun FloatingNavigationToolbarItem(
    screen: Screens,
    selected: Boolean,
    showSelectedLabel: Boolean,
    pureBlack: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val showLabel = selected && showSelectedLabel && screen.route != Screens.Search.route
    val transition = updateTransition(targetState = selected, label = "navItem_${screen.route}")

    val isGlass = isLiquidGlassTheme()
    val isNothing = isNothingTheme()
    val contentColor by transition.animateColor(
        transitionSpec = { spring(stiffness = Spring.StiffnessMedium) },
        label = "contentColor",
    ) { isSelected ->
        when {
            isNothing && isSelected -> NothingOledBlack
            isNothing -> Color(0xFFEAEAE4).copy(alpha = 0.65f)
            isGlass && isSelected -> MaterialTheme.colorScheme.primary
            isGlass -> Color(0xFFE0E8F8).copy(alpha = 0.72f)
            isSelected -> floatingToolbarSelectedItemContentColor(pureBlack)
            else -> floatingToolbarItemContentColor(pureBlack)
        }
    }

    val iconScale by transition.animateFloat(
        transitionSpec = {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "iconScale",
    ) { isSelected ->
        when {
            isGlass && isSelected -> 1.20f
            isSelected -> 1.12f
            else -> 1.0f
        }
    }

    val horizontalPadding by transition.animateDp(
        transitionSpec = {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMedium,
            )
        },
        label = "horizontalPadding",
    ) { isSelected ->
        if (isSelected && showSelectedLabel && screen.route != Screens.Search.route) 16.dp else 12.dp
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pressScale",
    )

    Row(
        modifier = modifier
            .scale(pressScale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .widthIn(min = 48.dp)
            .padding(horizontal = horizontalPadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Crossfade(
            targetState = selected,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "iconCrossfade",
            modifier = Modifier.scale(iconScale),
        ) { isSelected ->
            Icon(
                painter = painterResource(if (isSelected) screen.iconIdActive else screen.iconIdInactive),
                contentDescription = stringResource(screen.titleId),
                tint = contentColor,
            )
        }

        AnimatedVisibility(
            visible = showLabel,
            enter = fadeIn(
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + expandHorizontally(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                expandFrom = Alignment.Start,
            ),
            exit = fadeOut(
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + shrinkHorizontally(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                shrinkTowards = Alignment.Start,
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = stringResource(screen.titleId),
                    color = contentColor,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LiquidGlassToolbar(
    hazeState: HazeState?,
    pureBlack: Boolean,
    maxWidth: Dp,
    trailing: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    val shape = CircleShape

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.widthIn(max = maxWidth),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f, fill = false)
                .then(
                    if (isNothingTheme()) {
                        Modifier.nothingSurface(shape = shape, prominent = false, tintColor = Color(0xFF0D0E11))
                    } else {
                        Modifier.liquidGlassSurface(
                            shape = shape,
                            prominent = false,
                            useBackdrop = true,
                            enableShadow = true,
                        )
                    },
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            content()
        }
        trailing?.invoke()
    }
}

@Composable
private fun floatingToolbarContainerColor(pureBlack: Boolean): Color {
    return if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer
}

@Composable
private fun floatingToolbarFabContainerColor(pureBlack: Boolean): Color {
    return if (pureBlack) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.tertiaryContainer
}

@Composable
private fun floatingToolbarFabContentColor(pureBlack: Boolean): Color {
    return if (pureBlack) Color.White else MaterialTheme.colorScheme.onTertiaryContainer
}

@Composable
private fun floatingToolbarSelectedItemContainerColor(pureBlack: Boolean): Color {
    return if (pureBlack) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.secondaryContainer
}

@Composable
private fun floatingToolbarSelectedItemContentColor(pureBlack: Boolean): Color {
    return if (pureBlack) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
}

@Composable
private fun floatingToolbarItemContentColor(pureBlack: Boolean): Color {
    return if (pureBlack) {
        Color.White.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
private fun floatingToolbarMenuIconContainerColor(pureBlack: Boolean): Color {
    return if (pureBlack) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.secondaryContainer
}

@Composable
private fun floatingToolbarMenuIconContentColor(pureBlack: Boolean): Color {
    return if (pureBlack) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
}