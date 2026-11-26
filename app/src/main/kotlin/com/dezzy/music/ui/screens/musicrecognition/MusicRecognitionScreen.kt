/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.dezzy.music.ui.screens.musicrecognition

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import com.dezzy.music.ui.component.glass.DezzyAssistChip as AssistChip
import androidx.compose.material3.AssistChipDefaults
import com.dezzy.music.ui.component.glass.DezzyButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import com.dezzy.music.ui.component.glass.DezzyFilledTonalButton as FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.dezzy.music.ui.component.ConnectedButtonShapes
import com.dezzy.music.ui.component.StandardToggleButton
import com.dezzy.music.ui.component.ToggleColors
import com.dezzy.music.ui.component.glass.DezzyOutlinedButton as OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.window.core.layout.WindowSizeClass
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.constants.EnableRecognitionBubbleKey
import com.dezzy.music.constants.RecognitionAudioSource
import com.dezzy.music.constants.RecognitionAudioSourceKey
import com.dezzy.music.models.toMediaMetadata
import com.dezzy.music.playback.queues.YouTubeQueue
import com.dezzy.music.recognition.MusicRecognitionEngine
import com.dezzy.music.recognition.RecognitionBubbleService
import com.dezzy.music.recognition.RecognitionCapturePhase
import com.dezzy.music.recognition.RecognitionOutcome
import com.dezzy.music.shazamkit.models.RecognitionResult
import com.dezzy.music.ui.component.glass.DezzyGlassContainer
import com.dezzy.music.ui.component.glass.DezzySingleChoiceSegmentedRow
import com.dezzy.music.ui.component.glass.DezzySwitch
import com.dezzy.music.ui.theme.NothingDotRing
import com.dezzy.music.ui.theme.NothingVermilion
import com.dezzy.music.ui.theme.isCustomStyledTheme
import com.dezzy.music.ui.theme.isNothingTheme
import com.dezzy.music.ui.utils.appBarScrollBehavior
import com.dezzy.music.utils.rememberEnumPreference
import com.dezzy.music.utils.rememberPreference
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import com.dezzy.music.ui.component.glass.DezzyTextButton as TextButton
import androidx.compose.ui.text.style.TextAlign

