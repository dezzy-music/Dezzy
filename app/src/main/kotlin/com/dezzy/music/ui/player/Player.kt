@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */



package com.dezzy.music.ui.player

import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.border
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.dezzy.music.ui.component.glass.DezzyOutlinedButton as OutlinedButton
import com.dezzy.music.ui.component.glass.DezzyOutlinedIconButton as OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dezzy.music.ui.component.glass.DezzyTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.dezzy.music.constants.ThumbnailCornerRadiusKey
import com.dezzy.music.constants.HideStatusBarOnFullscreenKey
import com.dezzy.music.constants.ShowCodecOnPlayerKey
import com.dezzy.music.utils.rememberPreference
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.focusable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.C
import androidx.media3.common.Player.STATE_BUFFERING
import androidx.media3.common.Player.STATE_READY
import androidx.palette.graphics.Palette
import androidx.navigation.NavController
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.dezzy.music.R
import com.dezzy.music.LocalDownloadUtil
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.constants.DarkModeKey
import com.dezzy.music.constants.PlayerDesignStyle
import com.dezzy.music.constants.PlayerDesignStyleKey
import com.dezzy.music.constants.PlayerTipsShownKey
import com.dezzy.music.constants.KeepPlayerScreenAwakeKey
import com.dezzy.music.constants.UseNewMiniPlayerDesignKey
import com.dezzy.music.constants.PlayerBackgroundStyle
import com.dezzy.music.constants.PlayerBackgroundStyleKey
import com.dezzy.music.constants.PlayerCustomImageUriKey
import com.dezzy.music.constants.PlayerCustomBlurKey
import com.dezzy.music.constants.PlayerCustomContrastKey
import com.dezzy.music.constants.PlayerCustomBrightnessKey
import com.dezzy.music.constants.DisableBlurKey
import com.dezzy.music.constants.PlayerButtonsStyle
import com.dezzy.music.constants.PlayerButtonsStyleKey
import com.dezzy.music.ui.theme.PlayerColorExtractor
import com.dezzy.music.ui.theme.LocalLiquidGlassBackdrop
import com.dezzy.music.ui.theme.isLiquidGlassTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.dezzy.music.constants.QueuePeekHeight
import com.dezzy.music.constants.SliderStyle
import com.dezzy.music.constants.SliderStyleKey
import com.dezzy.music.extensions.togglePlayPause
import com.dezzy.music.extensions.metadata
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.ui.component.BottomSheet
import com.dezzy.music.ui.component.BottomSheetState
import com.dezzy.music.ui.component.LocalBottomSheetPageState
import com.dezzy.music.ui.component.LocalMenuState
import com.dezzy.music.ui.component.rememberBottomSheetState
import com.dezzy.music.ui.menu.PlayerMenu
import com.dezzy.music.ui.screens.settings.DarkMode
import com.dezzy.music.ui.utils.ShowMediaInfo
import com.dezzy.music.utils.makeTimeString
import com.dezzy.music.utils.rememberEnumPreference
import com.dezzy.music.utils.rememberPreference
import androidx.datastore.preferences.core.booleanPreferencesKey
import coil3.compose.AsyncImage
import com.dezzy.music.constants.AodAutoActivationKey
import com.dezzy.music.constants.AodFullscreenKey
import com.dezzy.music.constants.BlurRadiusKey
import com.dezzy.music.constants.SeekExtraSeconds
import com.dezzy.music.ui.component.COLLAPSED_ANCHOR
import com.skydoves.cloudy.cloudy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong


