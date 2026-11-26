/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */



package com.dezzy.music.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dezzy.music.ui.theme.dezzyStyledSurface
import com.dezzy.music.ui.theme.isCustomStyledTheme
import com.dezzy.music.ui.theme.liquidGlassPressScale

@Composable
fun ResizableIconButton(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    indication: Indication? = null,
    onClick: () -> Unit = {},
) {
    val isStyled = isCustomStyledTheme()
    val interactionSource = remember { MutableInteractionSource() }
    if (isStyled) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .sizeIn(minWidth = 38.dp, minHeight = 38.dp)
                .liquidGlassPressScale(interactionSource, enabled = enabled, pressedScale = 0.88f)
                .dezzyStyledSurface(
                    shape = CircleShape,
                    prominent = false,
                    refractionScale = 0.75f,
                    enableShadow = false,
                )
                .clickable(
                    indication = indication ?: ripple(bounded = false),
                    interactionSource = interactionSource,
                    enabled = enabled,
                    onClick = onClick,
                )
                .alpha(if (enabled) 1f else 0.5f),
        ) {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(color),
            )
        }
    } else {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(color),
            modifier = modifier
                .clickable(
                    indication = indication ?: ripple(bounded = false),
                    interactionSource = interactionSource,
                    enabled = enabled,
                    onClick = onClick,
                )
                .alpha(if (enabled) 1f else 0.5f),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IconButton(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit,
) {
    val isStyled = isCustomStyledTheme()
    val tint = if (colors.containerColor != Color.Unspecified && colors.containerColor != Color.Transparent) {
        colors.containerColor
    } else {
        Color.Unspecified
    }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .then(
                if (isStyled) {
                    Modifier
                        .liquidGlassPressScale(interactionSource, enabled = enabled, pressedScale = 0.88f)
                        .dezzyStyledSurface(
                            shape = CircleShape,
                            prominent = false,
                            tintColor = tint,
                            refractionScale = 0.85f,
                            enableShadow = false,
                        )
                } else {
                    Modifier
                        .clip(CircleShape)
                        .background(color = colors.containerColor)
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(
                    bounded = false,
                    radius = 24.dp
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        val contentColor = colors.contentColor
        CompositionLocalProvider(LocalContentColor provides contentColor, content = content)
    }
}