@SuppressLint("LocalContextGetResourceValueCall", "UnrememberedGetBackStackEntry")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicRecognitionScreen(
    navController: NavHostController,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current

    var state by remember { mutableStateOf<MusicRecognitionState>(MusicRecognitionState.Ready) }
    var recognitionJob by remember { mutableStateOf<Job?>(null) }
    val (enableRecognitionBubble, onEnableRecognitionBubbleChange) = rememberPreference(
        EnableRecognitionBubbleKey,
        defaultValue = false,
    )
    val (recognitionAudioSource, onRecognitionAudioSourceChange) = rememberEnumPreference(
        RecognitionAudioSourceKey,
        defaultValue = RecognitionAudioSource.MICROPHONE,
    )
    // Historial de reconocimientos: se lee reactivo para que aparezca al instante
    // la coincidencia que se acaba de guardar.
    val history by RecognitionHistory.flow(context).collectAsStateWithLifecycle(initialValue = emptyList())

    // Resuelve la coincidencia en YouTube Music y la reproduce en Dezzy. Si no se
    // encuentra, cae a la búsqueda para que el usuario no quede sin nada.
    fun playInApp(title: String, artist: String) {
        val connection = playerConnection
        if (connection == null) {
            navController.navigate("search/${Uri.encode("$title $artist".trim())}")
            return
        }
        scope.launch {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val song = MusicRecognitionEngine.resolveSongOnYouTube(title, artist)
            if (song != null) {
                connection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
            } else {
                Toast.makeText(context, context.getString(R.string.music_recognition_not_on_youtube), Toast.LENGTH_SHORT).show()
                navController.navigate("search/${Uri.encode("$title $artist".trim())}")
            }
        }
    }
    val backStackEntry =
        remember(navController) { navController.getBackStackEntry(MusicRecognitionRoute) }
    val autoStartRequestId by backStackEntry.savedStateHandle
        .getStateFlow(MusicRecognitionAutoStartRequestKey, 0L)
        .collectAsStateWithLifecycle()

    val strings =
        remember {
            MusicRecognitionStrings(
                signatureFailed = context.getString(R.string.music_recognition_signature_failed),
                noMatchFallback = context.getString(R.string.music_recognition_no_match),
                recognitionFailedFallback = context.getString(R.string.music_recognition_recognition_failed),
            )
        }

    val overlayPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Settings.canDrawOverlays(context)) {
                onEnableRecognitionBubbleChange(true)
                RecognitionBubbleService.startOverlay(context)
            } else {
                onEnableRecognitionBubbleChange(false)
            }
        }

    fun toggleRecognitionBubble(enabled: Boolean) {
        if (enabled && !Settings.canDrawOverlays(context)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            overlayPermissionLauncher.launch(intent)
            onEnableRecognitionBubbleChange(false)
        } else {
            onEnableRecognitionBubbleChange(enabled)
            if (enabled) {
                RecognitionBubbleService.startOverlay(context)
            } else {
                RecognitionBubbleService.stop(context)
            }
        }
    }

    val requestPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchRecognition(
                    scope = scope,
                    strings = strings,
                    onState = { state = it },
                    onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onSearch = { query -> navController.navigate("search/${Uri.encode(query)}") },
                    onReplaceJob = {
                        recognitionJob?.cancel()
                        recognitionJob = it
                    },
                )
            } else {
                state = MusicRecognitionState.PermissionRequired
            }
        }

    fun cancelRecognition() {
        recognitionJob?.cancel()
        recognitionJob = null
        state = MusicRecognitionState.Ready
    }

    fun startOrRequestPermission() {
        val permission =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        if (permission) {
            launchRecognition(
                scope = scope,
                strings = strings,
                onState = { state = it },
                onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                onSearch = { query -> navController.navigate("search/${Uri.encode(query)}") },
                onReplaceJob = {
                    recognitionJob?.cancel()
                    recognitionJob = it
                },
            )
        } else {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(Unit) {
        onDispose { recognitionJob?.cancel() }
    }

    LaunchedEffect(autoStartRequestId) {
        if (autoStartRequestId == 0L) return@LaunchedEffect
        backStackEntry.savedStateHandle[MusicRecognitionAutoStartRequestKey] = 0L
        startOrRequestPermission()
    }

    // Cada coincidencia nueva se archiva en el historial (una sola vez por
    // resultado, de ahí la clave sobre el trackId).
    val successResult = (state as? MusicRecognitionState.Success)?.result
    LaunchedEffect(successResult?.trackId) {
        successResult?.let { RecognitionHistory.add(context, it) }
    }

    val scrollBehavior = appBarScrollBehavior()
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val useWideContent =
        windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.music_recognition)) },
                navigationIcon = {
                    Surface(
                        modifier =
                            Modifier
                                .padding(horizontal = 8.dp)
                                .size(40.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = navController::navigateUp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.arrow_back),
                                contentDescription = stringResource(R.string.back_button_desc),
                            )
                        }
                    }
                },
                colors =
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                scrollBehavior = scrollBehavior,
            )
        },
        containerColor = Color.Transparent,
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) { padding ->
        val primary = MaterialTheme.colorScheme.primary
        val tertiary = MaterialTheme.colorScheme.tertiary
        val gradient =
            remember(primary, tertiary) {
                listOf(
                    primary.copy(alpha = 0.35f),
                    tertiary.copy(alpha = 0.18f),
                    Color.Transparent,
                )
            }
        val backgroundBrush =
            remember(gradient) {
                Brush.radialGradient(
                    colors = gradient,
                    center = Offset(0.58f, 0.28f),
                    radius = 1100f,
                )
            }

        val isStyled = isCustomStyledTheme()
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(if (isStyled) Modifier else Modifier.background(backgroundBrush))
                    .padding(padding)
                    .statusBarsPadding(),
        ) {
            val scrollState = rememberScrollState()
            val contentWidthModifier =
                if (useWideContent) {
                    Modifier.widthIn(max = 720.dp)
                } else {
                    Modifier
                }

            Column(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .then(contentWidthModifier)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(24.dp))

                AnimatedContent(
                    targetState = state,
                    transitionSpec = {
                        (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.98f))
                            .togetherWith(fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 1.02f))
                    },
                    label = "stateContent",
                ) { target ->
                    when (target) {
                        is MusicRecognitionState.Success -> {
                            ResultFirstSheet(
                                result = target.result,
                                isWide = useWideContent,
                                onPlay = { playInApp(target.result.title, target.result.artist) },
                                onSearch = {
                                    val query =
                                        "${target.result.title} ${target.result.artist}".trim()
                                    navController.navigate("search/${Uri.encode(query)}")
                                },
                                onShare = { shareRecognition(context, target.result) },
                                onListenAgain = { startOrRequestPermission() },
                            )
                        }
                        else -> {
                            RecognitionListenPane(
                                state = target,
                                history = history,
                                enableRecognitionBubble = enableRecognitionBubble,
                                recognitionAudioSource = recognitionAudioSource,
                                onToggleRecognitionBubble = ::toggleRecognitionBubble,
                                onAudioSourceChange = onRecognitionAudioSourceChange,
                                onStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    startOrRequestPermission()
                                },
                                onCancel = ::cancelRecognition,
                                onRequestPermission = {
                                    requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onHistoryPlay = { entry -> playInApp(entry.title, entry.artist) },
                                onHistoryClear = { scope.launch { RecognitionHistory.clear(context) } },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun RecognitionListenPane(
    state: MusicRecognitionState,
    history: List<RecognitionEntry>,
    enableRecognitionBubble: Boolean,
    recognitionAudioSource: RecognitionAudioSource,
    onToggleRecognitionBubble: (Boolean) -> Unit,
    onAudioSourceChange: (RecognitionAudioSource) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onRequestPermission: () -> Unit,
    onHistoryPlay: (RecognitionEntry) -> Unit,
    onHistoryClear: () -> Unit,
) {
    val isListening = state is MusicRecognitionState.Listening
    val isProcessing = state is MusicRecognitionState.Processing
    val isBusy = isListening || isProcessing

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IdleHeader()

        Spacer(modifier = Modifier.height(28.dp))

        ListeningOrb(
            modifier = Modifier.size(260.dp),
            isActive = isListening,
            isProcessing = isProcessing,
            onClick = onStart,
        )

        Spacer(modifier = Modifier.height(26.dp))

        AnimatedContent(
            targetState = state,
            transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(120))) },
            label = "statusContent",
        ) { target ->
            when (target) {
                MusicRecognitionState.Ready -> {
                    StatusPill(
                        label = stringResource(R.string.music_recognition_tap_to_listen),
                        iconRes = R.drawable.mic,
                    )
                }

                MusicRecognitionState.Listening -> {
                    StatusPill(
                        label = stringResource(R.string.music_recognition_listening),
                        iconRes = R.drawable.listening,
                    )
                }

                MusicRecognitionState.Processing -> {
                    StatusPill(
                        label = stringResource(R.string.music_recognition_processing),
                        iconRes = R.drawable.cached,
                    )
                }

                MusicRecognitionState.PermissionRequired -> {
                    PermissionCard(onAllow = onRequestPermission)
                }

                is MusicRecognitionState.NoMatch -> {
                    FailureCard(
                        title = stringResource(R.string.music_recognition_no_match),
                        message = target.message,
                        actionLabel = stringResource(R.string.music_recognition_listen_again),
                        onAction = onStart,
                    )
                }

                is MusicRecognitionState.Error -> {
                    FailureCard(
                        title = stringResource(R.string.music_recognition_error),
                        message = target.message,
                        actionLabel = stringResource(R.string.music_recognition_listen_again),
                        onAction = onStart,
                    )
                }

                is MusicRecognitionState.Success -> Unit
            }
        }

        AnimatedVisibility(
            visible = isBusy,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(120)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(36.dp))
            }
        }

        AnimatedVisibility(
            visible = isListening,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(120)),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .padding(top = 16.dp)
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.cancel))
            }
        }

        // Burbuja flotante y escucha en segundo plano (sin salir de TikTok / Instagram / YouTube).
        if (!isBusy) {
            Spacer(modifier = Modifier.height(20.dp))
            RecognitionBubbleControlCard(
                enabled = enableRecognitionBubble,
                source = recognitionAudioSource,
                onToggle = onToggleRecognitionBubble,
                onSourceChange = onAudioSourceChange,
            )
        }

        // Historial: solo cuando no está trabajando, para no distraer del orbe.
        AnimatedVisibility(
            visible = !isBusy && state is MusicRecognitionState.Ready && history.isNotEmpty(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(120)),
        ) {
            RecognitionHistorySection(
                history = history,
                onPlay = onHistoryPlay,
                onClear = onHistoryClear,
            )
        }
    }
}