private const val SeekbarSettleToleranceMs = 1_500L
private const val V7BackdropBlurHeightFraction = 0.54f // The height of the blur layout in PlayerDesignStyle V7

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetPlayer(
    state: BottomSheetState,
    navController: NavController,
    lyricsSyncOffset: Int,
    modifier: Modifier = Modifier,
    pureBlack: Boolean,
    hideCollapsedBar: Boolean = false,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        timber.log.Timber.tag("BottomSheetPlayerDiag").d("Mounted BottomSheetPlayer")
    }
    val context = LocalContext.current
    val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val menuState = LocalMenuState.current

    val bottomSheetPageState = LocalBottomSheetPageState.current

    val playerConnection = LocalPlayerConnection.current ?: return

    val playerDesignStyle by rememberEnumPreference(
        key = PlayerDesignStyleKey,
        defaultValue = PlayerDesignStyle.V2
    )

    val playerBackground by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = PlayerBackgroundStyle.DEFAULT
    )

    // Custom background preferences (image + effects)
    val (playerCustomImageUri) = rememberPreference(PlayerCustomImageUriKey, "")
    val (playerCustomBlur) = rememberPreference(PlayerCustomBlurKey, 0f)
    val (playerCustomContrast) = rememberPreference(PlayerCustomContrastKey, 1f)
    val (playerCustomBrightness) = rememberPreference(PlayerCustomBrightnessKey, 1f)

    val (disableBlur) = rememberPreference(DisableBlurKey, false)
    val (blurRadius) = rememberPreference(BlurRadiusKey, 36f)
    val (showCodecOnPlayer) = rememberPreference(ShowCodecOnPlayerKey, true)
    val (hideStatusBarOnFullscreen) = rememberPreference(HideStatusBarOnFullscreenKey, false)
    val (incrementalSeekSkipEnabled) = rememberPreference(SeekExtraSeconds, defaultValue = false)
    var keyboardSkipMultiplier by remember { mutableStateOf(1) }
    var lastKeyboardTapTime by remember { mutableLongStateOf(0L) }



    val (aodAutoTimeoutSeconds) = rememberPreference(AodAutoActivationKey, 30)

    val (keepPlayerScreenAwake) = rememberPreference(KeepPlayerScreenAwakeKey, defaultValue = false)

    DisposableEffect(state.isExpanded, keepPlayerScreenAwake) {
        val window = (context as? android.app.Activity)?.window
        if (state.isExpanded && keepPlayerScreenAwake) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isAodActive by remember { mutableStateOf(false) }

    fun resetAodTimer() {
        lastInteractionTime = System.currentTimeMillis()
        if (isAodActive) {
            isAodActive = false
        }
    }
    LaunchedEffect(aodAutoTimeoutSeconds, state.isExpanded, lastInteractionTime, isAodActive) {
        if (aodAutoTimeoutSeconds > 0 && state.isExpanded && !isAodActive) {
            delay(100L)
            while (isActive) {
                delay(100L)  // ← Cambiado de 500ms a 100ms (más suave)
                val elapsedSeconds = (System.currentTimeMillis() - lastInteractionTime) / 1000f  // ← Usar Float
                if (elapsedSeconds >= aodAutoTimeoutSeconds) {
                    isAodActive = true
                    navController.navigate("always_on_display") {
                        launchSingleTop = true
                    }
                    break
                }
            }
        }
    }

    val playerButtonsStyle by rememberEnumPreference(
        key = PlayerButtonsStyleKey,
        defaultValue = PlayerButtonsStyle.DEFAULT
    )

    val djViewModel = com.dezzy.music.LocalDjViewModel.current
    val djUiState by (djViewModel?.uiState ?: kotlinx.coroutines.flow.MutableStateFlow(com.dezzy.music.ui.screens.DJUiState.IDLE)).collectAsState()
    val isUserTyping by (djViewModel?.isUserTyping ?: kotlinx.coroutines.flow.MutableStateFlow(false)).collectAsState()
    val isDjTalking = (djUiState == com.dezzy.music.ui.screens.DJUiState.SPEAKING || djUiState == com.dezzy.music.ui.screens.DJUiState.GENERATING || isUserTyping)

    val isSystemInDarkTheme = isSystemInDarkTheme()
    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val useDarkTheme = remember(darkTheme, isSystemInDarkTheme) {
        if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
    }
    val onBackgroundColor = when (playerBackground) {
        PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.secondary
        else ->
            if (useDarkTheme)
                MaterialTheme.colorScheme.onSurface
            else
                MaterialTheme.colorScheme.onPrimary
    }
    val useBlackBackground =
        remember(isSystemInDarkTheme, darkTheme, pureBlack) {
            val useDarkTheme =
                if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
            useDarkTheme && pureBlack
        }
    val backgroundColor = if (useBlackBackground && state.value > state.collapsedBound) {
        val progress = ((state.value - state.collapsedBound) / (state.expandedBound - state.collapsedBound))
            .coerceIn(0f, 1f)
        Color.Black.copy(alpha = progress)
    } else {
        val progress = ((state.value - state.collapsedBound) / (state.expandedBound - state.collapsedBound))
            .coerceIn(0f, 1f)
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = progress)
    }

    val playbackState by playerConnection.playbackState.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    // Optimista: ver PlayerConnection.currentSongLiked.
    val currentSongLiked by playerConnection.currentSongLiked.collectAsState()
    val currentFormat by playerConnection.currentFormat.collectAsState(initial = null)
    val queueWindows by playerConnection.queueWindows.collectAsState()
    val currentWindowIndex by playerConnection.currentWindowIndex.collectAsState()
    val playerVolume = playerConnection.service.playerVolume.collectAsState()

    val repeatMode by playerConnection.repeatMode.collectAsState()

    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()

    val sliderStyle by rememberEnumPreference(SliderStyleKey, SliderStyle.Standard)

    var position by rememberSaveable(mediaMetadata?.id) {
        mutableLongStateOf(playerConnection.player.currentPosition)
    }
    var duration by rememberSaveable(mediaMetadata?.id) {
        mutableLongStateOf(playerConnection.player.duration)
    }
    var sliderPosition by remember(mediaMetadata?.id) {
        mutableStateOf<Long?>(null)
    }
    var isUserSeeking by remember(mediaMetadata?.id) {
        mutableStateOf(false)
    }

    // Track loading state: when buffering or when user is seeking
    val isLoading = playbackState == STATE_BUFFERING || sliderPosition != null

    var controlsFaded by remember { mutableStateOf(false) }
    LaunchedEffect(mediaMetadata?.id) {
        controlsFaded = false
    }

    var gradientColors by remember {
        mutableStateOf<List<Color>>(emptyList())
    }

    // Previous background states for smooth transitions
    var previousThumbnailUrl by remember { mutableStateOf<String?>(null) }
    var previousGradientColors by remember { mutableStateOf<List<Color>>(emptyList()) }

    // Cache for gradient colors to prevent re-extraction for same songs
    val gradientColorsCache = remember { mutableMapOf<String, List<Color>>() }



    // Default gradient colors for fallback
    val defaultGradientColors = listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surfaceVariant)
    val fallbackColor = MaterialTheme.colorScheme.surface.toArgb()

    // Update previous states when media changes
    LaunchedEffect(mediaMetadata?.id) {
        val currentThumbnail = mediaMetadata?.thumbnailUrl
        if (currentThumbnail != previousThumbnailUrl) {
            previousThumbnailUrl = currentThumbnail
            previousGradientColors = gradientColors
        }
    }

    LaunchedEffect(mediaMetadata?.id, playerBackground) {
        if (playerBackground == PlayerBackgroundStyle.GRADIENT || playerBackground == PlayerBackgroundStyle.COLORING || playerBackground == PlayerBackgroundStyle.BLUR_GRADIENT || playerBackground == PlayerBackgroundStyle.GLOW || playerBackground == PlayerBackgroundStyle.GLOW_ANIMATED) {
            val currentMetadata = mediaMetadata
            if (currentMetadata != null && currentMetadata.thumbnailUrl != null) {
                // Check cache first
                val cachedColors = gradientColorsCache[currentMetadata.id]
                if (cachedColors != null) {
                    gradientColors = cachedColors
                } else {
                    val request = ImageRequest.Builder(context)
                        .data(currentMetadata.thumbnailUrl)
                        .size(PlayerColorExtractor.Config.IMAGE_SIZE, PlayerColorExtractor.Config.IMAGE_SIZE)
                        .allowHardware(false)
                        .build()

                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            context.imageLoader.execute(request)
                        }
                    }.getOrNull()

                    if (result != null) {
                        val bitmap = result.image?.toBitmap()
                        if (bitmap != null) {
                            val palette = withContext(Dispatchers.Default) {
                                Palette.from(bitmap)
                                    .maximumColorCount(PlayerColorExtractor.Config.MAX_COLOR_COUNT)
                                    .resizeBitmapArea(PlayerColorExtractor.Config.BITMAP_AREA)
                                    .generate()
                            }

                            val extractedColors = PlayerColorExtractor.extractGradientColors(
                                palette = palette,
                                fallbackColor = fallbackColor
                            )

                            gradientColorsCache[currentMetadata.id] = extractedColors
                            gradientColors = extractedColors
                        } else {
                            gradientColors = defaultGradientColors
                        }
                    } else {
                        gradientColors = defaultGradientColors
                    }
                }
            } else {
                gradientColors = emptyList()
            }
        } else {
            gradientColors = emptyList()
        }
    }

    val changeBound = state.expandedBound / 3

    val TextBackgroundColor =
        if (playerDesignStyle == PlayerDesignStyle.V7) Color.White
        else when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.onBackground
            PlayerBackgroundStyle.BLUR -> Color.White
            PlayerBackgroundStyle.GRADIENT -> Color.White
            PlayerBackgroundStyle.COLORING -> Color.White
            PlayerBackgroundStyle.BLUR_GRADIENT -> Color.White
            PlayerBackgroundStyle.GLOW -> Color.White
            PlayerBackgroundStyle.GLOW_ANIMATED -> Color.White
            PlayerBackgroundStyle.CUSTOM -> Color.White
        }

    val icBackgroundColor =
        if (playerDesignStyle == PlayerDesignStyle.V7) Color.Black
        else when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.surface
            PlayerBackgroundStyle.BLUR -> Color.Black
            PlayerBackgroundStyle.GRADIENT -> Color.Black
            PlayerBackgroundStyle.COLORING -> Color.Black
            PlayerBackgroundStyle.BLUR_GRADIENT -> Color.Black
            PlayerBackgroundStyle.GLOW -> Color.Black
            PlayerBackgroundStyle.GLOW_ANIMATED -> Color.Black
            PlayerBackgroundStyle.CUSTOM -> Color.Black
        }

    val (textButtonColor, iconButtonColor) = when (playerButtonsStyle) {
        PlayerButtonsStyle.DEFAULT -> Pair(TextBackgroundColor, icBackgroundColor)
        PlayerButtonsStyle.SECONDARY -> Pair(
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.onSecondary
        )
    }.let { (tb, ib) ->
        if (playerDesignStyle == PlayerDesignStyle.V7) Pair(Color.White, Color.Black) else Pair(tb, ib)
    }

    val download by LocalDownloadUtil.current.getDownload(mediaMetadata?.id ?: "")
        .collectAsState(initial = null)

    val sleepTimerEnabled =
        remember(
            playerConnection.service.sleepTimer.triggerTime,
            playerConnection.service.sleepTimer.pauseWhenSongEnd
        ) {
            playerConnection.service.sleepTimer.isActive
        }

    var sleepTimerTimeLeft by remember {
        mutableLongStateOf(0L)
    }

    LaunchedEffect(sleepTimerEnabled) {
        if (sleepTimerEnabled) {
            while (isActive) {
                sleepTimerTimeLeft =
                    if (playerConnection.service.sleepTimer.pauseWhenSongEnd) {
                        playerConnection.player.duration - playerConnection.player.currentPosition
                    } else {
                        playerConnection.service.sleepTimer.triggerTime - System.currentTimeMillis()
                    }
                delay(1000L)
            }
        }
    }

    var showSleepTimerDialog by remember {
        mutableStateOf(false)
    }

    var sleepTimerValue by remember {
        mutableFloatStateOf(30f)
    }
    if (showSleepTimerDialog) {
        AlertDialog(
            properties = DialogProperties(usePlatformDefaultWidth = false),
            onDismissRequest = { showSleepTimerDialog = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.bedtime),
                    contentDescription = null
                )
            },
            title = { Text(stringResource(R.string.sleep_timer)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSleepTimerDialog = false
                        playerConnection.service.sleepTimer.start(sleepTimerValue.roundToInt())
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSleepTimerDialog = false },
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.minute,
                            sleepTimerValue.roundToInt(),
                            sleepTimerValue.roundToInt()
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                    )

                    Slider(
                        value = sleepTimerValue,
                        onValueChange = { sleepTimerValue = it },
                        valueRange = 5f..120f,
                        steps = (120 - 5) / 5 - 1,
                    )

                    OutlinedButton(
                        onClick = {
                            showSleepTimerDialog = false
                            playerConnection.service.sleepTimer.start(-1)
                        },
                    ) {
                        Text(stringResource(R.string.end_of_song))
                    }
                }
            },
        )
    }

    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }


    LaunchedEffect(mediaMetadata?.id, playbackState) {
        val startTime = SystemClock.elapsedRealtime()
        if (playbackState == STATE_READY) {
            while (isActive) {
                delay(100)
                val isTransitioning = playerConnection.player.currentMediaItem?.mediaId != mediaMetadata?.id
                val currentPlayerPosition = playerConnection.player.currentPosition
                val currentPlayerDuration = playerConnection.player.duration

                if (isTransitioning) {
                    val elapsedSinceStart = SystemClock.elapsedRealtime() - startTime
                    position = elapsedSinceStart
                    mediaMetadata?.let {
                        val metaDuration = it.duration.toLong() * 1000
                        duration = if (metaDuration > 0) metaDuration else 0L
                    }
                } else {
                    position = currentPlayerPosition
                    duration = currentPlayerDuration
                    if (!isUserSeeking) {
                        sliderPosition?.let { targetPosition ->
                            val clampedTargetPosition = when {
                                currentPlayerDuration > 0L && currentPlayerDuration != C.TIME_UNSET -> {
                                    targetPosition.coerceIn(0L, currentPlayerDuration)
                                }
                                else -> targetPosition.coerceAtLeast(0L)
                            }
                            if (abs(currentPlayerPosition - clampedTargetPosition) <= SeekbarSettleToleranceMs) {
                                sliderPosition = null
                            }
                        }
                    }
                }
            }
        } else {
            mediaMetadata?.let {
                val metaDuration = it.duration.toLong() * 1000
                duration = if (metaDuration > 0) metaDuration else 0L
            }
            val currentPlayerPosition = playerConnection.player.currentPosition
            if (sliderPosition == null && currentPlayerPosition > 0L) {
                position = currentPlayerPosition
            }
        }
    }

    val dynamicQueuePeekHeight =
        if (playerDesignStyle == PlayerDesignStyle.V5) {
            0.dp
        } else if (showCodecOnPlayer) {
            88.dp
        } else {
            QueuePeekHeight
        }

    val dismissedBound = dynamicQueuePeekHeight + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()

    // One-time guidance: quick tips the first time the full player is opened.
    val (playerTipsShown, setPlayerTipsShown) = rememberPreference(PlayerTipsShownKey, defaultValue = false)
    var showPlayerTips by remember { mutableStateOf(false) }
    LaunchedEffect(state.isExpanded, playerTipsShown) {
        if (state.isExpanded && !playerTipsShown) showPlayerTips = true
    }
    if (showPlayerTips) {
        AlertDialog(
            onDismissRequest = {
                setPlayerTipsShown(true)
                showPlayerTips = false
            },
            title = { Text("Consejos rápidos") },
            text = {
                Text(
                    "• En el estilo Clásico usa el botón Canción/Video sobre la carátula, y en " +
                        "Moderno, Mínimo, Cinemático y Expresivo el botón de video de arriba, " +
                        "para ver el video musical.\n\n" +
                        "• En el estilo Deezer, desliza la carátula para cambiar de canción.\n\n" +
                        "• Al compartir una canción, toca un color de la paleta para personalizar la tarjeta.\n\n" +
                        "• Cambia el estilo del reproductor en Ajustes → Apariencia."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        setPlayerTipsShown(true)
                        showPlayerTips = false
                    },
                ) {
                    Text("¡Entendido!")
                }
            },
        )
    }

    val queueCollapsedBound = remember(playerDesignStyle, dismissedBound) {
        if (
            playerDesignStyle == PlayerDesignStyle.APPLE_MUSIC ||
            playerDesignStyle == PlayerDesignStyle.LIVE_MESH ||
            playerDesignStyle == PlayerDesignStyle.SPOTIFY ||
            playerDesignStyle == PlayerDesignStyle.IPOD ||
            // V7 is now the standalone Deezer player, which draws its own bottom controls;
            // the queue sheet's old V7 collapsed header must stay fully hidden or it bleeds
            // through behind them. Car Mode's huge transport buttons sit at the bottom too,
            // so the same peeking header intercepted their taps.
            playerDesignStyle == PlayerDesignStyle.V7 ||
            playerDesignStyle == PlayerDesignStyle.CAR ||
            // Aurora draws its own Cola/Letra buttons; the peeking queue header overlapped them.
            playerDesignStyle == PlayerDesignStyle.AURORA ||
            // Clásico (rediseño fase 2) también dibuja sus propias acciones.
            playerDesignStyle == PlayerDesignStyle.V1 ||
            // Moderno, Mínimo, Cinemático y Expresivo (rediseño 2026-11-19) también.
            playerDesignStyle in RedesignedPlayerStyles
        ) {
            0.dp
        } else {
            dismissedBound
        }
    }

    val queueSheetState = rememberBottomSheetState(
        dismissedBound = 0.dp,
        expandedBound = state.expandedBound,
        collapsedBound = queueCollapsedBound,
        initialAnchor = COLLAPSED_ANCHOR
    )

    val lyricsSheetState = rememberBottomSheetState(
        dismissedBound = 0.dp,
        expandedBound = state.expandedBound,
        collapsedBound = 0.dp,
        initialAnchor = 1
    )
    
    LaunchedEffect(com.dezzy.music.lyrics.LyricsSelectionState.isSelectingForShare) {
        if (com.dezzy.music.lyrics.LyricsSelectionState.isSelectingForShare) {
            if (state.isCollapsed) state.expandSoft()
            if (lyricsSheetState.isCollapsed) lyricsSheetState.expandSoft()
        }
    }

    val canvasSheetState = rememberBottomSheetState(
        dismissedBound = 0.dp,
        expandedBound = state.expandedBound,
        collapsedBound = 0.dp,
        initialAnchor = 1
    )

    // El visualizador ya no tiene botón propio: se abre desde el menú «Más».
    LaunchedEffect(canvasSheetState) {
        com.dezzy.music.ui.menu.PlayerSheetRequests.visualizer.collect {
            if (state.isCollapsed) state.expandSoft()
            canvasSheetState.expandSoft()
        }
    }

    val isLyricsExpanded = !lyricsSheetState.isCollapsed && !lyricsSheetState.isDismissed
    DisposableEffect(isLyricsExpanded, hideStatusBarOnFullscreen) {
        val window = (context as? android.app.Activity)?.window
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            if (isLyricsExpanded && hideStatusBarOnFullscreen) {
                insetsController.hide(WindowInsetsCompat.Type.statusBars())
                insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                insetsController.show(WindowInsetsCompat.Type.statusBars())
            }
        }
        onDispose {
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.show(WindowInsetsCompat.Type.statusBars())
            }
        }
    }

    BackHandler(
        enabled =
            (!lyricsSheetState.isCollapsed && !lyricsSheetState.isDismissed) ||
                    (!queueSheetState.isCollapsed && !queueSheetState.isDismissed) ||
                    (!state.isCollapsed && !state.isDismissed)
    ) {
        when {
            !lyricsSheetState.isCollapsed && !lyricsSheetState.isDismissed -> lyricsSheetState.collapseSoft()
            !queueSheetState.isCollapsed && !queueSheetState.isDismissed -> queueSheetState.collapseSoft()
            !state.isCollapsed && !state.isDismissed -> state.collapseSoft()
        }
    }

    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(state.isExpanded) {
        if (state.isExpanded) {
            lastInteractionTime = System.currentTimeMillis()
            isAodActive = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        BottomSheet(
            state = state,
            modifier = Modifier
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    resetAodTimer()
                }

                if (keyEvent.type != KeyEventType.KeyDown || state.isCollapsed) return@onKeyEvent false

                when (keyEvent.key) {
                    Key.DirectionLeft -> {
                        val now = SystemClock.uptimeMillis()
                        if (incrementalSeekSkipEnabled && now - lastKeyboardTapTime < 1000) {
                            keyboardSkipMultiplier++
                        } else {
                            keyboardSkipMultiplier = 1
                        }
                        lastKeyboardTapTime = now
                        val skipAmount = 5000L * keyboardSkipMultiplier
                        playerConnection.player.seekTo(
                            (playerConnection.player.currentPosition - skipAmount).coerceAtLeast(
                                0
                            )
                        )
                        true
                    }

                    Key.DirectionRight -> {
                        val now = SystemClock.uptimeMillis()
                        if (incrementalSeekSkipEnabled && now - lastKeyboardTapTime < 1000) {
                            keyboardSkipMultiplier++
                        } else {
                            keyboardSkipMultiplier = 1
                        }
                        lastKeyboardTapTime = now
                        val skipAmount = 5000L * keyboardSkipMultiplier
                        playerConnection.player.seekTo(
                            (playerConnection.player.currentPosition + skipAmount).coerceAtMost(
                                playerConnection.player.duration
                            )
                        )
                        true
                    }

                    Key.DirectionUp -> {
                        playerConnection.service.playerVolume.value =
                            (playerConnection.service.playerVolume.value + 0.05f).coerceAtMost(1f)
                        true
                    }

                    Key.DirectionDown -> {
                        playerConnection.service.playerVolume.value =
                            (playerConnection.service.playerVolume.value - 0.05f).coerceAtLeast(0f)
                        true
                    }

                    Key.Spacebar -> {
                        playerConnection.player.togglePlayPause()
                        true
                    }

                    Key.N -> {
                        if (keyEvent.isShiftPressed) {
                            playerConnection.seekToNext()
                            true
                        } else false
                    }

                    Key.P -> {
                        if (keyEvent.isShiftPressed) {
                            playerConnection.seekToPrevious()
                            true
                        } else false
                    }

                    Key.L -> {
                        playerConnection.toggleLike()
                        true
                    }

                    else -> false
                }
            },
        backgroundColor = if (playerDesignStyle == PlayerDesignStyle.V7) {
            val progress = ((state.value - state.collapsedBound) / (state.expandedBound - state.collapsedBound))
                .coerceIn(0f, 1f)
            val fadeProgress = if (progress < 0.2f) {
                ((0.2f - progress) / 0.2f).coerceIn(0f, 1f)
            } else {
                0f
            }
            Color.Black.copy(alpha = 1f - fadeProgress)
        } else when (playerBackground) {
            PlayerBackgroundStyle.BLUR, PlayerBackgroundStyle.GRADIENT -> {
                val progress = ((state.value - state.collapsedBound) / (state.expandedBound - state.collapsedBound))
                    .coerceIn(0f, 1f)
                val fadeProgress = if (progress < 0.2f) {
                    ((0.2f - progress) / 0.2f).coerceIn(0f, 1f)
                } else {
                    0f
                }
                MaterialTheme.colorScheme.surface.copy(alpha = 1f - fadeProgress)
            }
            else -> {
                val progress = ((state.value - state.collapsedBound) / (state.expandedBound - state.collapsedBound))
                    .coerceIn(0f, 1f)
                val fadeProgress = if (progress < 0.2f) {
                    ((0.2f - progress) / 0.2f).coerceIn(0f, 1f)
                } else {
                    0f
                }
                if (useBlackBackground) {
                    Color.Black.copy(alpha = 1f - fadeProgress)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 1f - fadeProgress)
                }
            }
        },
        hideCollapsedBar = hideCollapsedBar,
        onDismiss = {
            playerConnection.service.stopAndClearPlayback()
        },
        collapsedContent = {
            MiniPlayer(
                position = position,
                duration = duration,
                pureBlack = pureBlack,
                navController = navController,
                state = state
            )
        },
    ) {
        val onSliderValueChange: (Long) -> Unit = {
            isUserSeeking = true
            sliderPosition = it
        }
        val onSliderValueChangeFinished: () -> Unit = {
            sliderPosition?.let {
                val isTransitioning = playerConnection.player.currentMediaItem?.mediaId != mediaMetadata?.id
                if (isTransitioning) {
                    // During crossfade, we want to seek in the NEXT song (the one UI is showing)
                    // The easiest way is to skip to it and then seek
                    playerConnection.player.seekToNext()
                    playerConnection.player.seekTo(it)
                } else {
                    playerConnection.player.seekTo(it)
                }
                position = it
            }
            isUserSeeking = false
        }
        val seekEnabled = duration > 0L && duration != C.TIME_UNSET
        val updatedOnSliderValueChange by rememberUpdatedState(onSliderValueChange)
        val updatedOnSliderValueChangeFinished by rememberUpdatedState(onSliderValueChangeFinished)

        val nextUpMetadata =
            remember(queueWindows, currentWindowIndex) {
                queueWindows.getOrNull(currentWindowIndex + 1)?.mediaItem?.metadata
            }

        val enrichedMetadata = remember(mediaMetadata, currentSong) {
            val meta = mediaMetadata ?: return@remember null
            if (meta.album != null) return@remember meta
            val dbAlbum = currentSong?.album
            val dbAlbumId = currentSong?.song?.albumId
            when {
                dbAlbum != null -> meta.copy(
                    album = MediaMetadata.Album(id = dbAlbum.id, title = dbAlbum.title)
                )
                dbAlbumId != null -> meta.copy(
                    album = MediaMetadata.Album(
                        id = dbAlbumId,
                        title = currentSong?.song?.albumName.orEmpty()
                    )
                )
                else -> meta
            }
        }

        val controlsContent: @Composable ColumnScope.(MediaMetadata) -> Unit = { mediaMetadata ->
            PlayerControlsContent(
                mediaMetadata = mediaMetadata,
                playerDesignStyle = playerDesignStyle,
                onVisualizerClick = { canvasSheetState.expandSoft() },
                sliderStyle = sliderStyle,
                playbackState = playbackState,
                isPlaying = isPlaying,
                isLoading = isLoading,
                repeatMode = repeatMode,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
                textButtonColor = textButtonColor,
                iconButtonColor = iconButtonColor,
                textBackgroundColor = TextBackgroundColor,
                icBackgroundColor = icBackgroundColor,
                sliderPosition = sliderPosition,
                position = position,
                duration = duration,
                playerConnection = playerConnection,
                navController = navController,
                state = state,
                menuState = menuState,
                bottomSheetPageState = bottomSheetPageState,
                clipboardManager = clipboardManager,
                context = context,
                onSliderValueChange = onSliderValueChange,
                onSliderValueChangeFinished = onSliderValueChangeFinished,
                currentFormat = if (playerDesignStyle == PlayerDesignStyle.V7) currentFormat else null,
                onResetTimer = { resetAodTimer() },
                controlsFaded = controlsFaded,
            )
        }

        val isGlass = isLiquidGlassTheme()
        val canUsePlayerBackdrop = isGlass && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
        val usesSharedBackdrop = playerDesignStyle != PlayerDesignStyle.V5 &&
            playerDesignStyle != PlayerDesignStyle.V7 &&
            playerDesignStyle != PlayerDesignStyle.IPOD &&
            playerDesignStyle != PlayerDesignStyle.SPOTIFY &&
            playerDesignStyle != PlayerDesignStyle.CAR &&
            playerDesignStyle != PlayerDesignStyle.APPLE_MUSIC &&
            playerDesignStyle != PlayerDesignStyle.LIVE_MESH &&
            playerDesignStyle != PlayerDesignStyle.AURORA &&
            playerDesignStyle != PlayerDesignStyle.V1 &&
            playerDesignStyle !in RedesignedPlayerStyles
        val playerBackdrop = rememberLayerBackdrop()

        if (!state.isCollapsed && usesSharedBackdrop) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (canUsePlayerBackdrop) Modifier.layerBackdrop(playerBackdrop) else Modifier),
            ) {
                PlayerBackground(
                    playerBackground = playerBackground,
                    mediaMetadata = mediaMetadata,
                    gradientColors = gradientColors,
                    disableBlur = disableBlur,
                    blurRadius = blurRadius,
                    playerCustomImageUri = playerCustomImageUri,
                    playerCustomBlur = playerCustomBlur,
                    playerCustomContrast = playerCustomContrast,
                    playerCustomBrightness = playerCustomBrightness
                )
            }
        }

        androidx.compose.runtime.CompositionLocalProvider(
            LocalLiquidGlassBackdrop provides if (canUsePlayerBackdrop && usesSharedBackdrop) playerBackdrop else null,
        ) {
        Box(modifier = Modifier.fillMaxSize()) {

// distance

        if (playerDesignStyle == PlayerDesignStyle.IPOD) {
            IpodPlayer(
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onMenuClick = {
                    enrichedMetadata?.let { metadata ->
                        menuState.show {
                            PlayerMenu(
                                mediaMetadata = metadata,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    bottomSheetPageState.show {
                                        ShowMediaInfo(metadata.id)
                                    }
                                },
                                onDismiss = menuState::dismiss
                            )
                        }
                    }
                },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                modifier = Modifier
            )
        } else if (playerDesignStyle == PlayerDesignStyle.SPOTIFY) {
            SpotifyPlayer(
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onLyricsClick = lyricsSheetState::expandSoft,

                onSleepTimerClick = { showSleepTimerDialog = true },
                onMenuClick = {
                    enrichedMetadata?.let { metadata ->
                        menuState.show {
                            PlayerMenu(
                                mediaMetadata = metadata,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    bottomSheetPageState.show {
                                        ShowMediaInfo(metadata.id)
                                    }
                                },
                                onDismiss = menuState::dismiss
                            )
                        }
                    }
                },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                modifier = Modifier
            )
        } else if (playerDesignStyle == PlayerDesignStyle.V7) {
            DeezerPlayer(
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onLyricsClick = lyricsSheetState::expandSoft,

                onSleepTimerClick = { showSleepTimerDialog = true },
                onMenuClick = {
                    enrichedMetadata?.let { metadata ->
                        menuState.show {
                            PlayerMenu(
                                mediaMetadata = metadata,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    bottomSheetPageState.show {
                                        ShowMediaInfo(metadata.id)
                                    }
                                },
                                onDismiss = menuState::dismiss
                            )
                        }
                    }
                },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                modifier = Modifier
            )
        } else if (playerDesignStyle == PlayerDesignStyle.CAR) {
            CarModePlayer(
                state = state,
                navController = navController,
                mediaMetadata = enrichedMetadata,
                isPlaying = isPlaying,
                onQueueClick = queueSheetState::expandSoft,
                onVisualizerClick = { canvasSheetState.expandSoft() }
            )
        } else if (playerDesignStyle == PlayerDesignStyle.LIVE_MESH) {
            // Dezzy Style: tornamesa de vinilo (recreación de MDVinyl)
            VinylPlayer(
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onLyricsClick = lyricsSheetState::expandSoft,

                onSleepTimerClick = { showSleepTimerDialog = true },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                onMenuClick = {
                    enrichedMetadata?.let { metadata ->
                        menuState.show {
                            PlayerMenu(
                                mediaMetadata = metadata,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    bottomSheetPageState.show {
                                        ShowMediaInfo(metadata.id)
                                    }
                                },
                                onDismiss = menuState::dismiss
                            )
                        }
                    }
                },
                modifier = Modifier,
            )
        } else if (playerDesignStyle == PlayerDesignStyle.AURORA) {
            // Aurora: nuevo diseño con fondo aurora y pastilla Spotify Connect.
            AuroraPlayer(
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onLyricsClick = lyricsSheetState::expandSoft,

                onSleepTimerClick = { showSleepTimerDialog = true },
                onMenuClick = {
                    enrichedMetadata?.let { metadata ->
                        menuState.show {
                            PlayerMenu(
                                mediaMetadata = metadata,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    bottomSheetPageState.show {
                                        ShowMediaInfo(metadata.id)
                                    }
                                },
                                onDismiss = menuState::dismiss
                            )
                        }
                    }
                },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                modifier = Modifier
            )
        } else if (playerDesignStyle == PlayerDesignStyle.V1) {
            // Clásico: reproductor M3 enfocado (rediseño fase 2, Boceto A).
            ClassicPlayer(
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onLyricsClick = lyricsSheetState::expandSoft,
                onSleepTimerClick = { showSleepTimerDialog = true },
                sleepTimerEnabled = sleepTimerEnabled,
                sleepTimerTimeLeft = sleepTimerTimeLeft,
                onMenuClick = {
                    enrichedMetadata?.let { metadata ->
                        menuState.show {
                            PlayerMenu(
                                mediaMetadata = metadata,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    bottomSheetPageState.show {
                                        ShowMediaInfo(metadata.id)
                                    }
                                },
                                onDismiss = menuState::dismiss
                            )
                        }
                    }
                },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                modifier = Modifier,
            )
        } else if (playerDesignStyle in RedesignedPlayerStyles) {
            // Moderno «Cristal», Mínimo «Papel», Cinemático «Póster» y Expresivo
            // «Tipografía viva» (bocetos aprobados 2026-11-19): ver RedesignedPlayers.kt.
            RedesignedStylePlayer(
                style = playerDesignStyle,
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onLyricsClick = lyricsSheetState::expandSoft,
                onMenuClick = {
                    enrichedMetadata?.let { metadata ->
                        menuState.show {
                            PlayerMenu(
                                mediaMetadata = metadata,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    bottomSheetPageState.show {
                                        ShowMediaInfo(metadata.id)
                                    }
                                },
                                onDismiss = menuState::dismiss
                            )
                        }
                    }
                },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                modifier = Modifier,
            )
        } else if (playerDesignStyle == PlayerDesignStyle.APPLE_MUSIC) {
            // APPLE_MUSIC is a unique standalone player (like Echo Music)
            DezzyPlayer(
                state = state,
                navController = navController,
                positionState = rememberUpdatedState(position),
                durationState = rememberUpdatedState(duration),
                sliderPosition = sliderPosition,
                onSliderPositionChange = { sliderPosition = it },
                onQueueClick = queueSheetState::expandSoft,
                onLyricsClick = lyricsSheetState::expandSoft,

                onSleepTimerClick = { showSleepTimerDialog = true },
                onVisualizerClick = { canvasSheetState.expandSoft() },
                playerStyle = playerDesignStyle,
                modifier = Modifier,
                collapsedBound = queueSheetState.collapsedBound,
                gradientColors = gradientColors
            )
        } else {
            when (LocalConfiguration.current.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                            .padding(bottom = queueSheetState.collapsedBound + 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            Thumbnail(
                                sliderPositionProvider = { sliderPosition },
                                onTap = { controlsFaded = !controlsFaded },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(state.preUpPostDownNestedScrollConnection)
                                    .align(Alignment.Center),
                                isPlayerExpanded = state.isExpanded
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight()
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.only(
                                        WindowInsetsSides.Top
                                    )
                                ),
                        ) {
                            Spacer(Modifier.weight(1f))

                            enrichedMetadata?.let {
                                controlsContent(it)
                            }

                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

            else -> {
                if (playerDesignStyle == PlayerDesignStyle.V5) {
                    val littleBackground = MaterialTheme.colorScheme.primaryContainer
                    val littleTextColor = MaterialTheme.colorScheme.onPrimaryContainer
                    val displayPositionMs = sliderPosition ?: position
                    val progressFraction =
                        remember(displayPositionMs, duration) {
                            if (duration <= 0L || duration == C.TIME_UNSET) 0f
                            else (displayPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        }
                    val progressOverlayColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    val seekEnabled = duration > 0L && duration != C.TIME_UNSET

                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(littleBackground),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(progressFraction)
                                    .align(Alignment.TopStart)
                                    .background(progressOverlayColor),
                        )
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .littlePlayerOverlayGestures(
                                        seekEnabled = seekEnabled,
                                        durationMs = duration,
                                        progressFraction = progressFraction,
                                        canSkipPrevious = canSkipPrevious,
                                        canSkipNext = canSkipNext,
                                        onSeekToPositionMs = updatedOnSliderValueChange,
                                        onSeekFinished = updatedOnSliderValueChangeFinished,
                                        onSkipPrevious = playerConnection::seekToPrevious,
                                        onSkipNext = playerConnection::seekToNext,
                                    )
                                    .windowInsetsPadding(
                                        WindowInsets.systemBars.only(
                                            WindowInsetsSides.Horizontal + WindowInsetsSides.Top + WindowInsetsSides.Bottom
                                        )
                                    ),
                        ) {
                            enrichedMetadata?.let { metadata ->
                                LandscapeLikeBox(modifier = Modifier.fillMaxSize()) {
                                    LittlePlayerContent(
                                        mediaMetadata = metadata,
                                        sliderPosition = sliderPosition,
                                        positionMs = position,
                                        durationMs = duration,
                                        textColor = littleTextColor,
                                        liked = currentSongLiked,
                                        onCollapse = state::collapseSoft,
                                        onToggleLike = playerConnection::toggleLike,
                                        onExpandQueue = queueSheetState::expandSoft,
                                        onMenuClick = {
                                            menuState.show {
                                                PlayerMenu(
                                                    mediaMetadata = metadata,
                                                    navController = navController,
                                                    playerBottomSheetState = state,
                                                    onShowDetailsDialog = {
                                                        bottomSheetPageState.show {
                                                            ShowMediaInfo(metadata.id)
                                                        }
                                                    },
                                                    onDismiss = menuState::dismiss
                                                )
                                            }
                                        },
                                        navController = navController,
                                        state = state,
                                    )
                                }
                            }
                        }
                    }
                } else if (playerDesignStyle == PlayerDesignStyle.V7) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize(),
                    ) {
                        V7PlayerBackdrop(
                            thumbnailUrl = mediaMetadata?.thumbnailUrl,
                            disableBlur = disableBlur,
                            label = "v7BackdropPortrait",
                            modifier = Modifier.clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                controlsFaded = !controlsFaded
                            }
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = queueSheetState.collapsedBound)
                                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                                .nestedScroll(state.preUpPostDownNestedScrollConnection),
                        ) {
                            enrichedMetadata?.let {
                                controlsContent(it)
                            }

                            Spacer(Modifier.height(24.dp))
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier =
                            Modifier
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.only(
                                        WindowInsetsSides.Horizontal
                                    )
                                )
                                .padding(bottom = queueSheetState.collapsedBound),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f),
                        ) {
                            // The Canción/Video pill renders inside Thumbnail (between its
                            // header and the artwork).
                            Thumbnail(
                                sliderPositionProvider = { sliderPosition },
                                onTap = {
                                    if (playerDesignStyle != PlayerDesignStyle.IPOD && playerDesignStyle != PlayerDesignStyle.SPOTIFY) {
                                        controlsFaded = !controlsFaded
                                    }
                                },
                                modifier = Modifier
                                    .nestedScroll(state.preUpPostDownNestedScrollConnection),
                                isPlayerExpanded = state.isExpanded
                            )
                        }

                        enrichedMetadata?.let {
                            controlsContent(it)
                        }

                        Spacer(Modifier.height(30.dp))
                    }
                }
            }
        }
        }
        } // Closes CompositionLocalProvider(LocalLiquidGlassBackdrop)

    }

        val queueOnBackgroundColor = if (useBlackBackground) Color.White else MaterialTheme.colorScheme.onSurface
        val queueSurfaceColor = if (useBlackBackground) Color.Black else MaterialTheme.colorScheme.surface

        val (queueTextButtonColor, queueIconButtonColor) = when (playerButtonsStyle) {
            PlayerButtonsStyle.DEFAULT -> Pair(queueOnBackgroundColor, queueSurfaceColor)
            PlayerButtonsStyle.SECONDARY -> Pair(
                MaterialTheme.colorScheme.secondary,
                MaterialTheme.colorScheme.onSecondary
            )
        }

        Queue(
            state = queueSheetState,
            playerBottomSheetState = state,
            navController = navController,
            backgroundColor =
                if (useBlackBackground) {
                    Color.Black
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
            onBackgroundColor = queueOnBackgroundColor,
            TextBackgroundColor = TextBackgroundColor,
            textButtonColor = textButtonColor,
            iconButtonColor = iconButtonColor,
            onShowLyrics = { lyricsSheetState.expandSoft() },
            pureBlack = pureBlack,
        )

        // Music video ("watch the video") mode — a full overlay on top of whatever the current
        // player design style renders, so it works the same regardless of skin (V4/V5/V7…).
        // Composed AFTER Queue so the queue sheet's collapsed action row (Cola/Temporizador/
        // Letra) can't bleed through on top of the video.
        //
        // Video entry points per style:
        //  - Pill above the artwork: Clásico/Moderno/Mínimo/Cinemático (V1–V4), Expressive (V6)
        //    and Live Mesh (inside DezzyPlayer).
        //  - Floating button: ONLY Pequeño (V5) — everywhere else it was too invasive
        //    (Deezer/iPod/Spotify/Car Mode/Apple Music get no video button at all).
        //  - Hidden while the queue or the lyrics sheet is open, so it never sits on top of
        //    the lyrics.
        VideoModeOverlay(
            playerConnection = playerConnection,
            modifier = Modifier.fillMaxSize(),
            showFloatingToggle = playerDesignStyle == PlayerDesignStyle.V5 &&
                !queueSheetState.isExpanded &&
                !lyricsSheetState.isExpanded,
            onCollapse = { state.collapseSoft() },
            onQueueClick = { queueSheetState.expandSoft() },
        )

        // Lyrics BottomSheet - separate from Queue
        mediaMetadata?.let { metadata ->
            BottomSheet(
                state = lyricsSheetState,
                backgroundColor = Color.Transparent,
        onDismiss = { /* Optional dismiss action */ },
                collapsedContent = {
                    // Empty collapsed content - fully hidden when collapsed
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            MaterialTheme.colorScheme.surface.copy(
                                alpha = lyricsSheetState.progress.coerceIn(0f, 1f)
                            )
                        )
                ) {
                    LyricsScreen(
                        mediaMetadata = metadata,
                        onBackClick = { lyricsSheetState.collapseSoft() },
                        navController = navController,
                        lyricsSyncOffset = lyricsSyncOffset,
                        onCanvasClick = { canvasSheetState.expandSoft() },
                        modifier = modifier,
                    )
                }
            }
        }

        // Visualizador NCS (sustituye al AI Canvas): onda AGSL + partículas
        // reaccionando a la FFT en vivo del audio, colores de la carátula.
        mediaMetadata?.let { metadata ->
            BottomSheet(
                state = canvasSheetState,
                backgroundColor = Color.Transparent,
        onDismiss = { },
                collapsedContent = { }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Color.Black.copy(
                                alpha = canvasSheetState.progress.coerceIn(0f, 1f)
                            )
                        )
                ) {
                    NcsVisualizerScreen(
                        mediaMetadata = metadata,
                        onBackClick = { canvasSheetState.collapseSoft() },
                        modifier = modifier,
                    )
                }
            }
        }
    } // Closes BottomSheet content lambda

    // Floating DJ Live Banner when DJ is talking/generating (Non-intrusive, keeps controls accessible)
    androidx.compose.animation.AnimatedVisibility(
        visible = isDjTalking && state.isExpanded,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it / 2 },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it / 2 },
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 64.dp, start = 20.dp, end = 20.dp)
    ) {
        val djStatus by (djViewModel?.statusText ?: kotlinx.coroutines.flow.MutableStateFlow("DJ Dezzy en vivo")).collectAsState()
        Surface(
            onClick = {
                navController.navigate("dj_dezzy")
            },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
            color = Color(0xFF16082B),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA855F7).copy(alpha = 0.6f)),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(Color(0xFFA855F7), androidx.compose.foundation.shape.CircleShape)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = "DJ Dezzy",
                        color = Color.White,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = djStatus,
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Ver DJ ›",
                    color = Color(0xFFA855F7),
                    fontSize = 12.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
            }
        }
    }

} // Closes Box
} // Closes BottomSheetPlayer

