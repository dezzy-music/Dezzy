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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.dezzy.music.R
import com.dezzy.music.innertube.YouTube
import com.dezzy.music.innertube.models.AlbumItem
import com.dezzy.music.innertube.models.ArtistItem
import com.dezzy.music.innertube.models.SongItem
import com.dezzy.music.innertube.utils.parseCookieString
import com.dezzy.music.platforms.ExternalPlatform
import com.dezzy.music.security.SessionCrypto
import com.dezzy.music.ui.component.glass.DezzyButton as Button
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer

private val WelcomeBg = Color(0xFF140D0E)
private val WelcomeText = Color(0xFFFFDADC)
private val WelcomeMuted = Color(0xFFD7C1C2)
private val WelcomeAccent = Color(0xFFFFB2B9)

enum class WelcomePlatform(
    val id: String,
    val displayName: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int,
    val gradient: List<Color>,
    val buttonBg: Color,
    val buttonFg: Color,
) {
    YOUTUBE_MUSIC(
        id = "youtube_music",
        displayName = "YouTube Music",
        subtitle = "Tu inicio, mixes y videoclips",
        iconRes = R.drawable.ic_brand_youtube_music,
        gradient = listOf(Color(0xFF4A1010), Color(0xFF2E1414), Color(0xFF1C1A1A)),
        buttonBg = Color.White,
        buttonFg = Color(0xFF0F0F0F),
    ),
    SPOTIFY(
        id = "spotify",
        displayName = "Spotify",
        subtitle = "Playlists, me gusta y artistas",
        iconRes = R.drawable.ic_brand_spotify,
        gradient = listOf(Color(0xFF0F3D22), Color(0xFF162B1D), Color(0xFF1C1A1A)),
        buttonBg = Color(0xFF1ED760),
        buttonFg = Color.Black,
    ),
    DEEZER(
        id = "deezer",
        displayName = "Deezer",
        subtitle = "Favoritas, playlists e ISRC preciso",
        iconRes = R.drawable.ic_brand_deezer,
        gradient = listOf(Color(0xFF3A1554), Color(0xFF241333), Color(0xFF1C1A1A)),
        buttonBg = Color(0xFFA238FF),
        buttonFg = Color.White,
    ),
    SOUNDCLOUD(
        id = "soundcloud",
        displayName = "SoundCloud",
        subtitle = "Tus Me gusta, remixes y sets",
        iconRes = R.drawable.ic_brand_soundcloud,
        gradient = listOf(Color(0xFF4F2009), Color(0xFF2E180F), Color(0xFF1C1A1A)),
        buttonBg = Color(0xFFFF5500),
        buttonFg = Color.White,
    ),
    APPLE_MUSIC(
        id = "apple_music",
        displayName = "Apple Music",
        subtitle = "Canciones y listas de tu cuenta Apple",
        iconRes = R.drawable.ic_brand_apple_music,
        gradient = listOf(Color(0xFF4E0E1D), Color(0xFF2D121A), Color(0xFF1C1A1A)),
        buttonBg = Color(0xFFFA243C),
        buttonFg = Color.White,
    ),
    TIDAL(
        id = "tidal",
        displayName = "Tidal",
        subtitle = "Pistas favoritas, playlists y álbumes",
        iconRes = R.drawable.ic_brand_tidal,
        gradient = listOf(Color(0xFF0D2F3B), Color(0xFF132127), Color(0xFF1C1A1A)),
        buttonBg = Color(0xFF00FFFF),
        buttonFg = Color(0xFF081418),
    ),
}

enum class WelcomeDisplayMode {
    HIDDEN,
    FIRST_TIME,
    UPDATE_SMART,
}

internal data class WelcomeDisplayState(
    val mode: WelcomeDisplayMode,
    val detectedBeforeSession: List<WelcomePlatform>,
    val cardsToShow: List<WelcomePlatform>,
    val connectedNow: Set<WelcomePlatform>,
) {
    val shouldShow: Boolean get() = mode != WelcomeDisplayMode.HIDDEN
    val newlyConnectedCount: Int
        get() = connectedNow.count { it !in detectedBeforeSession }
}

