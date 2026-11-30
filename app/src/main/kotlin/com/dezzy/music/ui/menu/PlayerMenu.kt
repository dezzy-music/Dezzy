/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.menu

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.dezzy.music.ui.component.glass.DezzyButton as Button
import androidx.compose.material3.AssistChipDefaults
import com.dezzy.music.ui.component.glass.DezzyAssistChip as AssistChip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.dezzy.music.ui.component.ShareBottomSheet
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import androidx.compose.material3.ExperimentalMaterial3Api
import com.dezzy.music.ui.component.glass.DezzyFilterChip as FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.dezzy.music.ui.component.glass.DezzyIconButton as IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import com.dezzy.music.ui.component.glass.DezzySwitch as Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.dezzy.music.ui.component.glass.DezzyTextButton as TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ListItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import android.widget.Toast
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dezzy.music.innertube.YouTube
import com.dezzy.music.LocalDatabase
import com.dezzy.music.LocalDownloadUtil
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.constants.ArtistSeparatorsKey
import com.dezzy.music.constants.ExternalDownloaderEnabledKey
import com.dezzy.music.constants.ExternalDownloaderPackageKey
import com.dezzy.music.constants.EqualizerBandLevelsMbKey
import com.dezzy.music.constants.EqualizerBassBoostEnabledKey
import com.dezzy.music.constants.EqualizerBassBoostStrengthKey
import com.dezzy.music.constants.EqualizerCustomProfilesJsonKey
import com.dezzy.music.constants.EqualizerAutoGenreKey
import com.dezzy.music.constants.EqualizerDetectedGenreKey
import com.dezzy.music.constants.EqualizerEnabledKey
import com.dezzy.music.constants.EqualizerOutputGainEnabledKey
import com.dezzy.music.constants.EqualizerOutputGainMbKey
import com.dezzy.music.constants.EqualizerSelectedProfileIdKey
import com.dezzy.music.constants.EqualizerVirtualizerEnabledKey
import com.dezzy.music.constants.EqualizerVirtualizerStrengthKey
import com.dezzy.music.constants.SpeedDialSongIdsKey
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.playback.EqProfile
import com.dezzy.music.playback.EqProfilesPayload
import com.dezzy.music.playback.EqualizerJson
import com.dezzy.music.utils.GenreClassifier
import com.dezzy.music.playback.ExoDownloadService
import com.dezzy.music.ui.component.BottomSheetState
import com.dezzy.music.ui.component.ListDialog
import com.dezzy.music.ui.component.MenuSurfaceSection
import com.dezzy.music.ui.component.NewAction
import com.dezzy.music.ui.component.NewActionGrid
import com.dezzy.music.ui.component.TextFieldDialog
import com.dezzy.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import java.util.UUID