@Composable
private fun V7PlayerBackdrop(
    thumbnailUrl: String?,
    disableBlur: Boolean,
    label: String,
    modifier: Modifier = Modifier,
) {
    val cloudyRadius = 100
    val blurMaskStart = (1f - V7BackdropBlurHeightFraction).coerceIn(0f, 0.85f)
    val blurMaskMid = (blurMaskStart + 0.12f).coerceIn(blurMaskStart, 0.95f)
    val blurMaskSolid = (blurMaskStart + 0.22f).coerceIn(blurMaskMid, 1f)
    val baseArtworkScale = if (disableBlur) 1.03f else 1.06f
    val baseArtworkAlpha = if (disableBlur) 0.72f else 0.82f
    val surfaceTint = MaterialTheme.colorScheme.surface

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        AnimatedContent(
            targetState = thumbnailUrl,
            transitionSpec = {
                fadeIn(tween(900)) togetherWith fadeOut(tween(900))
            },
            label = label,
        ) { artworkUrl ->
            if (artworkUrl != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = baseArtworkScale
                                scaleY = baseArtworkScale
                                alpha = baseArtworkAlpha
                            }
                    )

                    if (!disableBlur) {
                        AsyncImage(
                            model = artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .cloudy(radius = cloudyRadius)
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithCache {
                                    val blurMask = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0f to Color.Transparent,
                                            blurMaskStart to Color.Transparent,
                                            blurMaskMid to Color.Black.copy(alpha = 0.6f),
                                            blurMaskSolid to Color.Black,
                                            1f to Color.Black,
                                        )
                                    )

                                    onDrawWithContent {
                                        drawContent()
                                        drawRect(
                                            brush = blurMask,
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.08f))
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.18f),
                            0.34f to Color.Transparent,
                            0.64f to Color.Black.copy(alpha = 0.22f),
                            1f to Color.Black.copy(alpha = 0.82f),
                        )
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.56f to Color.Transparent,
                            0.8f to surfaceTint.copy(alpha = 0.16f),
                            1f to surfaceTint.copy(alpha = 0.3f),
                        )
                    )
                )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LittlePlayerContent(
    mediaMetadata: MediaMetadata,
    sliderPosition: Long?,
    positionMs: Long,
    durationMs: Long,
    textColor: Color,
    liked: Boolean,
    onCollapse: () -> Unit,
    onToggleLike: () -> Unit,
    onExpandQueue: () -> Unit,
    onMenuClick: () -> Unit,
    navController: NavController,
    state: BottomSheetState,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val titleColor = textColor.copy(alpha = 0.95f)
        val secondaryColor = textColor.copy(alpha = 0.6f)
        val timeColor = textColor.copy(alpha = 0.85f)

        val scale =
            minOf(maxWidth / 420.dp, maxHeight / 260.dp)
                .coerceIn(0.78f, 1.15f)

        val titleSize = (56f * scale).sp
        val timeSize = (44f * scale).sp
        val iconSize = (26f * scale).dp
        val collapseIconSize = (28f * scale).dp
        val horizontalPadding = (18f * scale).dp
        val verticalPadding = (10f * scale).dp

        val displayPositionMs = sliderPosition ?: positionMs

        val timeText = remember(displayPositionMs, durationMs) {
            val positionText = makeTimeString(displayPositionMs)
            val durationText = if (durationMs != C.TIME_UNSET) makeTimeString(durationMs) else ""
            if (durationText.isBlank()) positionText else "$positionText/$durationText"
        }

        val artistsText = remember(mediaMetadata.artists) {
            mediaMetadata.artists.joinToString(separator = ", ") { artist -> artist.name }
        }

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        ) {
            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = mediaMetadata.title,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "little_title",
                    ) { title ->
                        Text(
                            text = title,
                            color = titleColor,
                            fontSize = titleSize,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee(),
                        )
                    }

                    Spacer(Modifier.height((10f * scale).dp))

                    mediaMetadata.album?.title?.takeIf { it.isNotBlank() }?.let { albumTitle ->
                        AnimatedContent(
                            targetState = albumTitle,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "little_album",
                        ) { album ->
                            Text(
                                text = album,
                                color = secondaryColor,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.basicMarquee(),
                            )
                        }
                    }

                    artistsText.takeIf { it.isNotBlank() }?.let { artists ->
                        AnimatedContent(
                            targetState = artists,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "little_artists",
                        ) { artistLine ->
                            Text(
                                text = "by - $artistLine",
                                color = secondaryColor,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .basicMarquee()
                                    .clickable {
                                        mediaMetadata.artists.firstOrNull()?.id?.let { artistId ->
                                            if (artistId.isNotBlank()) {
                                                navController.navigate("artist/$artistId")
                                                state.collapseSoft()
                                            }
                                        }
                                    },
                            )
                        }
                    }
                }

                Spacer(Modifier.width((16f * scale).dp))

                Text(
                    text = timeText,
                    color = timeColor,
                    fontSize = timeSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = (140f * scale).dp),
                )
            }

            Spacer(Modifier.height((14f * scale).dp))

            Spacer(Modifier.height((6f * scale).dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.expand_more),
                    contentDescription = null,
                    tint = textColor.copy(alpha = 0.8f),
                    modifier =
                        Modifier
                            .size(collapseIconSize)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onCollapse,
                            ),
                )

                Spacer(Modifier.weight(1f))

                Icon(
                    painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                    contentDescription = null,
                    tint =
                        if (liked) MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                        else textColor.copy(alpha = 0.78f),
                    modifier =
                        Modifier
                            .size(iconSize)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onToggleLike,
                            ),
                )

                Spacer(Modifier.width((18f * scale).dp))

                Icon(
                    painter = painterResource(R.drawable.queue_music),
                    contentDescription = null,
                    tint = textColor.copy(alpha = 0.78f),
                    modifier =
                        Modifier
                            .size(iconSize)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onExpandQueue,
                            ),
                )

                Spacer(Modifier.width((18f * scale).dp))

                Icon(
                    painter = painterResource(R.drawable.more_vert),
                    contentDescription = null,
                    tint = textColor.copy(alpha = 0.78f),
                    modifier =
                        Modifier
                            .size(iconSize)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onMenuClick,
                            ),
                )
            }
        }
    }
}