@Composable
private fun RecognitionBubbleControlCard(
    enabled: Boolean,
    source: RecognitionAudioSource,
    onToggle: (Boolean) -> Unit,
    onSourceChange: (RecognitionAudioSource) -> Unit,
) {
    DezzyGlassContainer(
        prominent = enabled && isCustomStyledTheme(),
        tintColor = if (enabled && isNothingTheme()) NothingVermilion else Color.Unspecified,
        useBackdrop = true,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            color = if (isCustomStyledTheme()) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.motion_photos_on),
                        contentDescription = null,
                        tint = if (enabled && isNothingTheme()) NothingVermilion else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.music_recognition_bubble),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(
                                if (enabled) R.string.music_recognition_bubble_active
                                else R.string.music_recognition_bubble_desc,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DezzySwitch(
                        checked = enabled,
                        onCheckedChange = onToggle,
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val micLabel = stringResource(R.string.music_recognition_source_mic)
                    val internalLabel = stringResource(R.string.music_recognition_source_internal)
                    val items = listOf(
                        RecognitionAudioSource.MICROPHONE,
                        RecognitionAudioSource.INTERNAL_AUDIO,
                    )
                    DezzySingleChoiceSegmentedRow(
                        items = items,
                        selected = source,
                        onSelect = onSourceChange,
                        label = { item ->
                            when (item) {
                                RecognitionAudioSource.MICROPHONE -> micLabel
                                RecognitionAudioSource.INTERNAL_AUDIO -> internalLabel
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Carrusel de reconocimientos recientes; tocar uno lo reproduce en Dezzy. */
@Composable
private fun RecognitionHistorySection(
    history: List<RecognitionEntry>,
    onPlay: (RecognitionEntry) -> Unit,
    onClear: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 28.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.music_recognition_recent),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClear) {
                Text(stringResource(R.string.clear))
            }
        }
        LazyRow(
            contentPadding = PaddingValues(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(history, key = { "${it.title}_${it.artist}_${it.recognizedAt}" }) { entry ->
                RecognitionHistoryCard(entry = entry, onClick = { onPlay(entry) })
            }
        }
    }
}

@Composable
private fun RecognitionHistoryCard(entry: RecognitionEntry, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(112.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CoverArt(coverUrl = entry.coverUrl, modifier = Modifier.size(112.dp))
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = entry.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private sealed interface MusicRecognitionState {
    data object Ready : MusicRecognitionState
    data object Listening : MusicRecognitionState
    data object Processing : MusicRecognitionState
    data object PermissionRequired : MusicRecognitionState
    data class Success(val result: RecognitionResult) : MusicRecognitionState
    data class NoMatch(val message: String) : MusicRecognitionState
    data class Error(val message: String) : MusicRecognitionState
}

@Immutable
private data class MusicRecognitionStrings(
    val signatureFailed: String,
    val noMatchFallback: String,
    val recognitionFailedFallback: String,
)

private fun launchRecognition(
    scope: CoroutineScope,
    strings: MusicRecognitionStrings,
    onState: (MusicRecognitionState) -> Unit,
    onHaptic: () -> Unit,
    onSearch: (String) -> Unit,
    onReplaceJob: (Job) -> Unit,
) {
    onReplaceJob(
        scope.launch {
            runRecognitionFlow(
                strings = strings,
                onState = onState,
                onHaptic = onHaptic,
                onSearch = onSearch,
            )
        },
    )
}

private suspend fun runRecognitionFlow(
    strings: MusicRecognitionStrings,
    onState: (MusicRecognitionState) -> Unit,
    onHaptic: () -> Unit,
    onSearch: (String) -> Unit,
) {
    onHaptic()
    onState(MusicRecognitionState.Listening)

    val outcome =
        MusicRecognitionEngine.recognizeFromMicrophone(
            onPhase = { phase ->
                onState(
                    if (phase == RecognitionCapturePhase.PROCESSING) {
                        MusicRecognitionState.Processing
                    } else {
                        MusicRecognitionState.Listening
                    },
                )
            },
        )

    when (outcome) {
        is RecognitionOutcome.Success -> onState(MusicRecognitionState.Success(outcome.result))
        is RecognitionOutcome.NoMatch -> onState(MusicRecognitionState.NoMatch(outcome.message.ifEmpty { strings.noMatchFallback }))
        RecognitionOutcome.SignatureFailed -> onState(MusicRecognitionState.Error(strings.signatureFailed))
        RecognitionOutcome.PermissionDenied -> onState(MusicRecognitionState.PermissionRequired)
        RecognitionOutcome.SilentInternalAudio -> onState(MusicRecognitionState.NoMatch(strings.noMatchFallback))
        is RecognitionOutcome.Error -> onState(MusicRecognitionState.Error(outcome.message.ifEmpty { strings.recognitionFailedFallback }))
    }
}

/** Comparte el resultado por el selector del sistema (enlace de Shazam si lo hay). */
private fun shareRecognition(context: android.content.Context, result: RecognitionResult) {
    val text = buildString {
        append(result.title)
        append(" — ")
        append(result.artist)
        result.shazamUrl?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
}

private fun buildMetadata(result: RecognitionResult): String {
    val pieces =
        listOfNotNull(
            result.album?.takeIf { it.isNotBlank() },
            result.genre?.takeIf { it.isNotBlank() },
            result.releaseDate?.takeIf { it.isNotBlank() },
        )
    return pieces.joinToString(" • ")
}

@Composable
private fun IdleHeader() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.music_recognition),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.music_recognition_tap_to_listen),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ResultFirstSheet(
    result: RecognitionResult,
    isWide: Boolean,
    onPlay: () -> Unit,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onListenAgain: () -> Unit,
) {
    val context = LocalContext.current
    val cover = result.coverArtHqUrl ?: result.coverArtUrl
    val metadata =
        remember(result.album, result.genre, result.releaseDate) { buildMetadata(result) }
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val heroColors =
        remember(primary, tertiary, surfaceContainerHigh) {
            listOf(
                primary.copy(alpha = 0.34f),
                tertiary.copy(alpha = 0.22f),
                surfaceContainerHigh,
            )
        }
    val heroBrush = remember(heroColors) { Brush.verticalGradient(colors = heroColors) }
    val coverSize = if (isWide) 136.dp else 118.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors =
                CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
        ) {
            Column {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(heroBrush)
                            .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CoverArt(
                        coverUrl = cover,
                        modifier = Modifier.size(coverSize),
                    )

                    Column(modifier = Modifier.weight(1f, fill = true)) {
                        Text(
                            text = result.title,
                            style = if (isWide) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = result.artist,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (metadata.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            StatusPill(label = metadata, iconRes = R.drawable.info)
                        }
                    }
                }

                Column(modifier = Modifier.padding(18.dp)) {
                    FlowChips(
                        album = result.album,
                        genre = result.genre,
                        releaseDate = result.releaseDate,
                        isrc = result.isrc,
                    )

                    if (!result.shazamUrl.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(result.shazamUrl)),
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.link),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(stringResource(R.string.music_recognition_open_shazam))
                        }
                    }

                    ResultDetailSections(result = result)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        SuccessActions(
            onPlay = onPlay,
            onSearch = onSearch,
            onShare = onShare,
            onListenAgain = onListenAgain,
        )
    }
}

@Composable
private fun ResultDetailSections(
    result: RecognitionResult,
) {
    val lyrics =
        remember(result.lyrics) {
            result.lyrics
                ?.takeIf { it.isNotEmpty() }
                ?.take(6)
                ?.joinToString("\n")
        }
    val label = remember(result.label) { result.label?.takeIf { it.isNotBlank() } }

    if (!lyrics.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(16.dp))
        ResultInfoBlock(
            iconRes = R.drawable.lyrics,
            title = stringResource(R.string.music_recognition_lyrics_preview),
            body = lyrics,
            maxLines = 6,
        )
    }

    if (label != null) {
        Spacer(modifier = Modifier.height(12.dp))
        ResultInfoBlock(
            iconRes = R.drawable.info,
            title = label,
            body = label,
            maxLines = 1,
            showTitleBody = false,
        )
    }
}