internal fun resolveWelcomeDisplayState(
    hasShownWelcomeLogin: Boolean,
    hasShownPlatformExpansion: Boolean,
    connectedPlatforms: Set<WelcomePlatform>,
    baselineBeforeSession: Set<WelcomePlatform> = connectedPlatforms,
): WelcomeDisplayState {
    val missingFromBaseline = WelcomePlatform.entries.filter { it !in baselineBeforeSession }
    return when {
        !hasShownWelcomeLogin -> {
            WelcomeDisplayState(
                mode = WelcomeDisplayMode.FIRST_TIME,
                detectedBeforeSession = emptyList(),
                cardsToShow = WelcomePlatform.entries.toList(),
                connectedNow = connectedPlatforms,
            )
        }
        !hasShownPlatformExpansion && missingFromBaseline.isNotEmpty() -> {
            WelcomeDisplayState(
                mode = WelcomeDisplayMode.UPDATE_SMART,
                detectedBeforeSession = WelcomePlatform.entries.filter { it in baselineBeforeSession },
                cardsToShow = missingFromBaseline,
                connectedNow = connectedPlatforms,
            )
        }
        else -> {
            WelcomeDisplayState(
                mode = WelcomeDisplayMode.HIDDEN,
                detectedBeforeSession = emptyList(),
                cardsToShow = emptyList(),
                connectedNow = connectedPlatforms,
            )
        }
    }
}

/** Una foto de la cinta: artista en círculo o portada cuadrada. */
private data class WelcomeTile(val key: String, val name: String, val thumb: String?, val round: Boolean)

/**
 * Pantalla de bienvenida multi-plataforma en dos modos (Propuesta A):
 * 1) [WelcomeDisplayMode.FIRST_TIME]: primera instalación, muestra todas las tarjetas.
 * 2) [WelcomeDisplayMode.UPDATE_SMART]: usuarios que actualizan; detecta qué servicios
 *    ya están conectados y muestra únicamente las tarjetas faltantes + opción de posponer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(
    mode: WelcomeDisplayMode,
    connectedPlatforms: Set<WelcomePlatform>,
    baselineBeforeSession: Set<WelcomePlatform>,
    onPlatformLogin: (WelcomePlatform) -> Unit,
    onFinish: () -> Unit,
) {
    var tiles by remember { mutableStateOf<List<WelcomeTile>>(emptyList()) }
    var lyricLabel by remember { mutableStateOf<String?>(null) }

    val detected = remember(mode, baselineBeforeSession) {
        if (mode == WelcomeDisplayMode.UPDATE_SMART) {
            WelcomePlatform.entries.filter { it in baselineBeforeSession }
        } else {
            emptyList()
        }
    }
    val cards = remember(mode, baselineBeforeSession) {
        if (mode == WelcomeDisplayMode.UPDATE_SMART) {
            WelcomePlatform.entries.filter { it !in baselineBeforeSession }
        } else {
            WelcomePlatform.entries.toList()
        }
    }
    val youtubeLinked = WelcomePlatform.YOUTUBE_MUSIC in connectedPlatforms

    // Al conectar YouTube Music en modo primerizo, las cintas cambian a los gustos de la cuenta.
    LaunchedEffect(mode, youtubeLinked) {
        if (mode != WelcomeDisplayMode.FIRST_TIME) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { runCatching { loadWelcomeTiles() }.getOrNull() }
            ?: return@LaunchedEffect
        if (loaded.first.size >= 6) tiles = loaded.first
        lyricLabel = loaded.second
    }

    Dialog(
        onDismissRequest = { /* Se sale con «Más tarde en Ajustes» o «Continuar». */ },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WelcomeBg),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                if (mode == WelcomeDisplayMode.FIRST_TIME) {
                    WelcomeHero(tiles = tiles, lyricLabel = lyricLabel)
                } else {
                    UpdateExpansionHero(hasDetected = detected.isNotEmpty())
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = if (mode == WelcomeDisplayMode.FIRST_TIME) (-28).dp else 0.dp)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(
                            top = if (mode == WelcomeDisplayMode.UPDATE_SMART) 14.dp else 0.dp,
                        ),
                    ) {
                        Text(
                            text = when {
                                mode == WelcomeDisplayMode.FIRST_TIME -> "Toda tu música, en un sitio"
                                detected.isNotEmpty() -> "Amplía tu biblioteca en Dezzy"
                                else -> "Conecta tus plataformas"
                            },
                            color = WelcomeText,
                            fontSize = 28.sp,
                            lineHeight = 31.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = when {
                                mode == WelcomeDisplayMode.FIRST_TIME ->
                                    "Inicia sesión y trae tus playlists y me gusta de una vez."
                                detected.isNotEmpty() ->
                                    "Ya detectamos tus sesiones activas. Si usas otro servicio, impórtalo ahora con un toque."
                                else ->
                                    "Inicia sesión en tus servicios favoritos para unificar tus playlists y me gusta."
                            },
                            color = WelcomeMuted,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    if (detected.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.045f))
                                .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "DETECTADO EN TU CUENTA",
                                    color = WelcomeMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp,
                                )
                                Text(
                                    text = "${detected.size} activa(s)",
                                    color = WelcomeMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                detected.forEach { plat ->
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFF1ED760).copy(alpha = 0.14f))
                                            .border(
                                                1.dp,
                                                Color(0xFF1ED760).copy(alpha = 0.35f),
                                                CircleShape,
                                            )
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(plat.iconRes),
                                            contentDescription = null,
                                            tint = Color(0xFFDFFFE9),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "✓ ${plat.displayName}",
                                            color = Color(0xFFDFFFE9),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Aún puedes conectar",
                                color = WelcomeAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${cards.size} por vincular",
                                color = WelcomeAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    cards.forEach { platform ->
                        AccountCard(
                            platform = platform,
                            linked = platform in connectedPlatforms,
                            onClick = { onPlatformLogin(platform) },
                        )
                    }
                }
            }

            WelcomeFooterBar(
                mode = mode,
                linkedCount = connectedPlatforms.size,
                newlyLinkedCount = connectedPlatforms.count { it !in baselineBeforeSession },
                onFinish = onFinish,
            )
        }
    }
}