@Composable
private fun LandscapeLikeBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier.graphicsLayer { clip = true },
    ) { measurables, constraints ->
        val measurable = measurables.firstOrNull()
        if (measurable == null) {
            layout(constraints.minWidth, constraints.minHeight) {}
        } else {
            val swappedConstraints =
                Constraints(
                    minWidth = constraints.minHeight,
                    maxWidth = constraints.maxHeight,
                    minHeight = constraints.minWidth,
                    maxHeight = constraints.maxWidth,
                )

            val placeable = measurable.measure(swappedConstraints)
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val rotatedWidth = placeable.height
            val rotatedHeight = placeable.width

            val x = ((width - rotatedWidth) / 2).coerceAtLeast(0)
            val y = ((height - rotatedHeight) / 2).coerceAtLeast(0)

            layout(width, height) {
                placeable.placeWithLayer(x, y) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    rotationZ = 90f
                    translationX = placeable.height.toFloat()
                }
            }
        }
    }
}

private fun Modifier.littlePlayerOverlayGestures(
    seekEnabled: Boolean,
    durationMs: Long,
    progressFraction: Float,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    onSeekToPositionMs: (Long) -> Unit,
    onSeekFinished: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
): Modifier {
    return pointerInput(seekEnabled, durationMs, canSkipPrevious, canSkipNext) {
        var lastTapUptimeMs = 0L
        var lastTapPosition: Offset? = null
        val doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis.toLong()
        val touchSlop = viewConfiguration.touchSlop

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            val pointerId = down.id

            var upPosition = down.position
            val minOverlayHeightPx = 24.dp.toPx()
            val overlayHeightPx =
                (progressFraction * size.height).coerceAtLeast(minOverlayHeightPx)
            val seekAllowedFromDown =
                seekEnabled &&
                        durationMs > 0L &&
                        durationMs != C.TIME_UNSET &&
                        down.position.y <= overlayHeightPx

            var isSeeking = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == pointerId } ?: continue
                upPosition = change.position

                if (!change.pressed) break

                if (!isSeeking && seekAllowedFromDown) {
                    val distanceFromDown = (change.position - down.position).getDistance()
                    if (distanceFromDown > touchSlop) isSeeking = true
                }

                if (isSeeking) {
                    val fraction =
                        if (size.height > 0) (change.position.y / size.height.toFloat()) else 0f
                    val clampedFraction = fraction.coerceIn(0f, 1f)

                    val targetMs =
                        (durationMs.toDouble() * clampedFraction.toDouble()).roundToLong().coerceIn(0L, durationMs)
                    onSeekToPositionMs(targetMs)
                    change.consume()
                }
            }

            if (isSeeking) {
                onSeekFinished()
                lastTapUptimeMs = 0L
                lastTapPosition = null
            } else {
                val now = SystemClock.uptimeMillis()
                val previousTapPosition = lastTapPosition
                val isDoubleTap =
                    previousTapPosition != null &&
                            (now - lastTapUptimeMs) <= doubleTapTimeoutMs &&
                            (upPosition - previousTapPosition).getDistance() <= (touchSlop * 2f)

                if (isDoubleTap) {
                    val isTopSide = upPosition.y < size.height / 2f
                    if (isTopSide) {
                        if (canSkipPrevious) onSkipPrevious()
                    } else {
                        if (canSkipNext) onSkipNext()
                    }
                    lastTapUptimeMs = 0L
                    lastTapPosition = null
                } else {
                    lastTapUptimeMs = now
                    lastTapPosition = upPosition
                }
            }
        }
    }
}