@Composable
private fun ResultInfoBlock(
    iconRes: Int,
    title: String,
    body: String,
    maxLines: Int,
    showTitleBody: Boolean = true,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showTitleBody) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ListeningOrb(
    modifier: Modifier,
    isActive: Boolean,
    isProcessing: Boolean,
    onClick: () -> Unit,
) {
    val ringProgress: Float
    val ringProgress2: Float
    if (isActive) {
        val infinite = rememberInfiniteTransition(label = "orbPulse")
        val animatedRingProgress by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(animation = tween(1700, easing = LinearEasing)),
            label = "ring1",
        )
        val animatedRingProgress2 by infinite.animateFloat(
            initialValue = 0.25f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(animation = tween(2100, easing = LinearEasing)),
            label = "ring2",
        )
        ringProgress = animatedRingProgress
        ringProgress2 = animatedRingProgress2
    } else {
        ringProgress = 0f
        ringProgress2 = 0f
    }

    val orbScale by animateFloatAsState(
        targetValue = if (isActive) 1.03f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "orbScale",
    )

    val baseColor =
        if (isProcessing) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh

    val container =
        remember(baseColor, surfaceContainerHigh) {
            Brush.radialGradient(
                colors =
                    listOf(
                        baseColor.copy(alpha = 0.42f),
                        baseColor.copy(alpha = 0.16f),
                        surfaceContainerHigh.copy(alpha = 0.9f),
                    ),
            )
        }
    val density = LocalDensity.current
    val ringStrokeWidth = remember(density) { with(density) { 10.dp.toPx() } }
    val ringStroke =
        remember(ringStrokeWidth) { Stroke(width = ringStrokeWidth, cap = StrokeCap.Round) }

    Box(
        modifier =
            modifier
                .scale(orbScale)
                .clip(CircleShape)
                .background(container)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val isNothing = isNothingTheme()
        if (isNothing) {
            NothingDotRing(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                isPlaying = isActive || isProcessing,
                ringCount = 5,
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)

                if (isActive) {
                    drawRing(center, r, ringProgress, baseColor, ringStroke)
                    drawRing(center, r, ringProgress2, baseColor.copy(alpha = 0.85f), ringStroke)
                }

                val glow = baseColor.copy(alpha = if (isActive) 0.22f else 0.12f)
                drawCircle(glow, radius = r * 0.88f, center = center)
                drawCircle(Color.Black.copy(alpha = 0.06f), radius = r * 0.78f, center = center)
            }
        }

        val icon =
            when {
                isProcessing -> R.drawable.cached
                isActive -> R.drawable.listening
                else -> R.drawable.mic
            }

        val iconAlpha by animateFloatAsState(
            targetValue = if (isProcessing) 0.9f else 1f,
            animationSpec = tween(180),
            label = "iconAlpha",
        )

        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier
                .size(54.dp)
                .alpha(iconAlpha),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun DrawScope.drawRing(
    center: Offset,
    baseRadius: Float,
    progress: Float,
    color: Color,
    stroke: Stroke,
) {
    val p = progress.coerceIn(0f, 1f)
    val radius = baseRadius * (0.62f + 0.55f * p)
    val alpha = (1f - p) * 0.55f
    drawCircle(
        color = color.copy(alpha = alpha),
        radius = radius,
        center = center,
        style = stroke,
    )
}

