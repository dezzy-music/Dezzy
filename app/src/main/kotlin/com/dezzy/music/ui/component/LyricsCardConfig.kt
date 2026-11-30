/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.component

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ─────────────────────────────────────────────────────────────────────────────
// Layout styles — cada valor representa un diseño visual distinto para la tarjeta
// Agregar un nuevo estilo = añadir un entry aquí + un composable en LyricsCardLayouts
// ─────────────────────────────────────────────────────────────────────────────

enum class LyricsLayoutStyle(
    val displayName: String,
    val description: String,
) {
    GlassCard(
        displayName = "Glass Card",
        description = "Panel de vidrio líquido",
    ),
    Minimal(
        displayName = "Minimal",
        description = "Limpio y sin distracciones",
    ),
    CoverFocused(
        displayName = "Cover Focus",
        description = "Portada del álbum destacada",
    ),
    Centered(
        displayName = "Centrado",
        description = "Letra como protagonista",
    ),
    BlurWash(
        displayName = "Blur Wash",
        description = "Fondo ultra difuminado",
    ),
    StreamingModern(
        displayName = "Streaming",
        description = "Estilo app de música moderna",
    ),
    SpotifyLyrics(
        displayName = "Spotify",
        description = "Color sólido vibrante estilo Spotify",
    ),
    AppleStories(
        displayName = "Apple Stories",
        description = "Cristal líquido difuminado estilo iOS",
    ),
    DezzyShare(
        displayName = "Dezzy Style",
        description = "Personalización rápida de colores",
    ),
    PaperPolaroid(
        displayName = "Polaroid",
        description = "Foto polaroid sobre papel de cuaderno",
    ),
    EntityCard(
        displayName = "Tarjeta",
        description = "Artista o playlist, estilo Spotify",
    ),
}

// ─────────────────────────────────────────────────────────────────────────────
// Tipo de fondo para layouts que aceptan variantes de fondo
// ─────────────────────────────────────────────────────────────────────────────

enum class LyricsBackgroundType(val displayName: String) {
    AlbumArt("Portada"),
    SolidDark("Oscuro"),
    SolidLight("Claro"),
    Gradient("Degradado"),
}

// ─────────────────────────────────────────────────────────────────────────────
// LyricsCardConfig — estado inmutable del usuario.
// Se pasa a LyricsCardByLayout y a LyricsShareCarouselSheet.
// Modifica con .copy(...) para aplicar cambios sin mutación.
// ─────────────────────────────────────────────────────────────────────────────

data class LyricsCardConfig(

    /** Qué template visual se renderiza en la tarjeta */
    val layoutStyle: LyricsLayoutStyle = LyricsLayoutStyle.GlassCard,

    /** Estilo de vidrio/colores/blur; solo los layouts que usan cloudy/liquidGlass lo consumen */
    val glassStyle: LyricsGlassStyle = LyricsGlassStyle.FrostedDark,

    /**
     * Multiplicador sobre el tamaño de fuente calculado automáticamente.
     * Rango recomendado: 0.6f – 1.5f
     */
    val textSizeMultiplier: Float = 1f,

    /** Alineación del bloque de letra */
    val textAlign: TextAlign = TextAlign.Center,

    /** Visibilidad de elementos dentro de la tarjeta */
    val showTitle: Boolean = true,
    val showArtist: Boolean = true,
    val showCoverArt: Boolean = true,
    val showBranding: Boolean = true,

    /** Tipo de fondo (consumido por Minimal y StreamingModern) */
    val backgroundType: LyricsBackgroundType = LyricsBackgroundType.AlbumArt,

    /**
     * Padding interno de la tarjeta.
     * Rango recomendado: 12.dp – 36.dp
     */
    val cardPadding: Dp = 24.dp,
    
    /** Nombre de la fuente seleccionada para las letras compartidas */
    val fontName: String = "POPPINS",

    /** Colores personalizados para el DezzyShareLayout */
    val customBgColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFF22201C),
    val customTextColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.White,
    val customSecondaryTextColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Gray,

    /** Fondo en degradado vertical (customBgColor → negro), estilo Spotify */
    val customBgGradient: Boolean = false,

    /** EntityCard: recorta la imagen en círculo (artista) en vez de cuadrada (playlist) */
    val entityCircularImage: Boolean = false,
)
