/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.compose.AsyncImage
import com.dezzy.music.LocalPlayerAwareWindowInsets
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.extensions.toMediaItem
import com.dezzy.music.extensions.togglePlayPause
import com.dezzy.music.playback.queues.YouTubeQueue
import com.dezzy.music.ui.component.glass.DezzyTextButton as TextButton
import com.dezzy.music.ui.component.shimmer.ShimmerHost
import com.dezzy.music.ui.component.shimmer.TextPlaceholder
import com.dezzy.music.ui.screens.musicrecognition.MusicRecognitionRoute
import com.dezzy.music.ui.utils.highRes
import com.dezzy.music.viewmodels.SearchArtistCardData
import com.dezzy.music.viewmodels.SearchHomeViewModel
import com.dezzy.music.viewmodels.SearchShortItem
import java.time.LocalTime

private const val SearchHomeGenreCount = 8

private data class DiscoverMomentCase(
    val key: String,
    val tag: String,
    val title: String,
    val subtitle: String,
    @DrawableRes val icon: Int,
    val colors: List<Color>,
    val route: String,
)

/**
 * Pestaña «Buscar» dinámica estilo Spotify mejorado:
 *  - Shorts musicales personalizados (9:16) con reproducción en un toque y agregar a cola
 *  - Tarjetas dinámicas de artistas (favoritos, historial y tendencias) con Mix rápido
 *  - Tarjetas de diferentes casos por momento (Mood según hora, DJ Dezzy, Éxitos, Videos, Novedades, Reconocer)
 *  - Cuadrícula de géneros con carátulas inclinadas
 */