@Composable
private fun StatusPill(
    label: String,
    iconRes: Int,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PermissionCard(
    onAllow: () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = stringResource(R.string.music_recognition_permission_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.music_recognition_permission_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onAllow,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                Text(stringResource(R.string.music_recognition_permission_action))
            }
        }
    }
}

@Composable
private fun FailureCard(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (message.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            FilledTonalButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun SuccessActions(
    onPlay: () -> Unit,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onListenAgain: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Acción principal: reproducir la coincidencia en Dezzy.
        Button(
            onClick = onPlay,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.play),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.music_recognition_play_in_app),
                fontWeight = FontWeight.SemiBold,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ConnectedButtonShapes.SpaceBetween),
        ) {
            SecondaryAction(
                iconRes = R.drawable.replay,
                label = stringResource(R.string.music_recognition_listen_again),
                onClick = onListenAgain,
                modifier = Modifier.weight(1f),
                shapes = ConnectedButtonShapes.Leading,
            )
            SecondaryAction(
                iconRes = R.drawable.share,
                label = stringResource(R.string.share),
                onClick = onShare,
                modifier = Modifier.weight(1f),
                shapes = ConnectedButtonShapes.Middle,
            )
            SecondaryAction(
                iconRes = R.drawable.search,
                label = stringResource(R.string.search),
                onClick = onSearch,
                modifier = Modifier.weight(1f),
                shapes = ConnectedButtonShapes.Trailing,
            )
        }
    }
}