@Composable
fun ColumnScope.PlayerMenu(
    mediaMetadata: MediaMetadata?,
    navController: NavController,
    playerBottomSheetState: BottomSheetState,
    isQueueTrigger: Boolean? = false,
    onShowDetailsDialog: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Si se pasa, el menú muestra «Temporizador» (Apple Music lo saca de la fila inferior). */
    onSleepTimerClick: (() -> Unit)? = null,
) {
    mediaMetadata ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val playerVolume = playerConnection.service.playerVolume.collectAsState()
    val activityResultLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val librarySong by database.song(mediaMetadata.id).collectAsState(initial = null)
    val coroutineScope = rememberCoroutineScope()

    val download by LocalDownloadUtil.current.getDownload(mediaMetadata.id)
        .collectAsState(initial = null)

    val artists =
        remember(mediaMetadata.artists) {
            mediaMetadata.artists.filter { it.id != null }
        }

    val (artistSeparators) = rememberPreference(ArtistSeparatorsKey, defaultValue = ",;/&")
    val (externalDownloaderEnabled) = rememberPreference(ExternalDownloaderEnabledKey, defaultValue = false)
    val (externalDownloaderPackage) = rememberPreference(ExternalDownloaderPackageKey, defaultValue = "")
    val (speedDialSongIds, onSpeedDialSongIdsChange) = rememberPreference(SpeedDialSongIdsKey, "")
    val speedDialSongs = remember(speedDialSongIds) {
        speedDialSongIds
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(24)
    }
    val isInSpeedDial = remember(speedDialSongs, mediaMetadata.id) { mediaMetadata.id in speedDialSongs }

    data class SplitArtist(
        val name: String,
        val originalArtist: MediaMetadata.Artist?
    )

    val splitArtists = remember(artists, artistSeparators) {
        if (artistSeparators.isEmpty()) {
            artists.map { SplitArtist(it.name, it) }
        } else {
            val separatorRegex = "[${Regex.escape(artistSeparators)}]".toRegex()
            artists.flatMap { artist ->
                val parts = artist.name.split(separatorRegex).map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size > 1) {
                    parts.mapIndexed { index, name ->
                        SplitArtist(name, if (index == 0) artist else null)
                    }
                } else {
                    listOf(SplitArtist(artist.name, artist))
                }
            }
        }
    }

    var showChoosePlaylistDialog by rememberSaveable { mutableStateOf(false) }

    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        onGetSong = { playlist ->
            database.transaction { insert(mediaMetadata) }
            listOf(mediaMetadata.id)
        },
        onDismiss = { showChoosePlaylistDialog = false },
        onAddComplete = { songCount, playlistNames ->
            val message = when {
                playlistNames.size == 1 -> context.getString(R.string.added_to_playlist, playlistNames.first())
                else -> context.getString(R.string.added_to_n_playlists, playlistNames.size)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        },
    )

    var showSelectArtistDialog by rememberSaveable { mutableStateOf(false) }

    if (showSelectArtistDialog) {
        ListDialog(onDismiss = { showSelectArtistDialog = false }) {
            items(splitArtists.distinctBy { it.name }) { splitArtist ->
                ListItem(
                    headlineContent = {
                        Text(text = splitArtist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    leadingContent = {
                        val thumbUrl = splitArtist.originalArtist?.thumbnailUrl
                        if (thumbUrl.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.music_note),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            AsyncImage(
                                model = thumbUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(40.dp).clip(CircleShape),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            splitArtist.originalArtist?.let { artist ->
                                navController.navigate("artist/${artist.id}")
                                showSelectArtistDialog = false
                                playerBottomSheetState.collapseSoft()
                                onDismiss()
                            }
                        },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }

    var showVocalIsolationDialog by rememberSaveable { mutableStateOf(false) }
    if (showVocalIsolationDialog) {
        VocalIsolationDialog(onDismiss = { showVocalIsolationDialog = false })
    }

    var showAtmosphereDialog by rememberSaveable { mutableStateOf(false) }
    if (showAtmosphereDialog) {
        AtmosphereEffectsDialog(onDismiss = { showAtmosphereDialog = false })
    }

    var showPitchTempoDialog by rememberSaveable { mutableStateOf(false) }
    if (showPitchTempoDialog) {
        TempoPitchDialog(onDismiss = { showPitchTempoDialog = false })
    }

    var showEqualizerDialog by rememberSaveable { mutableStateOf(false) }
    if (showEqualizerDialog) {
        EqualizerDialog(
            onDismiss = { showEqualizerDialog = false },
            openSystemEqualizer = {
                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, playerConnection.player.audioSessionId)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    activityResultLauncher.launch(intent)
                }
            },
        )
    }

    var showShareSheet by remember { mutableStateOf(false) }
    if (showShareSheet) {
        ShareBottomSheet(
            title = mediaMetadata.title,
            subtitle = mediaMetadata.artists.joinToString { it.name },
            thumbnailUrl = mediaMetadata.thumbnailUrl,
            shareLink = "https://music.youtube.com/watch?v=${mediaMetadata.id}",
            hasVideo = false,
            mediaId = mediaMetadata.id,
            onDismiss = { showShareSheet = false },
        )
    }

    val videoModeActive by playerConnection.videoModeActive.collectAsState()
    val videoModeLoading by playerConnection.videoModeLoading.collectAsState()
    var showAll by rememberSaveable { mutableStateOf(false) }
    val inPlayer = isQueueTrigger != true

    fun goTo(route: String) {
        onDismiss()
        playerBottomSheetState.collapseSoft()
        navController.navigate(route)
    }

    // Hoja «Más» agrupada (antes sólo en el Clásico): chips rápidos, «Ver y escuchar», «Audio»,
    // «Ir a» y, plegado en «Mostrar todo», el resto del menú completo de siempre.
    LazyColumn(
        modifier = modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        // ── Cabecera: la canción ─────────────────────────────────────────────
        item {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = mediaMetadata.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mediaMetadata.title.ifBlank { stringResource(R.string.no_title) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(),
                    )
                    Text(
                        text = listOfNotNull(
                            mediaMetadata.artists.joinToString { it.name }.takeIf { it.isNotBlank() },
                            mediaMetadata.album?.title,
                        ).joinToString(", "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // ── Acciones rápidas ─────────────────────────────────────────────────
        item {
            val vocalMix by com.dezzy.music.audio.DezzyEqManager.vocalMix.collectAsState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { showShareSheet = true },
                    label = { Text("Compartir") },
                    leadingIcon = { Icon(painterResource(R.drawable.share), null, Modifier.size(18.dp)) },
                )
                if (inPlayer) {
                    val atm by com.dezzy.music.audio.DezzyEqManager.atmosphere.collectAsState()
                    AssistChip(
                        onClick = { showVocalIsolationDialog = true },
                        label = {
                            Text(
                                when {
                                    vocalMix <= -0.15f -> "Karaoke"
                                    vocalMix >= 0.15f -> "Solo Voz"
                                    else -> "Voz / Pista"
                                },
                            )
                        },
                        leadingIcon = { Icon(painterResource(R.drawable.mic), null, Modifier.size(18.dp)) },
                    )
                    AssistChip(
                        onClick = { showAtmosphereDialog = true },
                        label = {
                            Text(
                                when {
                                    atm.muffledAmount >= 0.1f && atm.reverbMix >= 0.1f -> "Bajo el agua"
                                    atm.muffledAmount >= 0.1f -> "Muffled"
                                    atm.reverbMix >= 0.1f -> "Reverb"
                                    else -> "Atmósfera"
                                },
                            )
                        },
                        leadingIcon = { Icon(painterResource(R.drawable.auto_awesome), null, Modifier.size(18.dp)) },
                    )
                }
                AssistChip(
                    onClick = { showChoosePlaylistDialog = true },
                    label = { Text("Añadir") },
                    leadingIcon = { Icon(painterResource(R.drawable.playlist_add), null, Modifier.size(18.dp)) },
                )
                when (download?.state) {
                    Download.STATE_COMPLETED -> AssistChip(
                        onClick = {
                            DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, mediaMetadata.id, false)
                        },
                        label = { Text(stringResource(R.string.remove_download)) },
                        leadingIcon = { Icon(painterResource(R.drawable.delete), null, Modifier.size(18.dp)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            labelColor = MaterialTheme.colorScheme.onErrorContainer,
                            leadingIconContentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    )
                    Download.STATE_QUEUED, Download.STATE_DOWNLOADING -> AssistChip(
                        onClick = {
                            DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, mediaMetadata.id, false)
                        },
                        label = { Text(stringResource(R.string.downloading)) },
                        leadingIcon = { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) },
                    )
                    else -> AssistChip(
                        onClick = {
                            database.transaction { insert(mediaMetadata) }
                            val downloadRequest = DownloadRequest
                                .Builder(mediaMetadata.id, mediaMetadata.id.toUri())
                                .setCustomCacheKey(mediaMetadata.id)
                                .setData(mediaMetadata.title.toByteArray())
                                .build()
                            DownloadService.sendAddDownload(context, ExoDownloadService::class.java, downloadRequest, false)
                        },
                        label = { Text(stringResource(R.string.action_download)) },
                        leadingIcon = { Icon(painterResource(R.drawable.download), null, Modifier.size(18.dp)) },
                    )
                }
            }
        }

        // ── Ver y escuchar ───────────────────────────────────────────────────
        item { MenuGroupTitle("Ver y escuchar") }
        if (inPlayer) {
            item {
                MenuGroupItem(
                    iconRes = R.drawable.slow_motion_video,
                    title = if (videoModeActive) "Volver a la canción" else "Ver video",
                    onClick = {
                        if (videoModeActive) {
                            playerConnection.disableVideoMode()
                        } else if (!videoModeLoading) {
                            playerConnection.enableVideoMode()
                        }
                        onDismiss()
                    },
                )
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.auto_awesome,
                    title = "Visualizador",
                    supporting = "El estilo se elige en Ajustes › Apariencia",
                    onClick = {
                        onDismiss()
                        PlayerSheetRequests.openVisualizer()
                    },
                )
            }
        }
        item {
            MenuGroupItem(
                iconRes = R.drawable.graphic_eq,
                title = "DJ Dezzy",
                supporting = "Pídele música escribiendo o con tu voz",
                onClick = { goTo("dj_dezzy") },
            )
        }
        item {
            MenuGroupItem(
                iconRes = R.drawable.radio,
                title = stringResource(R.string.start_radio),
                onClick = {
                    Toast.makeText(context, context.getString(R.string.starting_radio), Toast.LENGTH_SHORT).show()
                    playerConnection.startRadioSeamlessly()
                    onDismiss()
                },
            )
        }

        // ── Audio ────────────────────────────────────────────────────────────
        if (inPlayer || onSleepTimerClick != null) {
            item { MenuGroupTitle("Audio") }
        }
        if (inPlayer) {
            item {
                val vocalMix by com.dezzy.music.audio.DezzyEqManager.vocalMix.collectAsState()
                val vocalSummary = when {
                    vocalMix <= -0.80f -> "Solo instrumental (Karaoke)"
                    vocalMix <= -0.05f -> "Voz reducida (${(vocalMix * 100).roundToInt()}%)"
                    vocalMix >= 0.80f -> "Solo voz (A capella)"
                    vocalMix >= 0.05f -> "Voz aislada (+${(vocalMix * 100).roundToInt()}%)"
                    else -> "Original"
                }
                MenuGroupItem(
                    iconRes = R.drawable.mic,
                    title = "Separación de pistas",
                    supporting = vocalSummary,
                    onClick = { showVocalIsolationDialog = true },
                )
            }
            item {
                val atm by com.dezzy.music.audio.DezzyEqManager.atmosphere.collectAsState()
                val atmSummary = when {
                    atm.muffledAmount >= 0.01f && atm.reverbMix >= 0.01f ->
                        "Muffled ${atm.muffledCutoffHz} Hz • Reverb ${(atm.reverbMix * 100).roundToInt()}%"
                    atm.muffledAmount >= 0.01f ->
                        "Muffled ${(atm.muffledAmount * 100).roundToInt()}% (${atm.muffledCutoffHz} Hz)"
                    atm.reverbMix >= 0.01f ->
                        "Reverb ${(atm.reverbMix * 100).roundToInt()}% • Sala ${(atm.reverbRoomSize * 100).roundToInt()}%"
                    else -> "Original"
                }
                MenuGroupItem(
                    iconRes = R.drawable.auto_awesome,
                    title = "Atmósfera (Muffled & Reverb)",
                    supporting = atmSummary,
                    onClick = { showAtmosphereDialog = true },
                )
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.equalizer,
                    title = stringResource(R.string.equalizer),
                    onClick = { showEqualizerDialog = true },
                )
            }
            item {
                val playbackParameters by playerConnection.playbackParameters.collectAsState()
                MenuGroupItem(
                    iconRes = R.drawable.speed,
                    title = stringResource(R.string.tempo_and_pitch),
                    supporting = "x${formatMultiplier(playbackParameters.speed)} • x${formatMultiplier(playbackParameters.pitch)}",
                    onClick = { showPitchTempoDialog = true },
                )
            }
        }
        if (onSleepTimerClick != null) {
            item {
                MenuGroupItem(
                    iconRes = R.drawable.bedtime,
                    title = "Temporizador",
                    onClick = {
                        onDismiss()
                        onSleepTimerClick()
                    },
                )
            }
        }

        // ── Ir a ─────────────────────────────────────────────────────────────
        if (splitArtists.isNotEmpty() || mediaMetadata.album != null) {
            item { MenuGroupTitle("Ir a") }
            if (splitArtists.isNotEmpty()) {
                item {
                    MenuGroupItem(
                        iconRes = R.drawable.artist,
                        title = stringResource(R.string.view_artist),
                        onClick = {
                            val only = splitArtists.singleOrNull()?.originalArtist
                            if (only != null) {
                                goTo("artist/${only.id}")
                            } else {
                                showSelectArtistDialog = true
                            }
                        },
                    )
                }
            }
            mediaMetadata.album?.let { album ->
                item {
                    MenuGroupItem(
                        iconRes = R.drawable.album,
                        title = stringResource(R.string.view_album),
                        onClick = { goTo("album/${album.id}") },
                    )
                }
            }
        }

        // ── Mostrar todo: lo que antes vivía en el menú completo ────────────
        item {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            MenuGroupItem(
                iconRes = if (showAll) R.drawable.expand_less else R.drawable.expand_more,
                title = if (showAll) "Mostrar menos" else "Mostrar todo",
                supporting = if (showAll) null else "Marcación rápida, escuchar juntos, ajustes, detalles…",
                onClick = { showAll = !showAll },
            )
        }
        if (showAll) {
            if (inPlayer) {
                item {
                    PlayerVolumeCard(
                        volume = playerVolume.value,
                        onVolumeChange = { playerConnection.service.playerVolume.value = it },
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
            item {
                MenuGroupItem(
                    iconRes = if (isInSpeedDial) R.drawable.bookmark_filled else R.drawable.bookmark,
                    title = stringResource(if (isInSpeedDial) R.string.remove_from_speed_dial else R.string.pin_to_speed_dial),
                    onClick = {
                        val updatedIds = if (isInSpeedDial) {
                            speedDialSongs.filterNot { it == mediaMetadata.id }
                        } else {
                            (speedDialSongs + mediaMetadata.id).distinct().take(24)
                        }
                        onSpeedDialSongIdsChange(updatedIds.joinToString(","))
                        onDismiss()
                    },
                )
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.link,
                    title = stringResource(R.string.copy_link),
                    onClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText(
                                context.getString(R.string.copy_link),
                                "https://music.youtube.com/watch?v=${mediaMetadata.id}",
                            ),
                        )
                        Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                )
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.fire,
                    title = stringResource(R.string.music_together),
                    onClick = { goTo("settings/music_together") },
                )
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.dark_mode,
                    title = "Pantalla siempre activa",
                    onClick = { goTo("always_on_display") },
                )
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.info,
                    title = stringResource(R.string.details),
                    onClick = {
                        onShowDetailsDialog()
                        onDismiss()
                    },
                )
            }
            if (externalDownloaderEnabled) {
                item {
                    MenuGroupItem(
                        iconRes = R.drawable.download,
                        title = stringResource(R.string.open_with_downloader),
                        onClick = {
                            onDismiss()
                            if (externalDownloaderPackage.isBlank()) {
                                Toast.makeText(context, context.getString(R.string.external_downloader_not_configured), Toast.LENGTH_LONG).show()
                            } else {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setPackage(externalDownloaderPackage)
                                    data = android.net.Uri.parse("https://music.youtube.com/watch?v=${mediaMetadata.id}")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (e: android.content.ActivityNotFoundException) {
                                    Toast.makeText(context, context.getString(R.string.external_downloader_not_installed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.settings,
                    title = "Ajustes del reproductor",
                    onClick = { goTo("settings/player") },
                )
            }
            item {
                MenuGroupItem(
                    iconRes = R.drawable.palette,
                    title = "Apariencia y visualizador",
                    onClick = { goTo("settings/appearance") },
                )
            }
        }
    }
}

/**
 * Peticiones al reproductor desde fuera de su composición (el menú «Más» se dibuja en la hoja
 * global de menús): Player.kt las escucha y abre la hoja correspondiente.
 */
object PlayerSheetRequests {
    private val _visualizer = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val visualizer: SharedFlow<Unit> = _visualizer

    fun openVisualizer() {
        _visualizer.tryEmit(Unit)
    }
}

@Composable
private fun MenuGroupTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun MenuGroupItem(
    iconRes: Int,
    title: String,
    onClick: () -> Unit,
    supporting: String? = null,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (supporting != null) {
            { Text(supporting, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
        leadingContent = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
    )
}

// ── El resto del archivo permanece igual que el original ─────────────────────

@Composable
private fun PlayerVolumeCard(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeVolume = volume.coerceIn(0f, 1f)
    var previousVolume by remember { mutableFloatStateOf(0.5f) }
    val isMuted = safeVolume == 0f
    val onMuteToggle = {
        if (isMuted) {
            val targetVolume = if (previousVolume > 0f) previousVolume else 0.5f
            onVolumeChange(targetVolume)
        } else {
            if (safeVolume > 0f) previousVolume = safeVolume
            onVolumeChange(0f)
        }
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.volume), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    text = "${(safeVolume * 100).roundToInt()}%",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    IconButton(onClick = onMuteToggle, modifier = Modifier.size(24.dp)) {
                        Icon(
                            painter = painterResource(if (isMuted) R.drawable.volume_off else R.drawable.volume_up),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    VolumeSliderL(
                        value = safeVolume,
                        onValueChange = { newVolume ->
                            if (newVolume > 0f) previousVolume = newVolume
                            onVolumeChange(newVolume)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun VolumeSliderL(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val safeValue = value.coerceIn(0f, 1f)
    var sliderValue by remember { mutableFloatStateOf(safeValue) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(safeValue) { if (!isDragging) sliderValue = safeValue }

    Slider(
        value = sliderValue,
        onValueChange = { updated ->
            isDragging = true
            val coerced = updated.coerceIn(0f, 1f)
            sliderValue = coerced
            onValueChange(coerced)
        },
        onValueChangeFinished = { isDragging = false },
        valueRange = 0f..1f,
        modifier = modifier.height(36.dp),
        thumb = {
            Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        },
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        ),
    )
}

@Composable
fun TempoPitchDialog(onDismiss: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val initialSpeed = remember { playerConnection.player.playbackParameters.speed }
    val initialPitch = remember { playerConnection.player.playbackParameters.pitch }

    var tempo by remember { mutableFloatStateOf(initialSpeed.safeCoerceIn(TempoMin, TempoMax, fallback = 1f)) }
    var pitch by remember { mutableFloatStateOf(initialPitch.safeCoerceIn(PitchMin, PitchMax, fallback = 1f)) }
    var pitchMode by rememberSaveable {
        mutableStateOf(if (isPitchSemitoneAligned(pitch)) PitchMode.Semitones else PitchMode.Multiplier)
    }

    val applyPlaybackParameters: (Float, Float) -> Unit = { speed, pitchMultiplier ->
        playerConnection.player.playbackParameters = PlaybackParameters(
            speed.coerceIn(TempoMin, TempoMax),
            pitchMultiplier.coerceIn(PitchMin, PitchMax),
        )
    }

    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = false),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tempo_and_pitch)) },
        dismissButton = {
            TextButton(onClick = {
                tempo = 1f; pitch = 1f; applyPlaybackParameters(tempo, pitch)
            }) { Text(stringResource(R.string.reset)) }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painter = painterResource(R.drawable.speed), contentDescription = null, modifier = Modifier.size(28.dp))
                    Text(text = stringResource(R.string.tempo), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(text = "x${formatMultiplier(tempo)}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(enabled = tempo > TempoMin, onClick = {
                        tempo = (tempo - 0.01f).coerceIn(TempoMin, TempoMax).quantize(0.01f)
                        applyPlaybackParameters(tempo, pitch)
                    }) { Icon(painter = painterResource(R.drawable.remove), contentDescription = null) }

                    Slider(
                        value = multiplierToSlider(tempo),
                        onValueChange = { slider ->
                            val updated = sliderToMultiplier(slider).quantize(0.01f)
                            if (abs(updated - tempo) >= 0.005f) { tempo = updated; applyPlaybackParameters(tempo, pitch) }
                        },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f),
                    )

                    IconButton(enabled = tempo < TempoMax, onClick = {
                        tempo = (tempo + 0.01f).coerceIn(TempoMin, TempoMax).quantize(0.01f)
                        applyPlaybackParameters(tempo, pitch)
                    }) { Icon(painter = painterResource(R.drawable.add), contentDescription = null) }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { preset ->
                        FilterChip(
                            selected = abs(tempo - preset) < 0.005f,
                            onClick = { tempo = preset; applyPlaybackParameters(tempo, pitch) },
                            label = { Text("x${formatMultiplier(preset)}") },
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painter = painterResource(R.drawable.discover_tune), contentDescription = null, modifier = Modifier.size(28.dp))
                    Text(text = stringResource(R.string.pitch), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        text = when (pitchMode) {
                            PitchMode.Semitones -> { val s = pitchToSemitones(pitch); "${if (s > 0) "+" else ""}$s" }
                            PitchMode.Multiplier -> "x${formatMultiplier(pitch)}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.End,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    FilterChip(selected = pitchMode == PitchMode.Semitones, onClick = { pitchMode = PitchMode.Semitones }, label = { Text(stringResource(R.string.pitch_mode_semitones_short)) })
                    FilterChip(selected = pitchMode == PitchMode.Multiplier, onClick = { pitchMode = PitchMode.Multiplier }, label = { Text(stringResource(R.string.pitch_mode_multiplier_short)) })
                }

                when (pitchMode) {
                    PitchMode.Semitones -> {
                        val currentSemitones = pitchToSemitones(pitch)
                        Slider(
                            value = currentSemitones.toFloat(),
                            onValueChange = { slider ->
                                val semitones = slider.roundToInt().coerceIn(-12, 12)
                                val updated = semitonesToPitch(semitones)
                                if (abs(updated - pitch) >= 0.0005f) { pitch = updated; applyPlaybackParameters(tempo, pitch) }
                            },
                            valueRange = -12f..12f,
                            steps = 23,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        ) {
                            listOf(-12, -7, -5, 0, 5, 7, 12).forEach { preset ->
                                FilterChip(
                                    selected = currentSemitones == preset,
                                    onClick = { pitch = semitonesToPitch(preset); applyPlaybackParameters(tempo, pitch) },
                                    label = { Text("${if (preset > 0) "+" else ""}$preset") },
                                )
                            }
                        }
                    }
                    PitchMode.Multiplier -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            IconButton(enabled = pitch > PitchMin, onClick = {
                                pitch = (pitch - 0.01f).coerceIn(PitchMin, PitchMax).quantize(0.01f)
                                applyPlaybackParameters(tempo, pitch)
                            }) { Icon(painter = painterResource(R.drawable.remove), contentDescription = null) }

                            Slider(
                                value = multiplierToSlider(pitch),
                                onValueChange = { slider ->
                                    val updated = sliderToMultiplier(slider).quantize(0.01f)
                                    if (abs(updated - pitch) >= 0.005f) { pitch = updated; applyPlaybackParameters(tempo, pitch) }
                                },
                                valueRange = 0f..1f,
                                modifier = Modifier.weight(1f),
                            )

                            IconButton(enabled = pitch < PitchMax, onClick = {
                                pitch = (pitch + 0.01f).coerceIn(PitchMin, PitchMax).quantize(0.01f)
                                applyPlaybackParameters(tempo, pitch)
                            }) { Icon(painter = painterResource(R.drawable.add), contentDescription = null) }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        ) {
                            listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { preset ->
                                FilterChip(
                                    selected = abs(pitch - preset) < 0.005f,
                                    onClick = { pitch = preset; applyPlaybackParameters(tempo, pitch) },
                                    label = { Text("x${formatMultiplier(preset)}") },
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}

private enum class PitchMode { Semitones, Multiplier }

private const val TempoMin = 0.25f
private const val TempoMax = 2f
private const val PitchMin = 0.25f
private const val PitchMax = 2f

private fun Float.safeCoerceIn(min: Float, max: Float, fallback: Float): Float {
    val safe = if (this.isFinite()) this else fallback
    return safe.coerceIn(min, max)
}

private fun Float.quantize(step: Float): Float {
    if (step <= 0f) return this
    return (round(this / step) * step).coerceAtLeast(0f)
}

private fun pitchToSemitones(pitch: Float): Int {
    val safePitch = pitch.safeCoerceIn(PitchMin, PitchMax, fallback = 1f).coerceAtLeast(0.0001f)
    return (12f * log2(safePitch)).roundToInt().coerceIn(-12, 12)
}

private fun semitonesToPitch(semitones: Int): Float =
    2f.pow(semitones.toFloat() / 12f).coerceIn(PitchMin, PitchMax)

private fun isPitchSemitoneAligned(pitch: Float): Boolean {
    val safePitch = pitch.safeCoerceIn(PitchMin, PitchMax, fallback = 1f).coerceAtLeast(0.0001f)
    val semitones = (12f * log2(safePitch)).roundToInt()
    val reconstructed = 2f.pow(semitones.toFloat() / 12f)
    return abs(reconstructed - pitch) < 0.0015f
}

private fun formatMultiplier(multiplier: Float): String = String.format("%.2f", multiplier)

private fun sliderToMultiplier(slider: Float): Float {
    val t = slider.coerceIn(0f, 1f)
    val y = (t - 0.5f) * 2f
    val curve = 2.2f
    val absY = abs(y).pow(curve)
    val shaped = when {
        y > 0f -> absY
        y < 0f -> -absY
        else -> 0f
    }
    val exponent = if (y < 0f) 2f * shaped else shaped
    return 2f.pow(exponent).coerceIn(TempoMin, TempoMax)
}

private fun multiplierToSlider(multiplier: Float): Float {
    val m = multiplier.coerceIn(TempoMin, TempoMax)
    val log = log2(m)
    val curve = 2.2f
    val shaped = if (m < 1f) (log / 2f) else log
    val absShaped = abs(shaped).pow(1f / curve)
    val y = when {
        shaped > 0f -> absShaped
        shaped < 0f -> -absShaped
        else -> 0f
    }
    return (0.5f + y / 2f).coerceIn(0f, 1f)
}

@SuppressLint("LocalContextGetResourceValueCall")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerDialog(onDismiss: () -> Unit, openSystemEqualizer: () -> Unit) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val eqCapabilities by playerConnection.service.eqCapabilities.collectAsState()

    val (eqEnabled, setEqEnabled) = rememberPreference(EqualizerEnabledKey, defaultValue = false)
    val (selectedProfileId, setSelectedProfileId) = rememberPreference(EqualizerSelectedProfileIdKey, defaultValue = "flat")
    val (bandLevelsRaw, setBandLevelsRaw) = rememberPreference(EqualizerBandLevelsMbKey, defaultValue = "")
    val (parametricBandsRaw, setParametricBandsRaw) = rememberPreference(com.dezzy.music.constants.EqualizerParametricBandsKey, defaultValue = "")
    val (outputGainEnabled, setOutputGainEnabled) = rememberPreference(EqualizerOutputGainEnabledKey, defaultValue = false)
    val (outputGainMb, setOutputGainMb) = rememberPreference(EqualizerOutputGainMbKey, defaultValue = 0)
    val (bassBoostEnabled, setBassBoostEnabled) = rememberPreference(EqualizerBassBoostEnabledKey, defaultValue = false)
    val (bassBoostStrength, setBassBoostStrength) = rememberPreference(EqualizerBassBoostStrengthKey, defaultValue = 0)
    val (virtualizerEnabled, setVirtualizerEnabled) = rememberPreference(EqualizerVirtualizerEnabledKey, defaultValue = false)
    val (virtualizerStrength, setVirtualizerStrength) = rememberPreference(EqualizerVirtualizerStrengthKey, defaultValue = 0)
    val (customProfilesJson, setCustomProfilesJson) = rememberPreference(EqualizerCustomProfilesJsonKey, defaultValue = "")
    val (autoGenre, setAutoGenre) = rememberPreference(EqualizerAutoGenreKey, defaultValue = false)
    val (detectedGenre) = rememberPreference(EqualizerDetectedGenreKey, defaultValue = "")

    val caps = eqCapabilities
    val bandCount = caps?.bandCount ?: 0
    val minMb = caps?.minBandLevelMb ?: -1500
    val maxMb = caps?.maxBandLevelMb ?: 1500

    var outputGainLocal by rememberSaveable { mutableIntStateOf(outputGainMb) }
    LaunchedEffect(outputGainMb) { outputGainLocal = outputGainMb }

    var bassBoostStrengthLocal by rememberSaveable { mutableIntStateOf(bassBoostStrength) }
    LaunchedEffect(bassBoostStrength) { bassBoostStrengthLocal = bassBoostStrength }

    var virtualizerStrengthLocal by rememberSaveable { mutableIntStateOf(virtualizerStrength) }
    LaunchedEffect(virtualizerStrength) { virtualizerStrengthLocal = virtualizerStrength }

    var bandLevelsMb by remember { mutableStateOf<List<Int>>(emptyList()) }
    var parametricBands by remember { mutableStateOf<List<com.dezzy.music.audio.models.EqBand>>(emptyList()) }
    LaunchedEffect(bandLevelsRaw, parametricBandsRaw, bandCount) {
        bandLevelsMb = resampleLevelsByIndex(decodeBandLevelsMb(bandLevelsRaw), bandCount)
        val decodedParam = runCatching { EqualizerJson.json.decodeFromString<List<com.dezzy.music.audio.models.EqBand>>(parametricBandsRaw) }.getOrNull() ?: emptyList()
        if (decodedParam.isNotEmpty()) {
            parametricBands = decodedParam
        } else {
            val defaultFrequencies = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
            parametricBands = defaultFrequencies.mapIndexed { index, freq ->
                com.dezzy.music.audio.models.EqBand(
                    id = index,
                    type = if (index == 0) com.dezzy.music.audio.models.FilterType.LOW_SHELF else if (index == 9) com.dezzy.music.audio.models.FilterType.HIGH_SHELF else com.dezzy.music.audio.models.FilterType.PEAKING,
                    frequencyHz = freq,
                    gainDb = (bandLevelsMb.getOrNull(index) ?: 0) / 100f,
                    qFactor = 0.707f
                )
            }
        }
    }

    val profiles = remember(customProfilesJson) { decodeProfilesPayload(customProfilesJson).profiles }
    val activeProfileId = selectedProfileId.removePrefix("profile:").takeIf { selectedProfileId.startsWith("profile:") }
    val activeProfile = remember(profiles, activeProfileId) { profiles.firstOrNull { it.id == activeProfileId } }

    var showSaveProfileDialog by rememberSaveable { mutableStateOf(false) }
    var showManageProfilesDialog by rememberSaveable { mutableStateOf(false) }
    var showImportProfilesDialog by rememberSaveable { mutableStateOf(false) }

    fun saveBands(newBands: List<com.dezzy.music.audio.models.EqBand>) {
        parametricBands = newBands
        val newLevelsMb = newBands.map { (it.gainDb * 100).toInt() }
        bandLevelsMb = newLevelsMb
        setSelectedProfileId("manual")
        setBandLevelsRaw(encodeBandLevelsMb(newLevelsMb))
        setParametricBandsRaw(runCatching { EqualizerJson.json.encodeToString(newBands) }.getOrNull().orEmpty())
    }

    if (showSaveProfileDialog) {
        TextFieldDialog(
            title = { Text(text = stringResource(R.string.eq_save_profile)) },
            placeholder = { Text(text = stringResource(R.string.eq_profile_name)) },
            onDone = { name ->
                val trimmed = name.trim()
                if (trimmed.isNotBlank()) {
                    val newProfile = EqProfile(
                        id = UUID.randomUUID().toString(), name = trimmed,
                        bandCenterFreqHz = caps?.centerFreqHz.orEmpty(), bandLevelsMb = bandLevelsMb,
                        outputGainMb = outputGainMb, bassBoostStrength = bassBoostStrength, virtualizerStrength = virtualizerStrength,
                    )
                    val updatedPayload = EqProfilesPayload(profiles = (profiles + newProfile).distinctBy { it.id }.sortedBy { it.name.lowercase() })
                    setCustomProfilesJson(encodeProfilesPayload(updatedPayload))
                    setSelectedProfileId("profile:${newProfile.id}")
                }
            },
            onDismiss = { showSaveProfileDialog = false },
        )
    }

    if (showImportProfilesDialog) {
        TextFieldDialog(
            title = { Text(text = stringResource(R.string.eq_import_profiles)) },
            placeholder = { Text(text = stringResource(R.string.eq_import_profiles_placeholder)) },
            singleLine = false, maxLines = 10, isInputValid = { it.trim().isNotBlank() },
            onDone = { raw ->
                val trimmed = raw.trim()
                val payload = decodeProfilesPayload(trimmed).takeIf { it.profiles.isNotEmpty() }
                    ?: runCatching { EqProfilesPayload(EqualizerJson.json.decodeFromString<List<EqProfile>>(trimmed)) }.getOrNull()
                    ?: EqProfilesPayload()
                if (payload.profiles.isEmpty()) {
                    Toast.makeText(context, context.getString(R.string.eq_import_failed), Toast.LENGTH_SHORT).show()
                    return@TextFieldDialog
                }
                val existingIds = profiles.map { it.id }.toMutableSet()
                val normalizedImported = payload.profiles.map { p ->
                    val baseName = p.name.trim().ifBlank { context.getString(R.string.eq_imported_profile) }
                    val incomingId = p.id.trim()
                    val finalId = if (incomingId.isBlank() || !existingIds.add(incomingId)) {
                        generateSequence { UUID.randomUUID().toString() }.first { existingIds.add(it) }
                    } else incomingId
                    p.copy(id = finalId, name = baseName)
                }
                val updatedPayload = EqProfilesPayload(profiles = (profiles + normalizedImported).distinctBy { it.id }.sortedBy { it.name.lowercase() })
                setCustomProfilesJson(encodeProfilesPayload(updatedPayload))
                normalizedImported.firstOrNull()?.id?.let { setSelectedProfileId("profile:$it") }
                Toast.makeText(context, context.getString(R.string.eq_import_success, normalizedImported.size), Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showImportProfilesDialog = false },
        )
    }

    if (showManageProfilesDialog) {
        ListDialog(onDismiss = { showManageProfilesDialog = false }, modifier = Modifier.fillMaxWidth()) {
            items(items = profiles, key = { it.id }) { profile ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .clickable {
                            setEqEnabled(true)
                            setBandLevelsRaw(encodeBandLevelsMb(profile.bandLevelsMb))
                            setOutputGainMb(profile.outputGainMb)
                            setOutputGainEnabled(profile.outputGainMb != 0)
                            setBassBoostStrength(profile.bassBoostStrength)
                            setBassBoostEnabled(profile.bassBoostStrength != 0)
                            setVirtualizerStrength(profile.virtualizerStrength)
                            setVirtualizerEnabled(profile.virtualizerStrength != 0)
                            setSelectedProfileId("profile:${profile.id}")
                            showManageProfilesDialog = false
                        }.padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = profile.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(text = stringResource(R.string.eq_custom_profile), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = {
                        val updatedPayload = EqProfilesPayload(profiles = profiles.filterNot { it.id == profile.id })
                        setCustomProfilesJson(encodeProfilesPayload(updatedPayload))
                        if (selectedProfileId == "profile:${profile.id}") setSelectedProfileId("manual")
                    }) {
                        Icon(painter = painterResource(R.drawable.delete), contentDescription = null)
                    }
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(text = stringResource(R.string.equalizer)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(painter = painterResource(R.drawable.close), contentDescription = null)
                        }
                    },
                    actions = {
                        Switch(
                            checked = eqEnabled,
                            onCheckedChange = { setEqEnabled(it); if (it && selectedProfileId.isBlank()) setSelectedProfileId("manual") },
                            thumbContent = {
                                Icon(painter = painterResource(id = if (eqEnabled) R.drawable.check else R.drawable.close), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize))
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface, scrolledContainerColor = MaterialTheme.colorScheme.surface),
                )

                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                    val limiterEnabled by com.dezzy.music.audio.DezzyEqManager.limiterEnabled.collectAsState()
                    val limiterGrDb by com.dezzy.music.audio.DezzyEqManager.limiterGainReductionDb.collectAsState()
                    val hiResEnabled by rememberPreference(com.dezzy.music.constants.HighResEngineEnabledKey, defaultValue = false)

                    Spacer(Modifier.height(10.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = buildString {
                                        append(
                                            if (com.dezzy.music.utils.NativeDspEngine.isNativeSupported()) {
                                                "Dezzy DSP C++20 · 64-bit"
                                            } else {
                                                "Dezzy DSP · 64-bit"
                                            },
                                        )
                                        append(if (hiResEnabled) " · 32-bit Float Hi-Res" else " · TPDF Dither")
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = if (limiterEnabled) {
                                        if (limiterGrDb > 0.05f) {
                                            "Limitador Anti-Clip activo (${String.format("-%.1f", limiterGrDb)} dB)"
                                        } else {
                                            "Limitador Anti-Clip activo · Sin saturación"
                                        }
                                    } else {
                                        "Limitador desactivado (modo directo)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = limiterEnabled,
                                onCheckedChange = { com.dezzy.music.audio.DezzyEqManager.setLimiterEnabled(it) },
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(id = if (limiterEnabled) R.drawable.check else R.drawable.close),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize),
                                    )
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    if (caps == null || bandCount <= 0) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(16.dp))
                                Text(text = stringResource(R.string.eq_waiting_for_audio_session), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = openSystemEqualizer) { Text(text = stringResource(R.string.eq_open_system_equalizer)) }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        return@Column
                    }

                    EqSection(title = stringResource(R.string.eq_presets), trailing = { TextButton(onClick = openSystemEqualizer) { Text(text = stringResource(R.string.eq_system)) } }) {
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = selectedProfileId == "flat", onClick = { playerConnection.service.applyEqFlatPreset(); setSelectedProfileId("flat") }, label = { Text(text = stringResource(R.string.eq_flat)) }, colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), border = null)
                            Spacer(Modifier.width(8.dp))
                            caps.systemPresets.forEachIndexed { index, name ->
                                FilterChip(selected = selectedProfileId == "system:$index", onClick = { playerConnection.service.applySystemEqPreset(index); setSelectedProfileId("system:$index") }, label = { Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), border = null)
                                Spacer(Modifier.width(8.dp))
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // ── Ajuste automático por género ──
                    EqSection(title = stringResource(R.string.eq_auto_genre)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.eq_auto_genre_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (autoGenre && detectedGenre.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.eq_auto_genre_detected,
                                            GenreClassifier.displayName(detectedGenre),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = autoGenre,
                                onCheckedChange = { setAutoGenre(it); if (it) setEqEnabled(true) },
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(id = if (autoGenre) R.drawable.check else R.drawable.close),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize),
                                    )
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    EqSection(title = stringResource(R.string.eq_profiles), trailing = { TextButton(onClick = { showManageProfilesDialog = true }) { Text(text = stringResource(R.string.eq_manage)) } }) {
                        val subtitle = when {
                            selectedProfileId == "flat" -> stringResource(R.string.eq_flat)
                            selectedProfileId.startsWith("system:") -> stringResource(R.string.eq_system_preset)
                            activeProfile != null -> activeProfile.name
                            else -> stringResource(R.string.eq_manual)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = subtitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(text = stringResource(R.string.eq_profile_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { showSaveProfileDialog = true }) { Text(text = stringResource(R.string.eq_save)) }
                            TextButton(onClick = { showImportProfilesDialog = true }) { Text(text = stringResource(R.string.eq_import)) }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    EqSection(title = stringResource(R.string.eq_bands), trailing = {
                        TextButton(onClick = { 
                            val defaultFrequencies = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
                            val resetBands = defaultFrequencies.mapIndexed { index, freq ->
                                com.dezzy.music.audio.models.EqBand(
                                    id = index,
                                    type = if (index == 0) com.dezzy.music.audio.models.FilterType.LOW_SHELF else if (index == 9) com.dezzy.music.audio.models.FilterType.HIGH_SHELF else com.dezzy.music.audio.models.FilterType.PEAKING,
                                    frequencyHz = freq,
                                    gainDb = 0f,
                                    qFactor = 0.707f
                                )
                            }
                            saveBands(resetBands)
                        }) { Text(text = stringResource(R.string.reset)) }
                    }) {
                        parametricBands.forEachIndexed { bandIndex, band ->
                            var expanded by rememberSaveable { mutableStateOf(false) }
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text(text = formatHz((band.frequencyHz * 1000).toInt()), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
                                    Slider(
                                        value = band.gainDb,
                                        onValueChange = { newValue ->
                                            val newBands = parametricBands.toMutableList().apply { set(bandIndex, band.copy(gainDb = newValue)) }
                                            saveBands(newBands)
                                        },
                                        valueRange = -15f..15f,
                                        colors = SliderDefaults.colors(activeTrackColor = MaterialTheme.colorScheme.primary, inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(text = formatDb(band.gainDb), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
                                    IconButton(onClick = { expanded = !expanded }) {
                                        Icon(painter = painterResource(R.drawable.settings), contentDescription = "Edit", modifier = Modifier.size(20.dp))
                                    }
                                }
                                if (expanded) {
                                    val minLog = remember { kotlin.math.ln(20.0) }
                                    val maxLog = remember { kotlin.math.ln(20000.0) }
                                    val freqNorm = ((kotlin.math.ln(band.frequencyHz.coerceIn(20f, 20000f).toDouble()) - minLog) / (maxLog - minLog))
                                        .toFloat()
                                        .coerceIn(0f, 1f)
                                    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Freq: ${band.frequencyHz.toInt()}Hz", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(88.dp))
                                            Slider(
                                                value = freqNorm,
                                                onValueChange = { norm ->
                                                    val hz = kotlin.math.exp(minLog + norm.coerceIn(0f, 1f) * (maxLog - minLog)).toFloat()
                                                    val newBands = parametricBands.toMutableList().apply { set(bandIndex, band.copy(frequencyHz = hz)) }
                                                    saveBands(newBands)
                                                },
                                                valueRange = 0f..1f,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Q: ${String.format("%.2f", band.qFactor)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(88.dp))
                                            Slider(
                                                value = band.qFactor,
                                                onValueChange = { newValue ->
                                                    val newBands = parametricBands.toMutableList().apply { set(bandIndex, band.copy(qFactor = newValue)) }
                                                    saveBands(newBands)
                                                },
                                                valueRange = 0.25f..12f,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            listOf(
                                                com.dezzy.music.audio.models.FilterType.PEAKING to "Peak",
                                                com.dezzy.music.audio.models.FilterType.LOW_SHELF to "Low Shelf",
                                                com.dezzy.music.audio.models.FilterType.HIGH_SHELF to "High Shelf",
                                                com.dezzy.music.audio.models.FilterType.LOW_PASS to "Low Pass",
                                                com.dezzy.music.audio.models.FilterType.HIGH_PASS to "High Pass",
                                            ).forEach { (filterType, label) ->
                                                FilterChip(
                                                    selected = band.type == filterType,
                                                    onClick = {
                                                        val newBands = parametricBands.toMutableList().apply { set(bandIndex, band.copy(type = filterType)) }
                                                        saveBands(newBands)
                                                    },
                                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    EqSection(title = stringResource(R.string.eq_output_gain)) {
                        EqToggleSliderRow(enabled = outputGainEnabled, onEnabledChange = { setSelectedProfileId("manual"); setOutputGainEnabled(it) }, value = outputGainLocal, onValueChange = { outputGainLocal = it }, valueRange = -1500..1500, formatValue = { formatDb(it / 100f) }, modifier = Modifier.padding(horizontal = 8.dp), onValueChangeFinished = { setSelectedProfileId("manual"); setOutputGainMb(outputGainLocal) })
                    }

                    Spacer(Modifier.height(12.dp))

                    EqSection(title = stringResource(R.string.eq_bass_boost)) {
                        EqToggleSliderRow(enabled = bassBoostEnabled, onEnabledChange = { setSelectedProfileId("manual"); setBassBoostEnabled(it) }, value = bassBoostStrengthLocal, onValueChange = { bassBoostStrengthLocal = it }, valueRange = 0..1000, formatValue = { "${it / 10}%" }, modifier = Modifier.padding(horizontal = 8.dp), onValueChangeFinished = { setSelectedProfileId("manual"); setBassBoostStrength(bassBoostStrengthLocal) })
                    }

                    Spacer(Modifier.height(12.dp))

                    EqSection(title = stringResource(R.string.eq_virtualizer)) {
                        EqToggleSliderRow(enabled = virtualizerEnabled, onEnabledChange = { setSelectedProfileId("manual"); setVirtualizerEnabled(it) }, value = virtualizerStrengthLocal, onValueChange = { virtualizerStrengthLocal = it }, valueRange = 0..1000, formatValue = { "${it / 10}%" }, modifier = Modifier.padding(horizontal = 8.dp), onValueChangeFinished = { setSelectedProfileId("manual"); setVirtualizerStrength(virtualizerStrengthLocal) })
                    }
                }
            }
        }
    }
}

@Composable
private fun EqSection(title: String, trailing: @Composable (() -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun EqToggleSliderRow(
    enabled: Boolean, onEnabledChange: (Boolean) -> Unit,
    value: Int, onValueChange: (Int) -> Unit,
    valueRange: IntRange, formatValue: (Int) -> String,
    modifier: Modifier = Modifier, onValueChangeFinished: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Switch(
            checked = enabled, onCheckedChange = onEnabledChange,
            thumbContent = { Icon(painter = painterResource(id = if (enabled) R.drawable.check else R.drawable.close), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) },
        )
        Spacer(Modifier.width(12.dp))
        Slider(
            value = value.toFloat().coerceIn(valueRange.first.toFloat(), valueRange.last.toFloat()),
            onValueChange = { onValueChange(it.toInt().coerceIn(valueRange.first, valueRange.last)) },
            onValueChangeFinished = { onValueChangeFinished?.invoke() },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
            enabled = enabled,
            colors = SliderDefaults.colors(activeTrackColor = MaterialTheme.colorScheme.primary, inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(text = formatValue(value), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End, modifier = Modifier.width(72.dp))
    }
}

private fun decodeBandLevelsMb(raw: String?): List<Int> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching { EqualizerJson.json.decodeFromString<List<Int>>(raw) }.getOrNull() ?: emptyList()
}

private fun encodeBandLevelsMb(levelsMb: List<Int>): String =
    runCatching { EqualizerJson.json.encodeToString(levelsMb) }.getOrNull().orEmpty()

private fun decodeProfilesPayload(raw: String?): EqProfilesPayload {
    if (raw.isNullOrBlank()) return EqProfilesPayload()
    return runCatching { EqualizerJson.json.decodeFromString<EqProfilesPayload>(raw) }.getOrNull() ?: EqProfilesPayload()
}

private fun encodeProfilesPayload(payload: EqProfilesPayload): String =
    runCatching { EqualizerJson.json.encodeToString(payload) }.getOrNull().orEmpty()

private fun resampleLevelsByIndex(levelsMb: List<Int>, targetCount: Int): List<Int> {
    if (targetCount <= 0) return emptyList()
    if (levelsMb.isEmpty()) return List(targetCount) { 0 }
    if (levelsMb.size == targetCount) return levelsMb
    if (targetCount == 1) return listOf(levelsMb.sum() / levelsMb.size)
    val lastIndex = levelsMb.lastIndex.toFloat().coerceAtLeast(1f)
    return List(targetCount) { i ->
        val pos = i.toFloat() * lastIndex / (targetCount - 1).toFloat()
        val lo = kotlin.math.floor(pos).toInt().coerceIn(0, levelsMb.lastIndex)
        val hi = kotlin.math.ceil(pos).toInt().coerceIn(0, levelsMb.lastIndex)
        val t = (pos - lo.toFloat()).coerceIn(0f, 1f)
        (levelsMb[lo] + ((levelsMb[hi] - levelsMb[lo]) * t)).toInt()
    }
}

private fun formatHz(hz: Int): String {
    if (hz <= 0) return ""
    return if (hz >= 1000) "${(hz / 1000f).let { round(it * 10f) / 10f }}k" else hz.toString()
}

private fun formatDb(db: Float): String {
    val rounded = round(db * 10f) / 10f
    return "${if (rounded > 0f) "+" else ""}$rounded dB"
}

@Composable
fun VocalIsolationDialog(onDismiss: () -> Unit) {
    val vocalMix by com.dezzy.music.audio.DezzyEqManager.vocalMix.collectAsState()
    val vocalBassGuard by com.dezzy.music.audio.DezzyEqManager.vocalBassGuard.collectAsState()

    val modeTitle = when {
        vocalMix <= -0.80f -> "Solo instrumental (Karaoke)"
        vocalMix < -0.02f -> "Voz reducida (${(vocalMix * 100).roundToInt()}%)"
        vocalMix >= 0.80f -> "Solo voz (A capella)"
        vocalMix > 0.02f -> "Solo voz (+${(vocalMix * 100).roundToInt()}%)"
        else -> "Original"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(text = "Separación de pistas", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (com.dezzy.music.utils.NativeDspEngine.isNativeSupported()) {
                        "Motor espectral STFT · C++20"
                    } else {
                        "Motor espectral STFT · 64-bit"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = modeTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = kotlin.math.abs(vocalMix) < 0.05f,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setVocalIsolation(0f, vocalBassGuard) },
                        label = { Text("Original") },
                    )
                    FilterChip(
                        selected = vocalMix <= -0.80f,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setVocalIsolation(-1f, vocalBassGuard) },
                        label = { Text("Instrumental") },
                    )
                    FilterChip(
                        selected = vocalMix in -0.75f..-0.35f,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setVocalIsolation(-0.55f, vocalBassGuard) },
                        label = { Text("Voz guía") },
                    )
                    FilterChip(
                        selected = vocalMix >= 0.80f,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setVocalIsolation(1f, vocalBassGuard) },
                        label = { Text("Solo voz") },
                    )
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Instrumental", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Original", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Solo voz", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(
                        value = vocalMix,
                        onValueChange = { value ->
                            com.dezzy.music.audio.DezzyEqManager.setVocalIsolation(value, vocalBassGuard)
                        },
                        valueRange = -1f..1f,
                        colors = SliderDefaults.colors(
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                    )
                }

                if (vocalMix < -0.02f) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Proteger graves",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Conserva bajo y bombo (< 165 Hz)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = vocalBassGuard,
                            onCheckedChange = { guard ->
                                com.dezzy.music.audio.DezzyEqManager.setVocalIsolation(vocalMix, guard)
                            },
                        )
                    }
                }
            }
        },
        dismissButton = {
            if (kotlin.math.abs(vocalMix) >= 0.02f) {
                TextButton(
                    onClick = { com.dezzy.music.audio.DezzyEqManager.setVocalIsolation(0f, vocalBassGuard) },
                ) {
                    Text("Restaurar")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Listo")
            }
        },
    )
}

@Composable
fun AtmosphereEffectsDialog(onDismiss: () -> Unit) {
    val atm by com.dezzy.music.audio.DezzyEqManager.atmosphere.collectAsState()

    val isOriginal = atm.muffledAmount < 0.01f && atm.reverbMix < 0.01f
    val isUnderwater = abs(atm.muffledAmount - 0.78f) < 0.04f && abs(atm.reverbMix - 0.42f) < 0.04f
    val isNextRoom = abs(atm.muffledAmount - 0.56f) < 0.04f && abs(atm.reverbMix - 0.28f) < 0.04f
    val isEtherealDrop = atm.muffledAmount < 0.01f && abs(atm.reverbMix - 0.48f) < 0.04f && atm.reverbRoomSize >= 0.78f
    val isCathedral = abs(atm.muffledAmount - 0.12f) < 0.04f && abs(atm.reverbMix - 0.58f) < 0.04f

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(text = "Atmósfera (Muffled & Reverb)", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (com.dezzy.music.utils.NativeDspEngine.isNativeSupported()) {
                        "Butterworth 24 dB/oct + FDN Estéreo · C++20"
                    } else {
                        "Butterworth 24 dB/oct + FDN Estéreo · 64-bit"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = isOriginal,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setAtmosphere(0f, 0f) },
                        label = { Text("Original") },
                    )
                    FilterChip(
                        selected = isUnderwater,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setAtmosphere(0.78f, 0.42f, 0.72f, 0.58f) },
                        label = { Text("Bajo el agua") },
                    )
                    FilterChip(
                        selected = isNextRoom,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setAtmosphere(0.56f, 0.28f, 0.52f, 0.65f) },
                        label = { Text("Cuarto contiguo") },
                    )
                    FilterChip(
                        selected = isEtherealDrop,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setAtmosphere(0f, 0.48f, 0.85f, 0.35f) },
                        label = { Text("Drop Etéreo") },
                    )
                    FilterChip(
                        selected = isCathedral,
                        onClick = { com.dezzy.music.audio.DezzyEqManager.setAtmosphere(0.12f, 0.58f, 0.94f, 0.42f) },
                        label = { Text("Catedral") },
                    )
                }

                AtmosphereSlider(
                    title = "Muffled (Ahogado · Paso bajo)",
                    valueLabel = if (atm.muffledAmount < 0.01f) "Apagado" else "${atm.muffledCutoffHz} Hz",
                    value = atm.muffledAmount,
                    onValueChange = { v -> com.dezzy.music.audio.DezzyEqManager.setAtmosphere(muffledAmount = v) },
                )

                AtmosphereSlider(
                    title = "Cantidad de Reverb",
                    valueLabel = "${(atm.reverbMix * 100).roundToInt()}%",
                    value = atm.reverbMix,
                    onValueChange = { v -> com.dezzy.music.audio.DezzyEqManager.setAtmosphere(reverbMix = v) },
                )

                if (atm.reverbMix >= 0.01f) {
                    AtmosphereSlider(
                        title = "Tamaño de sala",
                        valueLabel = "${(atm.reverbRoomSize * 100).roundToInt()}%",
                        value = atm.reverbRoomSize,
                        onValueChange = { v -> com.dezzy.music.audio.DezzyEqManager.setAtmosphere(reverbRoomSize = v) },
                    )

                    AtmosphereSlider(
                        title = "Absorción cálida (Damping)",
                        valueLabel = "${(atm.reverbDamping * 100).roundToInt()}%",
                        value = atm.reverbDamping,
                        onValueChange = { v -> com.dezzy.music.audio.DezzyEqManager.setAtmosphere(reverbDamping = v) },
                    )
                }
            }
        },
        dismissButton = {
            if (atm.isActive) {
                TextButton(
                    onClick = { com.dezzy.music.audio.DezzyEqManager.setAtmosphere(0f, 0f) },
                ) {
                    Text("Restaurar")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Listo")
            }
        },
    )
}

@Composable
private fun AtmosphereSlider(
    title: String,
    valueLabel: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        )
    }
}