@Composable
private fun UpdateExpansionHero(hasDetected: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.radialGradient(
                    0f to Color(0xFFA238FF).copy(alpha = 0.24f),
                    0.5f to Color(0xFF6E2430).copy(alpha = 0.45f),
                    1f to WelcomeBg,
                    center = Offset(720f, 60f),
                    radius = 900f,
                ),
            )
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(WelcomeAccent.copy(alpha = 0.14f))
                .border(1.dp, WelcomeAccent.copy(alpha = 0.28f), CircleShape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                text = if (hasDetected) "✨ Novedad · Nuevas plataformas" else "✨ Conecta tu biblioteca",
                color = WelcomeAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun WelcomeFooterBar(
    mode: WelcomeDisplayMode,
    linkedCount: Int,
    newlyLinkedCount: Int,
    onFinish: () -> Unit,
) {
    val hasNewLinks = if (mode == WelcomeDisplayMode.UPDATE_SMART) newlyLinkedCount > 0 else linkedCount > 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(WelcomeBg.copy(alpha = 0.96f))
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = WelcomeAccent.copy(alpha = 0.12f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when {
                    mode == WelcomeDisplayMode.UPDATE_SMART && hasNewLinks ->
                        "$newlyLinkedCount nueva(s) vinculada(s). Se sincronizan solas."
                    hasNewLinks ->
                        "$linkedCount conectada(s). Puedes sumar más luego."
                    mode == WelcomeDisplayMode.UPDATE_SMART ->
                        "Si no usas más servicios, sigue con tu música"
                    else ->
                        "Puedes hacerlo más tarde desde Ajustes"
                },
                color = WelcomeMuted,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            if (hasNewLinks) {
                Button(
                    onClick = onFinish,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WelcomeAccent,
                        contentColor = Color(0xFF5F1320),
                    ),
                ) { Text("Continuar") }
            } else {
                OutlinedButton(
                    onClick = onFinish,
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        WelcomeAccent.copy(alpha = 0.35f),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WelcomeAccent),
                ) {
                    Text(
                        text = if (mode == WelcomeDisplayMode.UPDATE_SMART) {
                            "Hacerlo más tarde"
                        } else {
                            "Más tarde en Ajustes"
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeHero(tiles: List<WelcomeTile>, lyricLabel: String?) {
    // Sin red: degradados en lugar de fotos.
    val shown = tiles.ifEmpty { List(18) { WelcomeTile("g$it", "", null, it % 4 != 3) } }
    val third = (shown.size + 2) / 3
    val rows = listOf(shown.take(third), shown.drop(third).take(third), shown.drop(third * 2))
        .map { row -> if (row.size >= 5) row else (row + shown).take(6) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(276.dp)
            .background(
                Brush.radialGradient(
                    0f to Color(0xFF6E2430),
                    0.5f to Color(0xFF3A1D22),
                    0.95f to WelcomeBg,
                    center = Offset.Zero,
                    radius = 1100f,
                ),
            )
            .clearAndSetSemantics { },
    ) {
        Column(
            modifier = Modifier
                .requiredWidth(560.dp)
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
                .rotate(-8f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rows.forEachIndexed { i, row ->
                TileRibbon(row, reverse = i == 1, durationMs = if (i == 1) 46_000 else 36_000)
            }
        }
        // Fundido hacia el fondo para que el título se lea.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.45f to Color.Transparent, 0.94f to WelcomeBg)),
        )
        val bubble = RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp)
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 16.dp, top = 22.dp)
                .widthIn(max = 210.dp)
                .rotate(-3f)
                .shadow(10.dp, bubble)
                .background(WelcomeAccent.copy(alpha = 0.95f), bubble)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = lyricLabel ?: "Letras sincronizadas",
                color = Color(0xFF4D0A16).copy(alpha = 0.75f),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Cada verso a su tiempo", color = Color(0xFF4D0A16), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 186.dp, end = 14.dp)
                .rotate(3f)
                .shadow(10.dp, RoundedCornerShape(16.dp))
                .background(Color(0xFF231819), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(R.drawable.favorite), null, tint = WelcomeAccent, modifier = Modifier.size(16.dp))
            Text("Tus me gusta, siempre", color = WelcomeText, fontSize = 12.sp)
        }
    }
}

/** Fila que se desplaza sin fin: se pinta dos veces y avanza media anchura. */
@Composable
private fun TileRibbon(row: List<WelcomeTile>, reverse: Boolean, durationMs: Int) {
    val step = 102.dp // 92 de foto + 10 de hueco
    val halfPx = with(LocalDensity.current) { (step * row.size).toPx() }
    val progress by rememberInfiniteTransition(label = "ribbon").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Restart),
        label = "ribbonProgress",
    )
    Row(
        modifier = Modifier
            .requiredWidth(step * row.size * 2)
            .graphicsLayer {
                val p = if (reverse) 1f - progress else progress
                translationX = halfPx / 2f - p * halfPx
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        (row + row).forEachIndexed { i, tile ->
            val shape = if (tile.round) CircleShape else RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .shadow(10.dp, shape)
                    .clip(shape)
                    .background(Brush.linearGradient(TileGradients[i % TileGradients.size])),
            ) {
                if (tile.thumb != null) {
                    AsyncImage(
                        model = tile.thumb,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))),
                    )
                    Text(
                        text = tile.name,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
                    )
                }
            }
        }
    }
}