@Composable
fun SearchHomeScreen(
    navController: NavController,
    viewModel: SearchHomeViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata = playerConnection?.mediaMetadata?.collectAsState()?.value
    val isPlaying = playerConnection?.isPlaying?.collectAsState()?.value == true

    val moodAndGenres by viewModel.moodAndGenres.collectAsState()
    val shortSongs by viewModel.shortSongs.collectAsState()
    val artistCards by viewModel.artistCards.collectAsState()

    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    val windowInsets = LocalPlayerAwareWindowInsets.current
    val topPadding = with(density) { windowInsets.getTop(this).toDp() }
    val bottomPadding = with(density) { windowInsets.getBottom(this).toDp() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            gridState.animateScrollToItem(0)
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val momentCases = remember {
        val hour = LocalTime.now().hour
        val (momentTitle, momentSub, momentColors) = when {
            hour in 5..11 -> Triple("Mañana con ritmo", "Energía para empezar", listOf(Color(0xFFAA4B1B), Color(0xFFE07A2E)))
            hour in 12..18 -> Triple("Tarde de flow", "Para acompañar tu día", listOf(Color(0xFF155E63), Color(0xFF2AA198)))
            else -> Triple("Noche de neón", "Vibras nocturnas", listOf(Color(0xFF6A1B4D), Color(0xFFC83E6B)))
        }
        listOf(
            DiscoverMomentCase("moment", "PARA ESTE MOMENTO", momentTitle, momentSub, R.drawable.auto_awesome, momentColors, Screens.MoodAndGenres.route),
            DiscoverMomentCase("dj", "DJ DEZZY", "Mix con IA", "Basado en tus gustos", R.drawable.graphic_eq, listOf(Color(0xFF124E57), Color(0xFF2A9D8F)), "dj_dezzy"),
            DiscoverMomentCase("charts", "VIRAL HOY", "Éxitos y Tops", "Lo más escuchado", R.drawable.trending_up, listOf(Color(0xFF2B3A67), Color(0xFF5C6BC0)), "charts_screen"),
            DiscoverMomentCase("videos", "VIDEOCLIPS", "Top Videos", "Los más vistos", R.drawable.slow_motion_video, listOf(Color(0xFF4A2559), Color(0xFF9C47B0)), ChartsVideosRoute),
            DiscoverMomentCase("new", "NOVEDADES", "Estrenos", "Álbumes y sencillos", R.drawable.new_release, listOf(Color(0xFF5F3711), Color(0xFFC67D24)), "new_release"),
            DiscoverMomentCase("recognize", "SHAZAM / RADAR", "Reconocer", "¿Qué está sonando?", R.drawable.mic, listOf(Color(0xFF1E3A2F), Color(0xFF2E8B57)), MusicRecognitionRoute),
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = topPadding + 6.dp,
            end = 16.dp,
            bottom = bottomPadding + 20.dp,
        ),
    ) {
        // ── 1. Shorts de canciones para el usuario ──
        if (shortSongs.isNotEmpty()) {
            item(key = "shorts_header", span = { GridItemSpan(maxLineSpan) }) {
                SearchHomeSectionTitle(
                    title = "Shorts para ti",
                    subtitle = "Toca para escuchar",
                )
            }
            item(key = "shorts_carousel", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(items = shortSongs, key = { "short_${it.id}" }) { item ->
                        val active = mediaMetadata?.id == item.id
                        SearchShortCard(
                            item = item,
                            isActive = active,
                            isPlaying = active && isPlaying,
                            onPlayClick = {
                                if (active) {
                                    playerConnection?.player?.togglePlayPause()
                                } else {
                                    playerConnection?.playQueue(YouTubeQueue.radio(item.metadata))
                                }
                            },
                            onQueueClick = {
                                playerConnection?.addToQueue(item.metadata.toMediaItem())
                            },
                        )
                    }
                }
            }
        }

        // ── 2. Artistas en tarjetas dinámicas ──
        if (artistCards.isNotEmpty()) {
            item(key = "artists_header", span = { GridItemSpan(maxLineSpan) }) {
                SearchHomeSectionTitle(
                    title = "Artistas que te gustarán",
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            item(key = "artists_carousel", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(items = artistCards, key = { "artist_card_${it.id}" }) { artist ->
                        SearchArtistCard(
                            artist = artist,
                            onOpen = { navController.navigate("artist/${artist.id}") },
                            onMix = {
                                val ep = artist.playEndpoint
                                val fb = artist.fallbackSong
                                when {
                                    ep != null -> playerConnection?.playQueue(YouTubeQueue(ep))
                                    fb != null -> playerConnection?.playQueue(YouTubeQueue.radio(fb))
                                    else -> navController.navigate("artist/${artist.id}")
                                }
                            },
                        )
                    }
                }
            }
        }

        // ── 3. Tarjetas de diferentes casos (Descubre por momento) ──
        item(key = "discover_title", span = { GridItemSpan(maxLineSpan) }) {
            SearchHomeSectionTitle(
                title = "Descubre por momento",
                subtitle = "Explorar",
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        items(items = momentCases, key = { "case_${it.key}" }) { entry ->
            DiscoverMomentCard(
                entry = entry,
                onClick = { navController.navigate(entry.route) },
            )
        }

        // ── 4. Estados de ánimo y géneros (Spotify-style tilted covers) ──
        item(key = "genres_title", span = { GridItemSpan(maxLineSpan) }) {
            SearchHomeSectionTitle(
                title = "Estados de ánimo y géneros",
                modifier = Modifier.padding(top = 8.dp),
                actionLabel = stringResource(R.string.view_all),
                onAction = { navController.navigate(Screens.MoodAndGenres.route) },
            )
        }

        val genres = moodAndGenres
        if (genres == null) {
            items(SearchHomeGenreCount) {
                ShimmerHost {
                    TextPlaceholder(
                        height = MoodAndGenresButtonHeight,
                        shape = RoundedCornerShape(16.dp),
                    )
                }
            }
        } else {
            items(
                items = genres.take(SearchHomeGenreCount),
                key = { item -> "genre_${item.title}:${item.endpoint.browseId}:${item.endpoint.params}" },
            ) { item ->
                MoodAndGenresButton(
                    title = item.title,
                    stripeColor = item.stripeColor,
                    onClick = {
                        navController.navigate("youtube_browse/${item.endpoint.browseId}?params=${item.endpoint.params}")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Ruta de Éxitos que abre la pantalla ya desplazada a «Top music videos». */
const val ChartsVideosRoute = "charts_screen/videos"

@Composable
private fun SearchHomeSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (actionLabel != null) {
            TextButton(onClick = onAction) {
                Text(text = actionLabel)
            }
        } else if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SearchShortCard(
    item: SearchShortItem,
    isActive: Boolean,
    isPlaying: Boolean,
    onPlayClick: () -> Unit,
    onQueueClick: () -> Unit,
) {
    val borderColor = if (isActive) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f)
    Box(
        modifier = Modifier
            .width(134.dp)
            .height(216.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(if (isActive) 2.dp else 1.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable(onClick = onPlayClick),
    ) {
        AsyncImage(
            model = item.thumbnailUrl?.highRes(),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.48f),
                        0.45f to Color.Black.copy(alpha = 0.12f),
                        1f to Color.Black.copy(alpha = 0.90f),
                    ),
                ),
        )

        // Barras estilo Reels/Shorts arriba
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            repeat(3) { idx ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive && idx == 0) MaterialTheme.colorScheme.primary
                            else Color.White.copy(alpha = 0.34f),
                        ),
                )
            }
        }

        // Badge superior
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.56f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 20.dp),
        ) {
            Text(
                text = item.badge,
                color = if (isActive) MaterialTheme.colorScheme.primary else Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.4.sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }

        // Botón central Play/Pause
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-8).dp)
                .size(42.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.46f)),
        ) {
            Icon(
                painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }

        // Info abajo + añadir a cola
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(10.dp),
        ) {
            if (isPlaying) {
                ShortPulseBars()
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text = item.title,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = item.artist,
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onQueueClick),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.playlist_add),
                        contentDescription = "Agregar a la cola",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortPulseBars() {
    val transition = rememberInfiniteTransition(label = "shortWave")
    val h1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1",
    )
    val h2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(12.dp)) {
        listOf(h1, h2, h1 * 0.8f).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((12f * frac).dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun SearchArtistCard(
    artist: SearchArtistCardData,
    onOpen: () -> Unit,
    onMix: () -> Unit,
) {
    val bg = if (artist.highlighted) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        color = bg,
        modifier = Modifier.width(154.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(12.dp),
        ) {
            Box(contentAlignment = Alignment.BottomCenter) {
                AsyncImage(
                    model = artist.thumbnailUrl?.highRes(),
                    contentDescription = artist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .size(86.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                Surface(
                    shape = CircleShape,
                    color = if (artist.highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (artist.highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = artist.badge,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = artist.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                onClick = onMix,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.play),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Mix",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverMomentCard(
    entry: DiscoverMomentCase,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gradient = Brush.linearGradient(
        colors = entry.colors,
        start = Offset(0f, 0f),
        end = Offset(400f, 300f),
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(98.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(gradient)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 8.dp, y = 8.dp)
                .rotate(16f)
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.18f)),
        ) {
            Icon(
                painter = painterResource(entry.icon),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 36.dp),
        ) {
            Text(
                text = entry.tag,
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column {
                Text(
                    text = entry.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.subtitle,
                    color = Color.White.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
