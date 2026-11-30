/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.player

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.audio.DezzyEqManager
import com.dezzy.music.ui.theme.NothingBoneWhite
import com.dezzy.music.ui.theme.NothingInkLight
import com.dezzy.music.ui.theme.NothingOledBlack
import com.dezzy.music.ui.theme.NothingPaperLight
import com.dezzy.music.ui.theme.NothingVermilion
import com.dezzy.music.ui.theme.dezzyStyledSurface
import com.dezzy.music.ui.theme.isLiquidGlassTheme
import com.dezzy.music.ui.theme.isNothingTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private data class CodecCoverColors(
    val accent: Color,
    val darkTint: Color,
    val lightTint: Color,
)

@Composable
fun CodecMatrixTrigger(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var showSheet by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.clickable(role = Role.Button) { showSheet = true },
    ) {
        content()
    }
    CodecMatrixSheet(
        visible = showSheet,
        onDismiss = { showSheet = false },
    )
}

/**
 * Drawer desplegable adaptativo (fusión #4 + #3):
 * extrae la paleta dinámica de la carátula, respeta la tipografía elegida por el usuario
 * y adapta su acabado al tema activo (Normal claro/blanco/oscuro, Liquid Glass o Nothing).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodecMatrixSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    val mediaMetadata by (playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) })
    val currentFormat by (playerConnection?.currentFormat?.collectAsState(initial = null)
        ?: remember { mutableStateOf(null) })
    val isPlaying by (playerConnection?.isPlaying?.collectAsState()
        ?: remember { mutableStateOf(false) })
    val vocalMix by DezzyEqManager.vocalMix.collectAsState()
    val eqEnabled by DezzyEqManager.isEqEnabled.collectAsState()
    val limiterEnabled by DezzyEqManager.limiterEnabled.collectAsState()
    val limiterGrDb by DezzyEqManager.limiterGainReductionDb.collectAsState()

    val cs = MaterialTheme.colorScheme
    val isDarkTheme = cs.surface.luminance() < 0.5f
    val isLiquidGlass = isLiquidGlassTheme()
    val isNothing = isNothingTheme()

    var coverColors by remember { mutableStateOf<CodecCoverColors?>(null) }
    val artworkUrl = mediaMetadata?.thumbnailUrl

    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            coverColors = null
            return@LaunchedEffect
        }
        coverColors = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .size(128, 128)
                    .allowHardware(false)
                    .build()
                val bmp = context.imageLoader.execute(request).image?.toBitmap() ?: return@runCatching null
                val palette = Palette.from(bmp).maximumColorCount(16).generate()
                val accentRgb = (
                    palette.vibrantSwatch
                        ?: palette.lightVibrantSwatch
                        ?: palette.darkVibrantSwatch
                        ?: palette.dominantSwatch
                        ?: palette.mutedSwatch
                    )?.rgb
                val darkRgb = (
                    palette.darkMutedSwatch
                        ?: palette.darkVibrantSwatch
                        ?: palette.dominantSwatch
                    )?.rgb
                val lightRgb = (
                    palette.lightVibrantSwatch
                        ?: palette.lightMutedSwatch
                        ?: palette.dominantSwatch
                    )?.rgb
                val accent = accentRgb?.let { Color(it) } ?: cs.primary
                CodecCoverColors(
                    accent = accent,
                    darkTint = darkRgb?.let { Color(it) } ?: accent,
                    lightTint = lightRgb?.let { Color(it) } ?: accent,
                )
            }.getOrNull()
        }
    }

    val rawAccent = coverColors?.accent ?: cs.primary
    val targetAccent = when {
        isNothing -> lerp(NothingVermilion, rawAccent, 0.35f)
        !isDarkTheme && rawAccent.luminance() > 0.72f -> lerp(rawAccent, Color(0xFF10141E), 0.45f)
        isDarkTheme && rawAccent.luminance() < 0.16f -> lerp(rawAccent, Color.White, 0.45f)
        else -> rawAccent
    }
    val accentColor by animateColorAsState(targetAccent, label = "codecAccent")

    val targetContainer = when {
        isNothing && isDarkTheme -> lerp(NothingOledBlack, coverColors?.darkTint ?: NothingOledBlack, 0.22f)
        isNothing -> lerp(NothingPaperLight, coverColors?.lightTint ?: NothingPaperLight, 0.16f)
        isLiquidGlass && isDarkTheme -> lerp(Color(0xFF0E121B), coverColors?.darkTint ?: cs.surface, 0.42f).copy(alpha = 0.88f)
        isLiquidGlass -> lerp(Color(0xFFF6F8FC), coverColors?.lightTint ?: Color.White, 0.22f).copy(alpha = 0.92f)
        isDarkTheme -> lerp(cs.surfaceContainerLow, coverColors?.darkTint ?: cs.surfaceContainer, 0.46f)
        else -> lerp(cs.surfaceContainerLowest, coverColors?.lightTint ?: cs.surfaceContainerLow, 0.20f)
    }
    val containerColor by animateColorAsState(targetContainer, label = "codecBg")

    val isContainerDark = containerColor.luminance() < 0.48f
    val inkColor = if (isContainerDark) {
        if (isNothing) NothingBoneWhite else Color(0xFFF4F6FB)
    } else {
        if (isNothing) NothingInkLight else Color(0xFF10131A)
    }
    val mutedInk = inkColor.copy(alpha = 0.66f)
    val cardColor = when {
        isLiquidGlass -> (if (isContainerDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.65f))
        isContainerDark -> inkColor.copy(alpha = 0.07f)
        else -> inkColor.copy(alpha = 0.055f)
    }
    val borderColor = if (isNothing) {
        accentColor.copy(alpha = 0.45f)
    } else {
        inkColor.copy(alpha = if (isContainerDark) 0.14f else 0.12f)
    }
    val onAccentColor = if (accentColor.luminance() > 0.52f) Color(0xFF0E1015) else Color.White

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val outputRoute = remember(visible, isPlaying) { resolveAudioOutputRoute(context) }

    val rawMime = currentFormat?.mimeType.orEmpty()
    val subCodec = rawMime.substringAfter('/', missingDelimiterValue = "").uppercase(Locale.US)
    val codecTitle = when {
        subCodec.contains("FLAC") || subCodec.contains("ALAC") -> "FLAC · Lossless"
        subCodec.contains("OPUS") -> "OPUS · ${currentFormat?.itag ?: 251}"
        subCodec.contains("MP4A") || subCodec.contains("AAC") -> "AAC · ${currentFormat?.itag ?: 140}"
        subCodec.contains("VORBIS") -> "VORBIS"
        subCodec.isNotBlank() -> subCodec
        else -> "Stream automático"
    }
    val bitrateText = currentFormat?.bitrate?.takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: "Auto"
    val sampleRateText = currentFormat?.sampleRate?.takeIf { it > 0 }
        ?.let { String.format(Locale.US, "%.1f kHz · 32-bit DSP", it / 1000f) }
        ?: "48.0 kHz · 32-bit DSP"
    val limiterText = when {
        !limiterEnabled -> "Desactivado"
        limiterGrDb >= 0.15f -> String.format(Locale.US, "Activo (-%.1f dB)", limiterGrDb)
        else -> "0.0 dBTP · Seguro"
    }
    val eqOkColor = if (isContainerDark) Color(0xFF4ADE80) else Color(0xFF15803D)

    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isLiquidGlass) Color.Transparent else containerColor,
        contentColor = inkColor,
        dragHandle = null,
        shape = sheetShape,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isLiquidGlass) {
                        Modifier
                            .background(containerColor, sheetShape)
                            .dezzyStyledSurface(
                                shape = sheetShape,
                                prominent = false,
                                tintColor = accentColor,
                                useBackdrop = false,
                                enableShadow = false,
                            )
                    } else {
                        Modifier
                    },
                )
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(inkColor.copy(alpha = 0.24f)),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) accentColor else mutedInk),
                    )
                    Text(
                        text = if (isPlaying) "Motor Audio · En directo" else "Motor Audio · En espera",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isPlaying) accentColor else mutedInk,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = cardColor,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss),
                ) {
                    Text(
                        text = "Cerrar",
                        style = MaterialTheme.typography.labelMedium,
                        color = inkColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            HardwareMatrixBars(
                active = isPlaying,
                accentColor = accentColor,
                inkColor = inkColor,
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    MatrixReadoutRow("Códec y flujo", "$codecTitle · $bitrateText", inkColor, mutedInk)
                    MatrixReadoutRow("Frecuencia", sampleRateText, inkColor, mutedInk)
                    MatrixReadoutRow(
                        label = "Limitador DSP",
                        value = limiterText,
                        inkColor = if (limiterEnabled) eqOkColor else mutedInk,
                        mutedInk = mutedInk,
                    )
                    MatrixReadoutRow(
                        label = "Ecualizador",
                        value = if (eqEnabled) "10 bandas activo" else "Plano (Bypass)",
                        inkColor = if (eqEnabled) accentColor else mutedInk,
                        mutedInk = mutedInk,
                    )
                    MatrixReadoutRow("Salida", outputRoute, inkColor, mutedInk, showDivider = false)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val isKaraoke = vocalMix <= -0.3f
                val isAcapella = vocalMix >= 0.3f
                val isNormal = !isKaraoke && !isAcapella

                MatrixControlChip(
                    label = "Normal",
                    selected = isNormal,
                    activeColor = accentColor,
                    onActiveColor = onAccentColor,
                    inactiveBg = cardColor,
                    inactiveInk = inkColor,
                    borderColor = borderColor,
                    onClick = { DezzyEqManager.setVocalIsolation(0f) },
                    modifier = Modifier.weight(1f),
                )
                MatrixControlChip(
                    label = "Karaoke",
                    selected = isKaraoke,
                    activeColor = accentColor,
                    onActiveColor = onAccentColor,
                    inactiveBg = cardColor,
                    inactiveInk = inkColor,
                    borderColor = borderColor,
                    onClick = { DezzyEqManager.setVocalIsolation(-1f) },
                    modifier = Modifier.weight(1f),
                )
                MatrixControlChip(
                    label = "Acapella",
                    selected = isAcapella,
                    activeColor = accentColor,
                    onActiveColor = onAccentColor,
                    inactiveBg = cardColor,
                    inactiveInk = inkColor,
                    borderColor = borderColor,
                    onClick = { DezzyEqManager.setVocalIsolation(1f) },
                    modifier = Modifier.weight(1f),
                )
                MatrixControlChip(
                    label = if (eqEnabled) "EQ · ON" else "EQ · OFF",
                    selected = eqEnabled,
                    activeColor = eqOkColor,
                    onActiveColor = if (eqOkColor.luminance() > 0.5f) Color.Black else Color.White,
                    inactiveBg = cardColor,
                    inactiveInk = inkColor,
                    borderColor = borderColor,
                    onClick = {
                        DezzyEqManager.updateFromParametric(!eqEnabled, DezzyEqManager.bands.value)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HardwareMatrixBars(
    active: Boolean,
    accentColor: Color,
    inkColor: Color,
) {
    val barCount = 14
    val baseHeights = remember {
        listOf(0.45f, 0.78f, 0.62f, 0.92f, 0.55f, 0.85f, 0.96f, 0.70f, 0.88f, 0.50f, 0.80f, 0.65f, 0.74f, 0.42f)
    }
    val transition = rememberInfiniteTransition(label = "matrixBars")
    val phase by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "matrixBarPhase",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (i in 0 until barCount) {
            val factor = if (active) {
                val alt = if (i % 2 == 0) phase else (1.35f - phase)
                (baseHeights[i] * alt).coerceIn(0.22f, 1.0f)
            } else {
                0.22f
            }
            val barColor = when {
                !active -> inkColor.copy(alpha = 0.18f)
                i % 3 == 1 -> accentColor
                i % 2 == 0 -> lerp(accentColor, inkColor, 0.35f)
                else -> inkColor.copy(alpha = 0.55f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height((26f * factor).dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor),
            )
        }
    }
}

@Composable
private fun MatrixReadoutRow(
    label: String,
    value: String,
    inkColor: Color,
    mutedInk: Color,
    showDivider: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = mutedInk,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = inkColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(inkColor.copy(alpha = 0.08f)),
            )
        }
    }
}

@Composable
private fun MatrixControlChip(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onActiveColor: Color,
    inactiveBg: Color,
    inactiveInk: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) activeColor else inactiveBg,
        border = BorderStroke(1.dp, if (selected) activeColor else borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) onActiveColor else inactiveInk,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun resolveAudioOutputRoute(context: Context): String {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ?: return "Audio del dispositivo"
    val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val bt = outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    }
    if (bt != null) {
        val name = bt.productName?.toString()?.trim().orEmpty()
        return if (name.isNotEmpty()) "Bluetooth · $name" else "Bluetooth A2DP"
    }
    val usb = outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }
    if (usb != null) {
        val name = usb.productName?.toString()?.trim().orEmpty()
        return if (name.isNotEmpty()) "USB DAC · $name" else "USB Audio DAC"
    }
    val wired = outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
    }
    if (wired != null) return "Auriculares con cable"
    return "Altavoz del teléfono"
}