private val TileGradients = listOf(
    listOf(Color(0xFF6E2430), Color(0xFF3A1D22)),
    listOf(Color(0xFF5B3A1F), Color(0xFF2A1B10)),
    listOf(Color(0xFF3C2A55), Color(0xFF1E1530)),
    listOf(Color(0xFF1F4A3A), Color(0xFF10261E)),
)

@Composable
private fun AccountCard(
    platform: WelcomePlatform,
    linked: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(platform.gradient))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp)),
    ) {
        // Logo grande de fondo, muy suave.
        Icon(
            painter = painterResource(platform.iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 24.dp, y = (-24).dp)
                .size(124.dp)
                .graphicsLayer { alpha = 0.13f },
        )
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(platform.iconRes),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column {
                    Text(platform.displayName, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(platform.subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
                }
            }
            Button(
                onClick = onClick,
                enabled = !linked,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = platform.buttonBg,
                    contentColor = platform.buttonFg,
                    disabledContainerColor = Color.White.copy(alpha = 0.13f),
                    disabledContentColor = Color.White,
                ),
            ) {
                if (linked) {
                    Icon(painterResource(R.drawable.check), null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Conectado")
                } else {
                    Icon(
                        painter = painterResource(platform.iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Continuar con ${platform.displayName}", maxLines = 1, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun String.normalizedName(): String =
    Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(Regex("""\p{M}"""), "").trim()

/**
 * Artistas y portadas del inicio de YouTube Music (los de la cuenta o, sin ella, los
 * generales del país). Sin cuenta casi no salen artistas: se buscan los de sus canciones.
 * Devuelve las fotos y una etiqueta «artista · canción» para el bocadillo de letras.
 */
private suspend fun loadWelcomeTiles(): Pair<List<WelcomeTile>, String?>? = coroutineScope {
    val home = YouTube.home().getOrNull() ?: return@coroutineScope null
    val items = home.sections.flatMap { it.items }
    val firstSong = items.firstOrNull { it is SongItem } as? SongItem
    val label = firstSong?.let { song ->
        listOfNotNull(song.artists.firstOrNull()?.name, song.title).joinToString(" · ")
    }

    val artists = items.filterIsInstance<ArtistItem>().toMutableList()
    if (artists.size < 8) {
        val names = items.mapNotNull {
            when (it) {
                is SongItem -> it.artists.firstOrNull()?.name
                is AlbumItem -> it.artists?.firstOrNull()?.name
                else -> null
            }
        }.distinct().take(12)
        artists += names.map { name ->
            async {
                YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()
                    ?.items?.filterIsInstance<ArtistItem>()
                    ?.firstOrNull { it.title.normalizedName() == name.normalizedName() && it.thumbnail != null }
            }
        }.awaitAll().filterNotNull()
    }

    val seen = HashSet<String>()
    val artistTiles = artists.filter { it.thumbnail != null && seen.add(it.id) }
        .map { WelcomeTile(it.id, it.title, it.thumbnail, round = true) }
    val coverTiles = items.filter { (it is AlbumItem || it is SongItem) && it.thumbnail != null && seen.add(it.id) }
        .map { WelcomeTile(it.id, it.title, it.thumbnail, round = false) }

    // Artistas en círculo con una portada cuadrada cada cuatro.
    val out = ArrayList<WelcomeTile>(18)
    var a = 0
    var c = 0
    while (out.size < 18 && (a < artistTiles.size || c < coverTiles.size)) {
        val coverTurn = out.size % 4 == 3 || a >= artistTiles.size
        if (coverTurn && c < coverTiles.size) {
            out += coverTiles[c++]
        } else if (a < artistTiles.size) {
            out += artistTiles[a++]
        } else {
            out += coverTiles[c++]
        }
    }
    out to label
}

internal fun ExternalPlatform.toWelcomePlatform(): WelcomePlatform = when (this) {
    ExternalPlatform.DEEZER -> WelcomePlatform.DEEZER
    ExternalPlatform.SOUNDCLOUD -> WelcomePlatform.SOUNDCLOUD
    ExternalPlatform.APPLE_MUSIC -> WelcomePlatform.APPLE_MUSIC
    ExternalPlatform.TIDAL -> WelcomePlatform.TIDAL
}

internal fun detectConnectedWelcomePlatforms(
    spotifySpDc: String,
    innerTubeCookie: String,
    externalTokensJson: String,
): Set<WelcomePlatform> = buildSet {
    if (innerTubeCookie.isNotBlank()) {
        val decrypted = SessionCrypto.decrypt(innerTubeCookie)
        if ("SAPISID" in parseCookieString(decrypted)) {
            add(WelcomePlatform.YOUTUBE_MUSIC)
        }
    }
    if (spotifySpDc.isNotBlank()) {
        add(WelcomePlatform.SPOTIFY)
    }
    if (externalTokensJson.isNotBlank()) {
        val obj = runCatching { JSONObject(externalTokensJson) }.getOrNull()
        if (obj != null) {
            ExternalPlatform.entries.forEach { ext ->
                if (obj.optString(ext.id, "").isNotBlank()) {
                    add(ext.toWelcomePlatform())
                }
            }
        }
    }
}