@Composable
private fun SecondaryAction(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shapes: androidx.compose.ui.graphics.Shape,
) {
    StandardToggleButton(
        checked = false,
        onCheckedChange = { onClick() },
        modifier = modifier.heightIn(min = 48.dp),
        shape = shapes,
        colors = ToggleColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
        )
    }
}

@Composable
private fun CoverArt(
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model =
                    ImageRequest.Builder(context)
                        .data(coverUrl)
                        .allowHardware(false)
                        .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun FlowChips(
    album: String?,
    genre: String?,
    releaseDate: String?,
    isrc: String?,
) {
    val items =
        remember(album, genre, releaseDate, isrc) {
            buildList {
                album?.takeIf { it.isNotBlank() }?.let { add(ChipData(R.drawable.album, it)) }
                genre?.takeIf { it.isNotBlank() }?.let { add(ChipData(R.drawable.info, it)) }
                releaseDate?.takeIf { it.isNotBlank() }?.let { add(ChipData(R.drawable.calendar_today, it)) }
                isrc?.takeIf { it.isNotBlank() }?.let { add(ChipData(R.drawable.link, it)) }
            }
        }

    if (items.isEmpty()) return

    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { chip ->
            AssistChip(
                onClick = {},
                label = {
                    Text(
                        text = chip.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(chip.iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                colors =
                    AssistChipDefaults.assistChipColors(
                        containerColor = containerColor,
                        labelColor = labelColor,
                        leadingIconContentColor = labelColor,
                    ),
                border = null,
            )
        }
    }
}

@Immutable
private data class ChipData(
    val iconRes: Int,
    val label: String,
)

const val MusicRecognitionRoute = "music_recognition"
const val ACTION_MUSIC_RECOGNITION = "moe.koiverse.archivetune.action.MUSIC_RECOGNITION"
const val MusicRecognitionAutoStartRequestKey = "music_recognition_auto_start_request"

fun NavHostController.openMusicRecognition(
    autoStartRequestId: Long = System.currentTimeMillis(),
) {
    val currentRoute = currentDestination?.route
    if (currentRoute != MusicRecognitionRoute && !popBackStack(
            MusicRecognitionRoute,
            inclusive = false
        )
    ) {
        navigate(MusicRecognitionRoute) {
            launchSingleTop = true
        }
    }

    getBackStackEntry(MusicRecognitionRoute).savedStateHandle[MusicRecognitionAutoStartRequestKey] =
        autoStartRequestId
}