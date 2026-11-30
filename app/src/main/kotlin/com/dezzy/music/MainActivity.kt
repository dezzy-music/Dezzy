/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */



package com.dezzy.music

import android.annotation.SuppressLint
import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import com.dezzy.music.ui.component.SystemBarScrims
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import com.dezzy.music.ui.component.glass.DezzyButton as Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.dezzy.music.ui.component.glass.DezzyIconButton as IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.core.content.ContextCompat
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import com.dezzy.music.ui.component.glass.DezzyOutlinedButton as OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.datastore.preferences.core.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.window.core.layout.WindowSizeClass
import coil3.compose.AsyncImage
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import com.dezzy.music.ui.component.VideoWallpaperPlayer
import com.dezzy.music.constants.EnableWallpaperThemeKey
import com.dezzy.music.constants.WallpaperUriKey
import com.dezzy.music.constants.WallpaperLandscapeUriKey
import com.dezzy.music.constants.WallpaperOpacityKey
import com.dezzy.music.constants.EnableVideoWallpaperKey
import com.dezzy.music.constants.VideoWallpaperUriKey
import com.dezzy.music.constants.VideoWallpaperLandscapeUriKey
import com.dezzy.music.constants.VideoWallpaperOpacityKey
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.valentinilk.shimmer.LocalShimmerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.dezzy.music.utils.PreferenceStore
import kotlinx.coroutines.withContext
import com.dezzy.music.constants.AppBarHeight
import com.dezzy.music.constants.AppInterfaceTheme
import com.dezzy.music.constants.AppInterfaceThemeKey
import com.dezzy.music.constants.AppLanguageKey
import com.dezzy.music.constants.CustomThemeColorKey
import com.dezzy.music.constants.DarkModeKey
import com.dezzy.music.constants.DefaultOpenTabKey
import com.dezzy.music.constants.DisableBlurKey
import com.dezzy.music.constants.DisableScreenshotKey
import com.dezzy.music.constants.DynamicThemeKey
import com.dezzy.music.constants.ExternalPlatformTokensJsonKey
import com.dezzy.music.constants.FloatingToolbarBottomPadding
import com.dezzy.music.constants.DockedNavigationBarHeight
import com.dezzy.music.constants.FloatingToolbarHeight
import com.dezzy.music.constants.FloatingToolbarHorizontalPadding
import com.dezzy.music.constants.HasPressedStarKey
import com.dezzy.music.constants.HasShownPlatformExpansionWelcomeKey
import com.dezzy.music.constants.HasShownWelcomeLoginKey
import com.dezzy.music.constants.InnerTubeCookieKey
import com.dezzy.music.constants.LaunchCountKey
import com.dezzy.music.constants.LiquidGlassIntensity
import com.dezzy.music.constants.LiquidGlassIntensityKey
import com.dezzy.music.constants.LiquidGlassNavBarKey
import com.dezzy.music.constants.LyricsSyncOffsetKey
import com.dezzy.music.constants.MiniPlayerBottomSpacing
import com.dezzy.music.constants.MiniPlayerHeight
import com.dezzy.music.constants.MiniPlayerLastAnchorKey
import com.dezzy.music.constants.NavigationBarAnimationSpec
import com.dezzy.music.constants.PauseSearchHistoryKey
import com.dezzy.music.constants.PureBlackKey
import com.dezzy.music.constants.RemindAfterKey
import com.dezzy.music.constants.SYSTEM_DEFAULT
import com.dezzy.music.constants.SearchSource
import com.dezzy.music.constants.SearchSourceKey
import com.dezzy.music.constants.SlimFloatingToolbarHeight
import com.dezzy.music.constants.SlimNavBarKey
import com.dezzy.music.constants.SpotifySpDcKey
import com.dezzy.music.constants.StopMusicOnTaskClearKey
import com.dezzy.music.constants.UseNewMiniPlayerDesignKey
import com.dezzy.music.constants.UseUnifiedDockKey
import com.dezzy.music.constants.UseSystemFontKey
import com.dezzy.music.ui.component.UnifiedFloatingDock
import com.dezzy.music.ui.component.rememberDockScrollConnection
import com.dezzy.music.db.MusicDatabase
import com.dezzy.music.db.entities.SearchHistory
import com.dezzy.music.db.entities.Album
import com.dezzy.music.db.entities.Artist
import com.dezzy.music.db.entities.Playlist
import com.dezzy.music.db.entities.Song
import com.dezzy.music.innertube.YouTube
import com.dezzy.music.innertube.models.AlbumItem
import com.dezzy.music.innertube.models.ArtistItem
import com.dezzy.music.innertube.models.PlaylistItem
import com.dezzy.music.innertube.models.SongItem
import com.dezzy.music.extensions.toMediaItem
import com.dezzy.music.models.toMediaMetadata
import com.dezzy.music.playback.DownloadUtil
import com.dezzy.music.playback.MusicService
import com.dezzy.music.playback.MusicService.MusicBinder
import com.dezzy.music.playback.PlayerConnection
import com.dezzy.music.playback.queues.LocalAlbumRadio
import com.dezzy.music.playback.queues.ListQueue
import com.dezzy.music.playback.queues.YouTubeAlbumRadio
import com.dezzy.music.playback.queues.YouTubeQueue
import com.dezzy.music.ui.component.AccountSettingsDialog
import com.dezzy.music.ui.component.BottomSheetMenu
import com.dezzy.music.ui.component.BottomSheetPage
import com.dezzy.music.ui.component.COLLAPSED_ANCHOR
import com.dezzy.music.ui.component.DISMISSED_ANCHOR
import com.dezzy.music.ui.component.EXPANDED_ANCHOR
import com.dezzy.music.ui.component.FloatingNavigationToolbar
import com.dezzy.music.ui.component.DezzyNavigationBar
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.dezzy.music.ui.component.LocalBottomSheetPageState
import com.dezzy.music.ui.component.LocalMenuState
import com.mikepenz.markdown.m3.Markdown
import com.dezzy.music.constants.TogetherDisplayNameKey
import com.dezzy.music.ui.component.BottomSheetPageState
import com.dezzy.music.ui.component.MenuState
import com.dezzy.music.ui.component.TopSearch
import com.dezzy.music.ui.component.rememberBottomSheetState
import com.dezzy.music.ui.component.shimmer.ShimmerTheme
import com.dezzy.music.ui.menu.YouTubeSongMenu
import com.dezzy.music.ui.player.BottomSheetPlayer
import com.dezzy.music.ui.screens.LOGIN_URL_ARGUMENT
import com.dezzy.music.ui.screens.Screens
import com.dezzy.music.ui.screens.buildLoginRoute
import com.dezzy.music.ui.screens.musicrecognition.MusicRecognitionRoute
import com.dezzy.music.ui.screens.musicrecognition.openMusicRecognition
import com.dezzy.music.ui.screens.navigationBuilder
import com.dezzy.music.ui.screens.p2p.openP2PChat
import com.dezzy.music.p2p.P2PNotifications
import com.dezzy.music.ui.screens.WelcomeDisplayMode
import com.dezzy.music.ui.screens.WelcomePlatform
import com.dezzy.music.ui.screens.WelcomeScreen
import com.dezzy.music.ui.screens.detectConnectedWelcomePlatforms
import com.dezzy.music.ui.screens.resolveWelcomeDisplayState
import com.dezzy.music.ui.screens.search.LocalSearchScreen
import com.dezzy.music.ui.screens.search.OnlineSearchScreen
import com.dezzy.music.ui.screens.settings.DarkMode
import com.dezzy.music.ui.screens.settings.DiscordPresenceManager
import com.dezzy.music.ui.screens.settings.NavigationTab
import com.dezzy.music.ui.screens.settings.ThemePalettes
import com.dezzy.music.ui.theme.DezzyTheme
import com.dezzy.music.ui.theme.AmbientLiquidGlassBackground
import com.dezzy.music.ui.theme.LocalLiquidGlassBackdrop
import com.dezzy.music.ui.theme.LocalLiquidGlassHazeState
import com.dezzy.music.ui.theme.LocalLiquidGlassVsyncClock
import com.dezzy.music.ui.theme.NothingDotMatrixBackground
import com.dezzy.music.ui.theme.rememberLiquidGlassVsyncClock
import com.dezzy.music.ui.theme.ColorSaver
import com.dezzy.music.ui.theme.DefaultThemeColor
import com.dezzy.music.ui.theme.ThemeSeedPalette
import com.dezzy.music.ui.theme.ThemeSeedPaletteCodec
import com.dezzy.music.ui.theme.extractThemeColor
import com.dezzy.music.ui.theme.liquidGlassSurface
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.dezzy.music.ui.utils.appBarScrollBehavior
import com.dezzy.music.ui.utils.backToMain
import com.dezzy.music.ui.utils.resetHeightOffset
import com.dezzy.music.utils.SyncUtils
import com.dezzy.music.utils.UpdateNotificationManager
import com.dezzy.music.utils.Updater
import com.dezzy.music.utils.dataStore
import com.dezzy.music.utils.get
import com.dezzy.music.utils.rememberEnumPreference
import com.dezzy.music.utils.rememberPreference
import com.dezzy.music.utils.reportException
import com.dezzy.music.utils.setAppLocale
import com.dezzy.music.viewmodels.HomeViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import kotlin.random.Random
import kotlin.time.Duration.Companion.days

@Suppress("DEPRECATION", "ASSIGNED_BUT_NEVER_ACCESSED_VARIABLE")
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var database: MusicDatabase

    @Inject
    lateinit var downloadUtil: DownloadUtil

    @Inject
    lateinit var syncUtils: SyncUtils

    private lateinit var navController: NavHostController
    private var pendingIntent: Intent? = null
    private var pendingDeepLinkSong: PendingDeepLinkSong? = null
    private var pendingTogetherJoinLink: String? = null
    private var latestVersionName by mutableStateOf(BuildConfig.VERSION_NAME)

    private var playerConnection by mutableStateOf<PlayerConnection?>(null)
    private var isMusicServiceBound = false

    private val serviceConnection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName?,
                service: IBinder?,
            ) {
                isMusicServiceBound = true
                if (service is MusicBinder) {
                    playerConnection =
                        PlayerConnection(this@MainActivity, service, database, lifecycleScope)
                    com.dezzy.music.connect.DezzyConnectSession.bind(playerConnection)
                    playPendingDeepLinkSongIfReady()
                    joinPendingTogetherIfReady()
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                isMusicServiceBound = false
                com.dezzy.music.connect.DezzyConnectSession.bind(null)
                playerConnection?.dispose()
                playerConnection = null
            }
        }

    private data class PendingDeepLinkSong(
        val mediaItem: MediaItem,
    )

    private fun playPendingDeepLinkSongIfReady() {
        val pending = pendingDeepLinkSong ?: return
        val connection = playerConnection ?: return
        pendingDeepLinkSong = null
        connection.playQueue(ListQueue(items = listOf(pending.mediaItem)))
    }

    private fun joinPendingTogetherIfReady() {
        val pending = pendingTogetherJoinLink ?: return
        val connection = playerConnection ?: return
        pendingTogetherJoinLink = null
        lifecycleScope.launch(Dispatchers.IO) {
            val displayName =
                runCatching { dataStore.data.first()[TogetherDisplayNameKey] }
                    .getOrNull()
                    ?.trim()
                    .orEmpty()
                    .ifBlank { Build.MODEL ?: getString(R.string.app_name) }
            withContext(Dispatchers.Main) {
                connection.service.joinTogether(pending, displayName)
            }
        }
    }


    override fun onStart() {
        super.onStart()
        isMusicServiceBound =
            bindService(
                Intent(this, MusicService::class.java),
                serviceConnection,
                BIND_AUTO_CREATE
            )
        playPendingDeepLinkSongIfReady()
    }

    private fun safeUnbindMusicService() {
        if (!isMusicServiceBound) return
        try {
            unbindService(serviceConnection)
        } catch (e: IllegalArgumentException) {
        } catch (e: Exception) {
            reportException(e)
        } finally {
            isMusicServiceBound = false
        }
    }

    override fun onStop() {
        // Cerrar la ventanita de PiP (deslizarla fuera) pausa el video, como en YouTube.
        if (android.os.SystemClock.elapsedRealtime() - leftPipAtMs < 1_500L) {
            playerConnection?.videoPlayerInstance?.value?.pause()
        }
        safeUnbindMusicService()
        super.onStop()
    }

    // ── Imagen en imagen (modo video) ─────────────────────────────────────
    private var videoPipEligible = false
    private var leftPipAtMs = 0L

    private fun hasPipFeature(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun buildVideoPipParams(): android.app.PictureInPictureParams {
        val builder = android.app.PictureInPictureParams.Builder()
            .setAspectRatio(android.util.Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(videoPipEligible)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    fun setVideoPipEligible(eligible: Boolean) {
        if (videoPipEligible == eligible) return
        videoPipEligible = eligible
        if (hasPipFeature()) runCatching { setPictureInPictureParams(buildVideoPipParams()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // En Android 12+ entra solo (setAutoEnterEnabled); antes hay que pedirlo aquí.
        if (videoPipEligible && Build.VERSION.SDK_INT < Build.VERSION_CODES.S && hasPipFeature()) {
            runCatching { enterPictureInPictureMode(buildVideoPipParams()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.dezzy.music.video.VideoPipState.inPip.value = isInPictureInPictureMode
        if (!isInPictureInPictureMode) leftPipAtMs = android.os.SystemClock.elapsedRealtime()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Only clear/stop presence when the activity is actually finishing (not on rotation)
        // and do not clear it for transient configuration changes.
        if (isFinishing && !isChangingConfigurations) {
            try { DiscordPresenceManager.stop() } catch (_: Exception) {}
        }

        val shouldStopOnTaskClear =
            if (!isFinishing) {
                false
            } else {
                dataStore.get(StopMusicOnTaskClearKey, false)
            }

        if (shouldStopOnTaskClear) {
            safeUnbindMusicService()
            stopService(Intent(this, MusicService::class.java))
            com.dezzy.music.connect.DezzyConnectSession.bind(null)
            playerConnection = null
        }
    }





    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::navController.isInitialized) {
            handleDeepLinkIntent(intent, navController)
        } else {
            pendingIntent = intent
        }
    }


    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dezzy Connect: otros Dezzy de tu grupo en la red de casa.
        com.dezzy.music.connect.DezzyConnectSession.init(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        // Edge-to-edge en todas las versiones: barras transparentes; el color de
        // marca lo pone SystemBarScrims (velo en Android 10+, barras sólidas en 8–9).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT
            ),
        )

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val initialLocale = PreferenceStore.get(AppLanguageKey)
                ?.takeUnless { it == SYSTEM_DEFAULT }
                ?.let { Locale.forLanguageTag(it) }
                ?: Locale.getDefault()
            setAppLocale(this, initialLocale)

            lifecycleScope.launch(Dispatchers.IO) {
                runCatching {
                    dataStore.data.first()[AppLanguageKey]
                }.onSuccess { lang ->
                    val targetLocale = lang
                        ?.takeUnless { it == SYSTEM_DEFAULT }
                        ?.let { Locale.forLanguageTag(it) }
                        ?: Locale.getDefault()
                    if (targetLocale != initialLocale) {
                        withContext(Dispatchers.Main) {
                            setAppLocale(this@MainActivity, targetLocale)
                            recreate()
                        }
                    }
                }
            }
        }

        // Sincroniza los "Me gusta" de Spotify cada 6 h como máximo
        // (Ajustes > Spotify > Sincronizar Me gusta).
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { com.dezzy.music.spotify.SpotifyFeatures.maybeAutoSyncLikes(this@MainActivity, database) }
        }

        lifecycleScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[DisableScreenshotKey] ?: false }
                .distinctUntilChanged()
                .collectLatest {
                    withContext(Dispatchers.Main) {
                        if (it) {
                            window.setFlags(
                                WindowManager.LayoutParams.FLAG_SECURE,
                                WindowManager.LayoutParams.FLAG_SECURE,
                            )
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                    }
                }
        }

        setContent {
            val navController = rememberNavController()
            LaunchedEffect(navController) {
                this@MainActivity.navController = navController
            }
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route
            val isAtHome = currentRoute == "home"

            val notificationPermissionLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
                    if (isGranted) {
                        playerConnection?.service?.refreshPlaybackNotification()
                    }
                }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }

                if (System.currentTimeMillis() - Updater.lastCheckTime > 1.days.inWholeMilliseconds) {
                    Updater.getLatestVersionName().onSuccess {
                        latestVersionName = it
                    }
                }
                UpdateNotificationManager.checkForUpdates(this@MainActivity)
            }

            // Use remembered instances so the same state object is used everywhere
            // (previously retrieving the composition local directly created different
            // instances in different composition scopes which caused the update
            // bottom sheet to not appear and overlay interactions to be blocked).
            val context = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.runtime.LaunchedEffect(Unit) {
                // Restore persistable URI permissions for wallpapers
                try {
                    val contentResolver = context.contentResolver
                    val prefs = context.dataStore.data.first()
                    listOf(
                        prefs[com.dezzy.music.constants.WallpaperUriKey],
                        prefs[com.dezzy.music.constants.WallpaperLandscapeUriKey],
                        prefs[com.dezzy.music.constants.VideoWallpaperUriKey],
                        prefs[com.dezzy.music.constants.VideoWallpaperLandscapeUriKey],
                        prefs[com.dezzy.music.constants.PlayerCustomImageUriKey]
                    ).forEach { uriString ->
                        if (!uriString.isNullOrBlank()) {
                            try {
                                val uri = android.net.Uri.parse(uriString)
                                contentResolver.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            } catch (e: Exception) {
                                // Ignore if permission is already held or cannot be requested
                            }
                        }
                    }
                } catch (e: Exception) {
                    // Ignore errors during permission restoration
                }
            }

            val bottomSheetPageState = remember { BottomSheetPageState() }
            val (appInterfaceTheme) = rememberEnumPreference(
                AppInterfaceThemeKey,
                defaultValue = AppInterfaceTheme.NORMAL,
            )
            val enableRecognitionBubble by rememberPreference(
                com.dezzy.music.constants.EnableRecognitionBubbleKey,
                defaultValue = false,
            )
            LaunchedEffect(enableRecognitionBubble) {
                if (enableRecognitionBubble && android.provider.Settings.canDrawOverlays(this@MainActivity)) {
                    com.dezzy.music.recognition.RecognitionBubbleService.startOverlay(this@MainActivity)
                } else if (!enableRecognitionBubble) {
                    com.dezzy.music.recognition.RecognitionBubbleService.stop(this@MainActivity)
                }
            }
            val (liquidGlassIntensity) = rememberEnumPreference(
                LiquidGlassIntensityKey,
                defaultValue = LiquidGlassIntensity.PURE,
            )
            val (disableBlur) = rememberPreference(DisableBlurKey, defaultValue = false)
            val isLiquidGlass = appInterfaceTheme == AppInterfaceTheme.LIQUID_GLASS
            val isNothing = appInterfaceTheme == AppInterfaceTheme.NOTHING
            val isStyledTheme = isLiquidGlass || isNothing
            // Hardware rendering + optimal display refresh rate lock for LiquidGlass (zero idle loop).
            val liquidGlassVsyncClock = rememberLiquidGlassVsyncClock(enabled = isLiquidGlass)
            // Single capture pipeline per API level (API 33+ Backdrop, API 31-32 Haze, API 23-30 zero-capture).
            val canUseBackdrop = isLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            val canUseHaze = isLiquidGlass && !canUseBackdrop && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val navHazeState = remember { HazeState() }
            val rootBackdrop = rememberLayerBackdrop()
            val menuState = remember { MenuState() }
            val uriHandler = LocalUriHandler.current
            val releaseNotesState = remember { mutableStateOf<String?>(null) }
            val updateSheetContent: @Composable ColumnScope.() -> Unit = { // receiver: ColumnScope
                Text(
                    text = stringResource(R.string.new_update_available),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(top = 16.dp)
                )

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {},
                    shape = CircleShape,
                    contentPadding = PaddingValues(
                        horizontal = 5.dp,
                        vertical = 5.dp
                    )
                ) {
                    Text(text = latestVersionName, style = MaterialTheme.typography.labelLarge)
                }

                Spacer(Modifier.height(12.dp))

                Box(modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                ) {
                    val notes = releaseNotesState.value
                    if (notes != null && notes.isNotBlank()) {
                        Markdown(
                            content = notes,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 8.dp)
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.release_notes_unavailable),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = {
                        com.dezzy.music.utils.InAppUpdateManager.startDownload(
                            context = this@MainActivity,
                            version = latestVersionName,
                            downloadUrl = Updater.getLatestDownloadUrl(),
                        )
                        bottomSheetPageState.dismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.update_text))
                }
            }

            // fetch release notes and show sheet when a new version is detected
            LaunchedEffect(latestVersionName) {
                if (Updater.isNewerVersion(latestVersionName, BuildConfig.VERSION_NAME)) {
                    Updater.getLatestReleaseNotes().onSuccess {
                        releaseNotesState.value = it
                    }.onFailure {
                        releaseNotesState.value = null
                    }

                    bottomSheetPageState.show(updateSheetContent)
                }
            }

            val enableDynamicTheme by rememberPreference(DynamicThemeKey, defaultValue = false)
            val customThemeColorValue by rememberPreference(CustomThemeColorKey, defaultValue = "default")
            val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
            val useSystemFont by rememberPreference(UseSystemFontKey, defaultValue = false)
            val lyricsSyncOffset by rememberPreference(LyricsSyncOffsetKey, defaultValue = 0)
            val isSystemInDarkTheme = isSystemInDarkTheme()
            val useDarkTheme =
                remember(darkTheme, isSystemInDarkTheme) {
                    if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
                }
            LaunchedEffect(useDarkTheme) {
                setSystemBarAppearance(useDarkTheme)
            }
            val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = true)
            val pureBlack = pureBlackEnabled && useDarkTheme

            val enableWallpaperTheme by rememberPreference(EnableWallpaperThemeKey, defaultValue = false)
            val wallpaperUri by rememberPreference(WallpaperUriKey, defaultValue = "")
            val wallpaperLandscapeUri by rememberPreference(WallpaperLandscapeUriKey, defaultValue = "")
            val wallpaperOpacity by rememberPreference(WallpaperOpacityKey, defaultValue = 0.5f)

            val enableVideoWallpaper by rememberPreference(EnableVideoWallpaperKey, defaultValue = false)
            val videoWallpaperUri by rememberPreference(VideoWallpaperUriKey, defaultValue = "")
            val videoWallpaperLandscapeUri by rememberPreference(VideoWallpaperLandscapeUriKey, defaultValue = "")
            val videoWallpaperOpacity by rememberPreference(VideoWallpaperOpacityKey, defaultValue = 0.5f)
            val isWallpaperActive = enableWallpaperTheme || enableVideoWallpaper

            val focusManager = LocalFocusManager.current
            var active by rememberSaveable {
                mutableStateOf(false)
            }
            // Will be initialized shortly after, we use a reference-based or late listener approach if needed,
            // or simply perform clean-up directly inside SearchBar / components.
            // Since query state is declared lower down, we can reset active and let the component handle text clear,
            // or reset text in search bar onClick. Let's keep it simple:
            val onActiveChange: (Boolean) -> Unit = { newActive ->
                active = newActive
                if (!newActive) {
                    focusManager.clearFocus()
                }
            }

            val customThemeSeedPalette = remember(customThemeColorValue) {
                if (customThemeColorValue.startsWith("#")) {
                    null
                } else if (customThemeColorValue.startsWith("seedPalette:")) {
                    ThemeSeedPaletteCodec.decodeFromPreference(customThemeColorValue)
                } else {
                    ThemePalettes
                        .findById(customThemeColorValue)
                        ?.let {
                            ThemeSeedPalette(
                                primary = it.primary,
                                secondary = it.secondary,
                                tertiary = it.tertiary,
                                neutral = it.neutral,
                            )
                        }
                }
            }

            val customThemeColor = remember(customThemeColorValue, customThemeSeedPalette) {
                if (customThemeColorValue.startsWith("#")) {
                    try {
                        val colorString = customThemeColorValue.removePrefix("#")
                        Color(android.graphics.Color.parseColor("#$colorString"))
                    } catch (e: Exception) {
                        DefaultThemeColor
                    }
                } else {
                    customThemeSeedPalette?.primary ?: DefaultThemeColor
                }
            }

            var themeColor by rememberSaveable(stateSaver = ColorSaver) {
                mutableStateOf(DefaultThemeColor)
            }

            LaunchedEffect(playerConnection, enableDynamicTheme, isSystemInDarkTheme, customThemeColor) {
                val playerConnection = playerConnection
                if (!enableDynamicTheme || playerConnection == null) {
                    themeColor = if (!enableDynamicTheme) customThemeColor else DefaultThemeColor
                    return@LaunchedEffect
                }
                playerConnection.service.currentMediaMetadata.collectLatest { song ->
                    if (song != null) {
                        withContext(Dispatchers.Default) {
                            try {
                                val result = imageLoader.execute(
                                    ImageRequest
                                        .Builder(this@MainActivity)
                                        .data(song.thumbnailUrl)
                                        .allowHardware(false)
                                        // Palette extraction doesn't need full-res art; decoding
                                        // the full bitmap on every song change wastes CPU/memory.
                                        .size(256)
                                        .build(),
                                )
                                val extractedColor = result.image?.toBitmap()?.extractThemeColor()
                                withContext(Dispatchers.Main) {
                                    themeColor = extractedColor ?: DefaultThemeColor
                                }
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    themeColor = DefaultThemeColor
                                }
                            }
                        }
                    } else {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            themeColor = DefaultThemeColor
                        } else {
                            themeColor = customThemeColor
                        }
                    }
                }
            }

            DezzyTheme(
                darkTheme = useDarkTheme,
                pureBlack = pureBlack,
                themeColor = themeColor,
                seedPalette = if (!enableDynamicTheme) customThemeSeedPalette else null,
                useSystemFont = useSystemFont,
                interfaceTheme = appInterfaceTheme,
                liquidGlassIntensity = liquidGlassIntensity,
                disableBlur = disableBlur,
            ) {
                // El fondo de la ventana sigue al tema de la app (modo oscuro propio,
                // negro puro, color dinámico) para que no asome un fondo distinto
                // mientras Compose dibuja en equipos lentos.
                val windowBackground = MaterialTheme.colorScheme.background
                LaunchedEffect(windowBackground) {
                    window.setBackgroundDrawable(
                        android.graphics.drawable.ColorDrawable(windowBackground.toArgb())
                    )
                }
                // Screens where wallpaper is allowed to show (home, library, settings only)
                val isWallpaperScreen = remember(currentRoute) {
                    currentRoute == "home" ||
                    currentRoute == "library" ||
                    currentRoute?.startsWith("settings") == true
                }

                BoxWithConstraints(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(
                                if (pureBlack && !(isWallpaperActive && isWallpaperScreen && !active)) Color.Black
                                else if (isWallpaperActive && isWallpaperScreen && !active) Color.Transparent
                                else MaterialTheme.colorScheme.surface
                            )
                ) {
                    val configuration = LocalConfiguration.current
                    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

                    // 1. Render Video Wallpaper under the UI (only on allowed screens)
                    if (enableVideoWallpaper && isWallpaperScreen && !active) {
                        val videoUri = if (isLandscape && videoWallpaperLandscapeUri.isNotEmpty()) videoWallpaperLandscapeUri else videoWallpaperUri
                        if (videoUri.isNotEmpty()) {
                            Box(modifier = Modifier.fillMaxSize().alpha(videoWallpaperOpacity)) {
                                VideoWallpaperPlayer(videoUri = videoUri)
                            }
                        }
                    } else if (enableWallpaperTheme && isWallpaperScreen && !active) {
                        // 2. Render Image Wallpaper under the UI (only on allowed screens)
                        val imageUri = if (isLandscape && wallpaperLandscapeUri.isNotEmpty()) wallpaperLandscapeUri else wallpaperUri
                        if (imageUri.isNotEmpty()) {
                            AsyncImage(
                                model = imageUri,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().alpha(wallpaperOpacity)
                            )
                        }
                    }

                    val focusManager = LocalFocusManager.current
                    val density = LocalDensity.current
                    val windowsInsets = WindowInsets.systemBars
                    val bottomInset = with(density) { windowsInsets.getBottom(density).toDp() }

                    val useRail = currentWindowAdaptiveInfo().windowSizeClass
                        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

                    val homeViewModel: HomeViewModel = hiltViewModel()
                    val accountImageUrl by homeViewModel.accountImageUrl.collectAsState()
                    val allLocalItems by homeViewModel.allLocalItems.collectAsState()
                    val allYtItems by homeViewModel.allYtItems.collectAsState()
                    val (previousTab) = rememberSaveable { mutableStateOf("home") }
                    val isYearInMusicScreen = currentRoute == "year_in_music"

                    val navigationItems = remember { Screens.MainScreens }
                    val (slimNav) = rememberPreference(SlimNavBarKey, defaultValue = false)
                    val (useNewMiniPlayerDesign) = rememberPreference(UseNewMiniPlayerDesignKey, defaultValue = true)
                    val (useUnifiedDock) = rememberPreference(UseUnifiedDockKey, defaultValue = false)
                    val dockScrollConnection = rememberDockScrollConnection()
                    val (savedMiniPlayerAnchor, setSavedMiniPlayerAnchor) = rememberPreference(
                        MiniPlayerLastAnchorKey,
                        defaultValue = COLLAPSED_ANCHOR
                    )
                    val defaultOpenTab by rememberEnumPreference(DefaultOpenTabKey, NavigationTab.HOME)
                    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)
                    val tabOpenedFromShortcut =
                        remember {
                            when (intent?.action) {
                                ACTION_LIBRARY -> NavigationTab.LIBRARY
                                ACTION_SEARCH -> NavigationTab.SEARCH
                                else -> null
                            }
                        }

                    val topLevelScreens =
                        listOf(
                            Screens.Home.route,
                            Screens.Search.route,
                            Screens.Library.route,
                            Screens.Together.route,
                            Screens.MoodAndGenres.route,
                            "settings",
                        )

                    val (query, onQueryChange) =
                        rememberSaveable(stateSaver = TextFieldValue.Saver) {
                            mutableStateOf(TextFieldValue())
                        }





                    var searchSource by rememberEnumPreference(SearchSourceKey, SearchSource.ONLINE)
                    val (losslessEnabled) = rememberPreference(
                        com.dezzy.music.lossless.LosslessEnabledKey, defaultValue = false,
                    )
                    val (hasShownWelcomeLogin, setHasShownWelcomeLogin) = rememberPreference(
                        com.dezzy.music.constants.HasShownWelcomeLoginKey, defaultValue = false
                    )
                    val (hasShownPlatformExpansion, setHasShownPlatformExpansion) = rememberPreference(
                        com.dezzy.music.constants.HasShownPlatformExpansionWelcomeKey, defaultValue = false
                    )
                    // Si la función lossless se desactivó pero la fuente quedó fijada en
                    // LOSSLESS, la tratamos como ONLINE.
                    val effectiveSearchSource =
                        if (searchSource == SearchSource.LOSSLESS && !losslessEnabled) {
                            SearchSource.ONLINE
                        } else {
                            searchSource
                        }

                    val searchBarFocusRequester = remember { FocusRequester() }

                    val onSearch: (String) -> Unit = {
                        if (it.isNotEmpty()) {
                            onActiveChange(false)
                            navController.navigate("search/${URLEncoder.encode(it, "UTF-8")}")
                            if (!pauseSearchHistory) {
                                database.query {
                                    insert(SearchHistory(query = it))
                                }
                            }
                        }
                    }

                    var openSearchImmediately: Boolean by remember {
                        mutableStateOf(intent?.action == ACTION_SEARCH)
                    }

                    val shouldShowSearchBar =
                        remember(active, navBackStackEntry) {
                            active ||
                                    navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route } ||
                                    navBackStackEntry?.destination?.route?.startsWith("search/") == true
                        }

                    val shouldShowNavigationBar =
                        remember(navBackStackEntry, active) {
                            navBackStackEntry?.destination?.route == null ||
                                    navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route } &&
                                    !active
                        }

                    val shouldShowHomeShuffleButton =
                        currentRoute == Screens.Home.route

                    // En tema Normal: NavigationBar M3 acoplada al borde. En LiquidGlass / Nothing:
                    // barra flotante con píldora deslizante.
                    val dockedNav = !isStyledTheme
                    val navVisibleHeight = when {
                        dockedNav -> DockedNavigationBarHeight
                        slimNav -> SlimFloatingToolbarHeight
                        else -> FloatingToolbarHeight
                    }

                    fun getBottomNavPadding(): Dp {
                        return if (shouldShowNavigationBar && !useRail) navVisibleHeight else 0.dp
                    }

                    val floatingBarsBottomPadding = if (dockedNav) 0.dp else FloatingToolbarBottomPadding

                    val bottomNavigationBarHeight by animateDpAsState(
                        targetValue = if (shouldShowNavigationBar && !useRail) navVisibleHeight else 0.dp,
                        animationSpec = NavigationBarAnimationSpec,
                        label = "",
                    )

                    val playerBottomSheetState =
                        rememberBottomSheetState(
                            dismissedBound = 0.dp,
                            collapsedBound =
                                bottomInset +
                                        (if (shouldShowNavigationBar && !useRail) floatingBarsBottomPadding else 0.dp) +
                                        getBottomNavPadding() +
                                        (if (useNewMiniPlayerDesign) MiniPlayerBottomSpacing else 0.dp) +
                                        MiniPlayerHeight,
                            expandedBound = maxHeight,
                        )

                    val miniPlayerAnchor by remember {
                        derivedStateOf {
                            when {
                                playerBottomSheetState.isExpanded -> EXPANDED_ANCHOR
                                playerBottomSheetState.isDismissed -> DISMISSED_ANCHOR
                                else -> COLLAPSED_ANCHOR
                            }
                        }
                    }

                    var miniPlayerAnchorPersistenceEnabled by remember(playerConnection) {
                        mutableStateOf(false)
                    }

                    LaunchedEffect(miniPlayerAnchor, isYearInMusicScreen, miniPlayerAnchorPersistenceEnabled) {
                        if (!isYearInMusicScreen && miniPlayerAnchorPersistenceEnabled) {
                            setSavedMiniPlayerAnchor(miniPlayerAnchor)
                        }
                    }

                    var yearInMusicSavedPlayerAnchor by rememberSaveable { mutableStateOf(-1) }

                    LaunchedEffect(isYearInMusicScreen) {
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        if (isYearInMusicScreen) {
                            controller.systemBarsBehavior =
                                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            controller.hide(WindowInsetsCompat.Type.statusBars())
                        } else {
                            controller.show(WindowInsetsCompat.Type.statusBars())
                        }
                    }

                    LaunchedEffect(isYearInMusicScreen, playerConnection) {
                        val player = playerConnection?.player ?: return@LaunchedEffect

                        if (isYearInMusicScreen) {
                            if (yearInMusicSavedPlayerAnchor == -1) {
                                yearInMusicSavedPlayerAnchor =
                                    when {
                                        playerBottomSheetState.isExpanded -> EXPANDED_ANCHOR
                                        playerBottomSheetState.isCollapsed -> COLLAPSED_ANCHOR
                                        playerBottomSheetState.isDismissed -> DISMISSED_ANCHOR
                                        else -> COLLAPSED_ANCHOR
                                    }
                            }

                            if (!playerBottomSheetState.isDismissed) {
                                playerBottomSheetState.dismiss()
                            }
                        } else if (yearInMusicSavedPlayerAnchor != -1) {
                            val anchorToRestore = yearInMusicSavedPlayerAnchor
                            yearInMusicSavedPlayerAnchor = -1

                            if (player.currentMediaItem == null) {
                                playerBottomSheetState.dismiss()
                            } else {
                                when (anchorToRestore) {
                                    EXPANDED_ANCHOR -> playerBottomSheetState.expandSoft()
                                    COLLAPSED_ANCHOR -> playerBottomSheetState.collapseSoft()
                                    DISMISSED_ANCHOR -> playerBottomSheetState.dismiss()
                                    else -> playerBottomSheetState.collapseSoft()
                                }
                            }
                        }
                    }



                    val playerAwareWindowInsets =
                        remember(
                            useRail,
                            bottomInset,
                            shouldShowNavigationBar,
                            playerBottomSheetState.isDismissed,
                        ) {
                            var bottom = bottomInset
                            if (shouldShowNavigationBar && !useRail) bottom += getBottomNavPadding()
                            if (!playerBottomSheetState.isDismissed) bottom += MiniPlayerHeight
                            windowsInsets
                                .only((if(useRail) {
                                    WindowInsetsSides.Right
                                } else WindowInsetsSides.Horizontal) + WindowInsetsSides.Top)
                                .add(WindowInsets(top = AppBarHeight, bottom = bottom))
                        }

                    val searchBarScrollBehavior =
                        appBarScrollBehavior(
                            canScroll = {
                                navBackStackEntry?.destination?.route?.startsWith("search/") == false &&
                                        (playerBottomSheetState.isCollapsed || playerBottomSheetState.isDismissed)
                            },
                        )
                    val topAppBarScrollBehavior =
                        appBarScrollBehavior(
                            canScroll = {
                                navBackStackEntry?.destination?.route?.startsWith("search/") == false &&
                                        (playerBottomSheetState.isCollapsed || playerBottomSheetState.isDismissed)
                            },
                        )

                    var previousRoute by rememberSaveable { mutableStateOf<String?>(null) }

                    LaunchedEffect(navBackStackEntry) {
                        val currentRoute = navBackStackEntry?.destination?.route
                        val wasOnNonTopLevelScreen = previousRoute != null &&
                                previousRoute !in topLevelScreens &&
                                previousRoute?.startsWith("search/") != true
                        val isReturningToHomeOrLibrary = currentRoute == Screens.Home.route ||
                                currentRoute == Screens.Library.route

                        if (wasOnNonTopLevelScreen && isReturningToHomeOrLibrary) {
                            searchBarScrollBehavior.state.resetHeightOffset()
                            topAppBarScrollBehavior.state.resetHeightOffset()
                        }

                        previousRoute = currentRoute

                        if (navBackStackEntry?.destination?.route?.startsWith("search/") == true) {
                            val searchQuery =
                                withContext(Dispatchers.IO) {
                                    if (navBackStackEntry
                                            ?.arguments
                                            ?.getString(
                                                "query",
                                            )!!
                                            .contains(
                                                "%",
                                            )
                                    ) {
                                        navBackStackEntry?.arguments?.getString(
                                            "query",
                                        )!!
                                    } else {
                                        URLDecoder.decode(
                                            navBackStackEntry?.arguments?.getString("query")!!,
                                            "UTF-8"
                                        )
                                    }
                                }
                            onQueryChange(
                                TextFieldValue(
                                    searchQuery,
                                    TextRange(searchQuery.length)
                                )
                            )
                        } else if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route } || navBackStackEntry?.destination?.route in topLevelScreens) {
                            onQueryChange(TextFieldValue())
                            if (navBackStackEntry?.destination?.route != Screens.Home.route) {
                                searchBarScrollBehavior.state.resetHeightOffset()
                                topAppBarScrollBehavior.state.resetHeightOffset()
                            }
                        }
                    }
                    LaunchedEffect(active) {
                        if (active) {
                            searchBarScrollBehavior.state.resetHeightOffset()
                            topAppBarScrollBehavior.state.resetHeightOffset()
                            searchBarFocusRequester.requestFocus()
                        }
                    }

                    var restoredMiniPlayerAnchor by remember(playerConnection) { mutableStateOf(false) }

                    LaunchedEffect(playerConnection, savedMiniPlayerAnchor, isYearInMusicScreen) {
                        if (restoredMiniPlayerAnchor) return@LaunchedEffect
                        val player = playerConnection?.player ?: return@LaunchedEffect
                        val connection = playerConnection ?: return@LaunchedEffect
                        connection.queueRestoreCompleted.first { it }
                        if (player.currentMediaItem == null) {
                            if (!playerBottomSheetState.isDismissed) {
                                playerBottomSheetState.dismiss()
                            }
                        } else {
                            if (!isYearInMusicScreen) {
                                // Honor the persisted anchor: if the user left the app with the
                                // player expanded, bring them back to the expanded player. The
                                // old unconditional collapseSoft() kicked users out of the
                                // player on every Activity recreation.
                                when (savedMiniPlayerAnchor) {
                                    EXPANDED_ANCHOR -> playerBottomSheetState.expandSoft()
                                    else -> playerBottomSheetState.collapseSoft()
                                }
                            }
                        }
                        restoredMiniPlayerAnchor = true
                        miniPlayerAnchorPersistenceEnabled = true
                    }

                    DisposableEffect(playerConnection, playerBottomSheetState) {
                        val player =
                            playerConnection?.player ?: return@DisposableEffect onDispose { }
                        val listener =
                            object : Player.Listener {
                                override fun onMediaItemTransition(
                                    mediaItem: MediaItem?,
                                    reason: Int,
                                ) {
                                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                                        mediaItem != null &&
                                        playerBottomSheetState.isDismissed &&
                                        !isYearInMusicScreen
                                    ) {
                                        playerBottomSheetState.collapseSoft()
                                    }
                                }
                            }
                        player.addListener(listener)
                        onDispose {
                            player.removeListener(listener)
                        }
                    }

                    var shouldShowTopBar by rememberSaveable { mutableStateOf(false) }

                    LaunchedEffect(navBackStackEntry) {
                        shouldShowTopBar =
                            !active && navBackStackEntry?.destination?.route in topLevelScreens && navBackStackEntry?.destination?.route != "settings" && navBackStackEntry?.destination?.route != Screens.Home.route
                    }

                    val coroutineScope = rememberCoroutineScope()
                    var sharedSong: SongItem? by remember {
                        mutableStateOf(null)
                    }

                    LaunchedEffect(Unit) {
                        if (pendingIntent != null) {
                            handleDeepLinkIntent(pendingIntent!!, navController)
                            pendingIntent = null
                        } else {
                            handleDeepLinkIntent(intent, navController)
                        }
                    }

                    var showStarDialog by remember { mutableStateOf(false) }

                    LaunchedEffect(Unit) {
                        delay(3000)

                        withContext(Dispatchers.IO) {
                            val current = dataStore[LaunchCountKey] ?: 0
                            val newCount = current + 1
                            dataStore.edit { prefs ->
                                prefs[LaunchCountKey] = newCount
                            }
                        }

                        val shouldShow = withContext(Dispatchers.IO) {
                            val hasPressed = dataStore[HasPressedStarKey] ?: false
                            val remindAfter = dataStore[RemindAfterKey] ?: 3
                            !hasPressed && (dataStore[LaunchCountKey] ?: 0) >= remindAfter
                        }

                        if (shouldShow) {
                            var waited = 0L
                            val waitStep = 500L
                            val maxWait = 30_000L
                            while (bottomSheetPageState.isVisible && waited < maxWait) {
                                delay(waitStep)
                                waited += waitStep
                            }
                            showStarDialog = true
                        }
                    }


                    val currentTitleRes = remember(navBackStackEntry) {
                        when (navBackStackEntry?.destination?.route) {
                            Screens.Home.route -> R.string.home
                            Screens.Search.route -> R.string.search
                            Screens.Library.route -> R.string.filter_library
                            else -> null
                        }
                    }

                    var showAccountDialog by remember { mutableStateOf(false) }

                    val djViewModel: com.dezzy.music.ui.screens.DJDezzyViewModel = androidx.hilt.navigation.compose.hiltViewModel()

                    CompositionLocalProvider(
                        LocalDatabase provides database,
                        LocalContentColor provides if (pureBlack) Color.White else contentColorFor(MaterialTheme.colorScheme.surface),
                        LocalPlayerConnection provides playerConnection,
                        LocalDjViewModel provides djViewModel,
                        LocalPlayerAwareWindowInsets provides playerAwareWindowInsets,
                        LocalDownloadUtil provides downloadUtil,
                        LocalShimmerTheme provides ShimmerTheme,
                        LocalSyncUtils provides syncUtils,
                        LocalBottomSheetPageState provides bottomSheetPageState,
                        LocalMenuState provides menuState,
                        LocalLiquidGlassBackdrop provides if (canUseBackdrop) rootBackdrop else null,
                        LocalLiquidGlassHazeState provides if (canUseHaze) navHazeState else null,
                        LocalLiquidGlassVsyncClock provides if (isLiquidGlass) liquidGlassVsyncClock else null,
                    ) {
                        Row {
                            AnimatedVisibility(useRail && shouldShowNavigationBar) {
                                NavigationRail(
                                    containerColor = if (isNothing || pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer,
                                    contentColor = if (isNothing || pureBlack) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    header = { Spacer(Modifier.height(24.dp)) }
                                ) {
                                    navigationItems.fastForEach { screen ->
                                        val isSelected =
                                            navBackStackEntry?.destination?.hierarchy?.any { it.route == screen.route } == true

                                        NavigationRailItem(
                                            selected = isSelected,
                                            icon = {
                                                Icon(
                                                    painter = painterResource(
                                                        id = if (isSelected) screen.iconIdActive else screen.iconIdInactive
                                                    ),
                                                    contentDescription = null,
                                                )
                                            },
                                            label = {
                                                if (!slimNav) {
                                                    Text(
                                                        text = stringResource(screen.titleId),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }

                                            },
                                            onClick = {
                                                val wasPlayerActive = playerBottomSheetState.isExpanded

                                                if(wasPlayerActive) {
                                                    playerBottomSheetState.collapse(spring())
                                                }

                                                if (screen.route == Screens.Search.route) {
                                                    onActiveChange(true)
                                                } else if (isSelected) {
                                                    if(wasPlayerActive) return@NavigationRailItem

                                                    navController.currentBackStackEntry?.savedStateHandle?.set("scrollToTop", true)
                                                    coroutineScope.launch {
                                                        searchBarScrollBehavior.state.resetHeightOffset()
                                                    }
                                                } else {
                                                    navController.navigate(screen.route) {
                                                        popUpTo(navController.graph.startDestinationId) {
                                                            saveState = true
                                                        }
                                                        launchSingleTop = true
                                                        restoreState = true
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            // Bienvenida multi-plataforma en 2 modos (Propuesta A):
                            // Modo 1 (primerizo): todas las tarjetas de inicio de sesión.
                            // Modo 2 (usuario existente): detecta servicios conectados y muestra solo faltantes.
                            val welcomePrefsSnapshot by dataStore.data.collectAsState(initial = null)
                            var welcomeBaseline by remember { mutableStateOf<Set<WelcomePlatform>?>(null) }
                            val loadedWelcomePrefs = welcomePrefsSnapshot
                            if (loadedWelcomePrefs != null) {
                                val connectedWelcomePlatforms = remember(
                                    loadedWelcomePrefs[SpotifySpDcKey],
                                    loadedWelcomePrefs[InnerTubeCookieKey],
                                    loadedWelcomePrefs[ExternalPlatformTokensJsonKey],
                                ) {
                                    detectConnectedWelcomePlatforms(
                                        spotifySpDc = loadedWelcomePrefs[SpotifySpDcKey].orEmpty(),
                                        innerTubeCookie = loadedWelcomePrefs[InnerTubeCookieKey].orEmpty(),
                                        externalTokensJson = loadedWelcomePrefs[ExternalPlatformTokensJsonKey].orEmpty(),
                                    )
                                }
                                val baseline = welcomeBaseline
                                    ?: connectedWelcomePlatforms.also { welcomeBaseline = it }
                                val welcomeState = resolveWelcomeDisplayState(
                                    hasShownWelcomeLogin = loadedWelcomePrefs[HasShownWelcomeLoginKey] ?: false,
                                    hasShownPlatformExpansion =
                                        loadedWelcomePrefs[HasShownPlatformExpansionWelcomeKey] ?: false,
                                    connectedPlatforms = connectedWelcomePlatforms,
                                    baselineBeforeSession = baseline,
                                )
                                LaunchedEffect(
                                    welcomeState.mode,
                                    loadedWelcomePrefs[HasShownWelcomeLoginKey],
                                    loadedWelcomePrefs[HasShownPlatformExpansionWelcomeKey],
                                ) {
                                    if (loadedWelcomePrefs[HasShownWelcomeLoginKey] == true &&
                                        loadedWelcomePrefs[HasShownPlatformExpansionWelcomeKey] != true &&
                                        welcomeState.mode == WelcomeDisplayMode.HIDDEN
                                    ) {
                                        setHasShownPlatformExpansion(true)
                                    }
                                }
                                if (welcomeState.shouldShow &&
                                    navBackStackEntry?.destination?.route == Screens.Home.route
                                ) {
                                    WelcomeScreen(
                                        mode = welcomeState.mode,
                                        connectedPlatforms = connectedWelcomePlatforms,
                                        baselineBeforeSession = baseline,
                                        onPlatformLogin = { platform ->
                                            when (platform) {
                                                WelcomePlatform.YOUTUBE_MUSIC ->
                                                    navController.navigate(buildLoginRoute())
                                                WelcomePlatform.SPOTIFY ->
                                                    navController.navigate("settings/spotify/login")
                                                WelcomePlatform.DEEZER ->
                                                    navController.navigate("settings/platform/deezer/login")
                                                WelcomePlatform.SOUNDCLOUD ->
                                                    navController.navigate("settings/platform/soundcloud/login")
                                                WelcomePlatform.APPLE_MUSIC ->
                                                    navController.navigate("settings/platform/apple_music/login")
                                                WelcomePlatform.TIDAL ->
                                                    navController.navigate("settings/platform/tidal/login")
                                            }
                                        },
                                        onFinish = {
                                            if (!hasShownWelcomeLogin) setHasShownWelcomeLogin(true)
                                            if (!hasShownPlatformExpansion) setHasShownPlatformExpansion(true)
                                        },
                                    )
                                }
                            }

                            Scaffold(
                                containerColor = if ((isWallpaperActive && isWallpaperScreen && !active) || isNothing) Color.Transparent else MaterialTheme.colorScheme.background,
                                topBar = {
                                    if (shouldShowTopBar) {
                                        val shouldUseFloatingTopBar = remember(navBackStackEntry, isStyledTheme) {
                                            isStyledTheme ||
                                                    navBackStackEntry?.destination?.route == Screens.Home.route ||
                                                    navBackStackEntry?.destination?.route == Screens.MoodAndGenres.route ||
                                                    navBackStackEntry?.destination?.route == Screens.Library.route
                                        }
                                        val shouldShowBlurBackground = remember(navBackStackEntry, isStyledTheme) {
                                            shouldUseFloatingTopBar && !isStyledTheme
                                        }

                                        val surfaceColor = MaterialTheme.colorScheme.surface
                                        val currentScrollBehavior = if (shouldUseFloatingTopBar) searchBarScrollBehavior else topAppBarScrollBehavior

                                        Box(
                                            modifier = Modifier.offset {
                                                IntOffset(
                                                    x = 0,
                                                    y = currentScrollBehavior.state.heightOffset.toInt()
                                                )
                                            }
                                        ) {
                                            // Gradient shadow background
                                            if (shouldShowBlurBackground) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(AppBarHeight + with(LocalDensity.current) {
                                                            WindowInsets.systemBars.getTop(
                                                                LocalDensity.current
                                                            ).toDp()
                                                        })
                                                        .background(
                                                            Brush.verticalGradient(
                                                                colors = listOf(
                                                                    surfaceColor.copy(alpha = 0.95f),
                                                                    surfaceColor.copy(alpha = 0.85f),
                                                                    surfaceColor.copy(alpha = 0.6f),
                                                                    Color.Transparent
                                                                )
                                                            )
                                                        )
                                                )
                                            }

                                            TopAppBar(
                                                windowInsets = WindowInsets.safeDrawing.only((if(useRail) {
                                                    WindowInsetsSides.Right
                                                } else WindowInsetsSides.Horizontal) + WindowInsetsSides.Top),
                                                title = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(
                                                            text = stringResource(R.string.app_name),
                                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                },
                                                actions = {
                                                    com.dezzy.music.ui.component.DevicesButton()
                                                    // Botón de Amigos oculto temporalmente (integración social intacta,
                                                    // se reactivará en el futuro). Ruta "social" sigue registrada en NavigationBuilder.
                                                    /*
                                                    IconButton(onClick = { navController.navigate("social") }) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.social_friends),
                                                            contentDescription = "Amigos"
                                                        )
                                                    }
                                                    */
                                                    // Botón de Music Map oculto temporalmente (pantalla y ruta "music_map"
                                                    // intactas, se usará en próximas integraciones).
                                                    /*
                                                    IconButton(onClick = { navController.navigate("music_map") }) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.resource_public),
                                                            contentDescription = "Music Map"
                                                        )
                                                    }
                                                    */
                                                    IconButton(onClick = { navController.navigate("history") }) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.history),
                                                            contentDescription = stringResource(R.string.history)
                                                        )
                                                    }
                                                    IconButton(onClick = { navController.navigate("stats") }) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.stats),
                                                            contentDescription = stringResource(R.string.stats)
                                                        )
                                                    }
                                                    IconButton(onClick = { navController.navigate("new_release") }) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.notifications),
                                                            contentDescription = stringResource(R.string.new_release_albums)
                                                        )
                                                    }
                                                    IconButton(onClick = { navController.navigate("settings/accounts") }) {
                                                        BadgedBox(badge = {
                                                            if (Updater.isNewerVersion(latestVersionName, BuildConfig.VERSION_NAME)) {
                                                                Badge()
                                                            }
                                                        }) {
                                                            if (accountImageUrl != null) {
                                                                AsyncImage(
                                                                    model = accountImageUrl,
                                                                    contentDescription = stringResource(R.string.account),
                                                                    modifier = Modifier
                                                                        .size(24.dp)
                                                                        .clip(CircleShape)
                                                                )
                                                            } else {
                                                                Icon(
                                                                    painter = painterResource(R.drawable.account),
                                                                    contentDescription = stringResource(R.string.account),
                                                                    modifier = Modifier.size(24.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                                scrollBehavior = if (shouldUseFloatingTopBar) searchBarScrollBehavior else topAppBarScrollBehavior,
                                                colors = TopAppBarDefaults.topAppBarColors(
                                                    containerColor = if (shouldUseFloatingTopBar) Color.Transparent else if (pureBlack) Color.Black else MaterialTheme.colorScheme.surface,
                                                    scrolledContainerColor = if (shouldUseFloatingTopBar) Color.Transparent else if (pureBlack) Color.Black else MaterialTheme.colorScheme.surface,
                                                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                                                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            )
                                        }
                                    }
                                    AnimatedVisibility(
                                        visible = active || 
                                                  navBackStackEntry?.destination?.route?.startsWith("search/") == true ||
                                                  navBackStackEntry?.destination?.route == "search",
                                        enter = fadeIn(animationSpec = tween(durationMillis = 300)),
                                        exit = fadeOut(animationSpec = tween(durationMillis = 200))
                                    ) {
                                        TopSearch(
                                            query = query,
                                            onQueryChange = onQueryChange,
                                            onSearch = onSearch,
                                            active = active,
                                            onActiveChange = onActiveChange,
                                            placeholder = {
                                                Text(
                                                    text = stringResource(
                                                        when (effectiveSearchSource) {
                                                            SearchSource.LOCAL -> R.string.search_library
                                                            SearchSource.ONLINE -> R.string.search_yt_music
                                                            SearchSource.LOSSLESS -> R.string.search_lossless
                                                        }
                                                    ),
                                                )
                                            },
                                            leadingIcon = {
                                                IconButton(
                                                    onClick = {
                                                        when {
                                                            active -> onActiveChange(false)
                                                            !navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route } -> {
                                                                navController.navigateUp()
                                                            }

                                                            else -> onActiveChange(true)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        when {
                                                            active -> {}
                                                            !navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route } -> {
                                                                navController.backToMain()
                                                            }
                                                            else -> {}
                                                        }
                                                    },
                                                ) {
                                                    Icon(
                                                        painterResource(
                                                            if (active ||
                                                                !navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }
                                                            ) {
                                                                R.drawable.arrow_back
                                                            } else {
                                                                R.drawable.search
                                                            },
                                                        ),
                                                        contentDescription = null,
                                                    )
                                                }
                                            },
                                            trailingIcon = {
                                                Row {
                                                    if (active) {
                                                        if (query.text.isNotEmpty()) {
                                                            IconButton(
                                                                onClick = {
                                                                    onQueryChange(
                                                                        TextFieldValue(
                                                                            ""
                                                                        )
                                                                    )
                                                                },
                                                            ) {
                                                                Icon(
                                                                    painter = painterResource(R.drawable.close),
                                                                    contentDescription = null,
                                                                )
                                                            }
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                // Ciclo: YouTube → Local → (Lossless si está activo) → YouTube
                                                                searchSource = effectiveSearchSource.next(losslessEnabled)
                                                            },
                                                        ) {
                                                            Icon(
                                                                painter = painterResource(
                                                                    when (effectiveSearchSource) {
                                                                        SearchSource.LOCAL -> R.drawable.library_music
                                                                        SearchSource.ONLINE -> R.drawable.language
                                                                        SearchSource.LOSSLESS -> R.drawable.graphic_eq
                                                                    },
                                                                ),
                                                                contentDescription = null,
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                            modifier =
                                                Modifier
                                                    .focusRequester(searchBarFocusRequester)
                                                    .let { with(this@BoxWithConstraints) { it.align(Alignment.TopCenter) } },
                                            focusRequester = searchBarFocusRequester,
                                            colors = if (pureBlack && active) {
                                                SearchBarDefaults.colors(
                                                    containerColor = Color.Black,
                                                    dividerColor = Color.DarkGray,
                                                    inputFieldColors = TextFieldDefaults.colors(
                                                        focusedTextColor = Color.White,
                                                        unfocusedTextColor = Color.Gray,
                                                        focusedContainerColor = Color.Transparent,
                                                        unfocusedContainerColor = Color.Transparent,
                                                        cursorColor = Color.White,
                                                        focusedIndicatorColor = Color.Transparent,
                                                        unfocusedIndicatorColor = Color.Transparent,
                                                    )
                                                )
                                            } else {
                                                SearchBarDefaults.colors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                                )
                                            }
                                        ) {
                                            Column(
                                                modifier =
                                                    Modifier
                                                        .fillMaxSize()
                                                        .padding(bottom = if (!playerBottomSheetState.isDismissed && currentRoute != "music_map" && currentRoute != "dj_dezzy") MiniPlayerHeight else 0.dp)
                                                        .navigationBarsPadding(),
                                            ) {
                                            // Fase 3: la fuente se elige con chips visibles.
                                            com.dezzy.music.ui.screens.search.SearchSourceChips(
                                                current = effectiveSearchSource,
                                                losslessEnabled = losslessEnabled,
                                                onSelect = { searchSource = it },
                                            )
                                            Crossfade(
                                                targetState = effectiveSearchSource,
                                                label = "",
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f),
                                            ) { searchSource ->
                                                when (searchSource) {
                                                    SearchSource.LOSSLESS ->
                                                        com.dezzy.music.ui.screens.LosslessSearchScreen(
                                                            query = query.text,
                                                            navController = navController,
                                                            onDismiss = { onActiveChange(false) },
                                                            pureBlack = pureBlack,
                                                        )

                                                    SearchSource.LOCAL ->
                                                        LocalSearchScreen(
                                                            query = query.text,
                                                            navController = navController,
                                                            onDismiss = { onActiveChange(false) },
                                                            pureBlack = pureBlack,
                                                        )

                                                    SearchSource.ONLINE ->
                                                        OnlineSearchScreen(
                                                            query = query.text,
                                                            onQueryChange = onQueryChange,
                                                            navController = navController,
                                                            onSearch = {
                                                                navController.navigate(
                                                                    "search/${
                                                                        URLEncoder.encode(
                                                                            it,
                                                                            "UTF-8"
                                                                        )
                                                                    }"
                                                                )
                                                                if (!pauseSearchHistory) {
                                                                    database.query {
                                                                        insert(SearchHistory(query = it))
                                                                    }
                                                                }
                                                            },
                                                            onDismiss = { onActiveChange(false) },
                                                            pureBlack = pureBlack
                                                        )
                                                }
                                            }
                                            }
                                        }
                                    }
                                },
                                bottomBar = {
                                    Box {
                                        val showUnifiedDock =
                                            useUnifiedDock &&
                                                !useRail &&
                                                shouldShowNavigationBar &&
                                                currentRoute != "music_map" &&
                                                currentRoute != "dj_dezzy"
                                        // Hide the mini player on the immersive Music Map screen.
                                        if (currentRoute != "music_map" && currentRoute != "dj_dezzy") {
                                            BottomSheetPlayer(
                                                state = playerBottomSheetState,
                                                navController = navController,
                                                pureBlack = pureBlack,
                                                lyricsSyncOffset = lyricsSyncOffset,
                                                hideCollapsedBar = showUnifiedDock,
                                            )
                                        }

                                        if(useRail) return@Box

                                        if (showUnifiedDock) {
                                            val dockSlideDistance = bottomInset + floatingBarsBottomPadding + 140.dp
                                            Box(
                                                contentAlignment = Alignment.BottomCenter,
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .offset {
                                                        val slideOffset = dockSlideDistance *
                                                            playerBottomSheetState.progress.coerceIn(0f, 1f)
                                                        IntOffset(x = 0, y = slideOffset.roundToPx())
                                                    }
                                                    .padding(
                                                        start = FloatingToolbarHorizontalPadding,
                                                        end = FloatingToolbarHorizontalPadding,
                                                        bottom = bottomInset + 10.dp,
                                                    ),
                                            ) {
                                                UnifiedFloatingDock(
                                                    items = navigationItems,
                                                    scrollConnection = dockScrollConnection,
                                                    pureBlack = pureBlack,
                                                    isSelected = { screen ->
                                                        navBackStackEntry?.destination?.hierarchy?.any { it.route == screen.route } == true
                                                    },
                                                    onItemClick = { screen, isSelected ->
                                                        if (screen.route == Screens.Search.route) {
                                                            onActiveChange(true)
                                                        } else if (isSelected) {
                                                            navController.currentBackStackEntry?.savedStateHandle?.set(
                                                                "scrollToTop",
                                                                true,
                                                            )
                                                            coroutineScope.launch {
                                                                searchBarScrollBehavior.state.resetHeightOffset()
                                                            }
                                                        } else {
                                                            navController.navigate(screen.route) {
                                                                popUpTo(navController.graph.startDestinationId) {
                                                                    saveState = true
                                                                }
                                                                launchSingleTop = true
                                                                restoreState = true
                                                            }
                                                        }
                                                    },
                                                    onExpandPlayer = { playerBottomSheetState.expandSoft() },
                                                )
                                            }
                                            return@Box
                                        }

                                        val navSlideDistance =
                                            bottomInset + floatingBarsBottomPadding + navVisibleHeight

                                        Box(
                                            modifier =
                                                Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .height(navSlideDistance)
                                                    .offset {
                                                        if (bottomNavigationBarHeight == 0.dp) {
                                                            IntOffset(
                                                                x = 0,
                                                                y = navSlideDistance.roundToPx(),
                                                            )
                                                        } else {
                                                            val slideOffset =
                                                                navSlideDistance *
                                                                        playerBottomSheetState.progress.coerceIn(
                                                                            0f,
                                                                            1f,
                                                                        )
                                                            val hideOffset =
                                                                navSlideDistance *
                                                                        (1 - bottomNavigationBarHeight.coerceAtMost(
                                                                            navVisibleHeight
                                                                        ) / navVisibleHeight)
                                                            IntOffset(
                                                                x = 0,
                                                                y = (slideOffset + hideOffset).roundToPx(),
                                                            )
                                                        }
                                                    },
                                        ) {
                                            if (dockedNav) {
                                                DezzyNavigationBar(
                                                    items = navigationItems,
                                                    pureBlack = pureBlack,
                                                    bottomInset = bottomInset,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .fillMaxWidth()
                                                        .height(navSlideDistance),
                                                    isSelected = { screen ->
                                                        navBackStackEntry?.destination?.hierarchy?.any { it.route == screen.route } ==
                                                                true
                                                    },
                                                    onItemClick = { screen, isSelected ->
                                                        if (screen.route == Screens.Search.route) {
                                                            onActiveChange(true)
                                                        } else if (isSelected) {
                                                            navController.currentBackStackEntry?.savedStateHandle?.set(
                                                                "scrollToTop",
                                                                true
                                                            )
                                                            coroutineScope.launch {
                                                                searchBarScrollBehavior.state.resetHeightOffset()
                                                            }
                                                        } else {
                                                            navController.navigate(screen.route) {
                                                                popUpTo(navController.graph.startDestinationId) {
                                                                    saveState = true
                                                                }
                                                                launchSingleTop = true
                                                                restoreState = true
                                                            }
                                                        }
                                                    },
                                                )
                                            } else
                                            FloatingNavigationToolbar(
                                                items = navigationItems,
                                                pureBlack = pureBlack,
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .padding(
                                                        start = FloatingToolbarHorizontalPadding,
                                                        end = FloatingToolbarHorizontalPadding,
                                                        bottom = bottomInset + floatingBarsBottomPadding,
                                                    )
                                                    .height(navVisibleHeight),
                                                onShuffleClick = if (shouldShowHomeShuffleButton) {
                                                    {
                                                        val useLocalSource = when {
                                                            allLocalItems.isNotEmpty() && allYtItems.isNotEmpty() -> Random.nextFloat() < 0.5f
                                                            allLocalItems.isNotEmpty() -> true
                                                            else -> false
                                                        }

                                                        coroutineScope.launch(Dispatchers.Main) {
                                                            if (useLocalSource) {
                                                                when (val luckyItem = allLocalItems.random()) {
                                                                    is Song -> {
                                                                        playerConnection?.playQueue(
                                                                            YouTubeQueue.radio(luckyItem.toMediaMetadata())
                                                                        )
                                                                    }

                                                                    is Album -> {
                                                                        val albumWithSongs = withContext(Dispatchers.IO) {
                                                                            database.albumWithSongs(luckyItem.id).first()
                                                                        }

                                                                        albumWithSongs?.let {
                                                                            playerConnection?.playQueue(LocalAlbumRadio(it))
                                                                        }
                                                                    }

                                                                    is Artist -> Unit
                                                                    is Playlist -> Unit
                                                                }
                                                            } else {
                                                                when (val luckyItem = allYtItems.random()) {
                                                                    is SongItem -> {
                                                                        playerConnection?.playQueue(
                                                                            YouTubeQueue.radio(luckyItem.toMediaMetadata())
                                                                        )
                                                                    }

                                                                    is AlbumItem -> {
                                                                        playerConnection?.playQueue(
                                                                            YouTubeAlbumRadio(luckyItem.playlistId)
                                                                        )
                                                                    }

                                                                    is ArtistItem -> {
                                                                        luckyItem.radioEndpoint?.let {
                                                                            playerConnection?.playQueue(YouTubeQueue(it))
                                                                        }
                                                                    }

                                                                    is PlaylistItem -> {
                                                                        luckyItem.playEndpoint?.let {
                                                                            playerConnection?.playQueue(YouTubeQueue(it))
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                } else null,
                                                shuffleIconRes = if (shouldShowHomeShuffleButton) R.drawable.shuffle else null,
                                                shuffleContentDescription = if (shouldShowHomeShuffleButton) stringResource(R.string.shuffle) else "",
                                                onMusicRecognitionClick = if (shouldShowHomeShuffleButton) {
                                                    { navController.navigate(MusicRecognitionRoute) }
                                                } else null,
                                                musicRecognitionContentDescription = if (shouldShowHomeShuffleButton) stringResource(R.string.music_recognition) else "",
                                                liquidGlass = isLiquidGlass,
                                                hazeState = if (canUseHaze) navHazeState else null,
                                                isSelected = { screen ->
                                                    navBackStackEntry?.destination?.hierarchy?.any { it.route == screen.route } ==
                                                            true
                                                },
                                                onItemClick = { screen, isSelected ->
                                                    if (screen.route == Screens.Search.route) {
                                                        onActiveChange(true)
                                                    } else if (isSelected) {
                                                        navController.currentBackStackEntry?.savedStateHandle?.set(
                                                            "scrollToTop",
                                                            true
                                                        )
                                                        coroutineScope.launch {
                                                            searchBarScrollBehavior.state.resetHeightOffset()
                                                        }
                                                    } else {
                                                        navController.navigate(screen.route) {
                                                            popUpTo(navController.graph.startDestinationId) {
                                                                saveState = true
                                                            }
                                                            launchSingleTop = true
                                                            restoreState = true
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(searchBarScrollBehavior.nestedScrollConnection)
                                    .then(
                                        if (useUnifiedDock) Modifier.nestedScroll(dockScrollConnection) else Modifier
                                    )
                            ) {
                                var transitionDirection =
                                    AnimatedContentTransitionScope.SlideDirection.Left

                                if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {
                                    if (navigationItems.fastAny { it.route == previousTab }) {
                                        val curIndex = navigationItems.indexOf(
                                            navigationItems.fastFirstOrNull {
                                                it.route == navBackStackEntry?.destination?.route
                                            }
                                        )

                                        val prevIndex = navigationItems.indexOf(
                                            navigationItems.fastFirstOrNull {
                                                it.route == previousTab
                                            }
                                        )

                                        if (prevIndex > curIndex)
                                            AnimatedContentTransitionScope.SlideDirection.Right.also {
                                                transitionDirection = it
                                            }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            when {
                                                canUseBackdrop -> Modifier.layerBackdrop(rootBackdrop)
                                                canUseHaze -> Modifier.hazeSource(navHazeState)
                                                else -> Modifier
                                            }
                                        )
                                ) {
                                    if (isLiquidGlass) {
                                        AmbientLiquidGlassBackground(
                                            pureBlack = pureBlack,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else if (isNothing) {
                                        NothingDotMatrixBackground(
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    // Inside NavHost screens, inline widgets use zero-FBO crystalline fills
                                    // while floating overlays outside NavHost (Dock, MiniPlayer, Sheets) use rootBackdrop.
                                    CompositionLocalProvider(
                                        LocalLiquidGlassBackdrop provides null,
                                        LocalLiquidGlassHazeState provides null,
                                    ) {
                                        NavHost(
                                            navController = navController,
                                            startDestination = when (tabOpenedFromShortcut ?: defaultOpenTab) {
                                                NavigationTab.HOME -> Screens.Home
                                                NavigationTab.LIBRARY -> Screens.Library
                                                else -> Screens.Home
                                            }.route,
                                            enterTransition = {
                                                if (initialState.destination.route in topLevelScreens && targetState.destination.route in topLevelScreens) {
                                                    fadeIn(tween(250))
                                                } else {
                                                    fadeIn(tween(250)) + slideInHorizontally { it / 2 }
                                                }
                                            },
                                            exitTransition = {
                                                if (initialState.destination.route in topLevelScreens && targetState.destination.route in topLevelScreens) {
                                                    fadeOut(tween(200))
                                                } else {
                                                    fadeOut(tween(200)) + slideOutHorizontally { -it / 2 }
                                                }
                                            },
                                            popEnterTransition = {
                                                if ((initialState.destination.route in topLevelScreens || initialState.destination.route?.startsWith("search/") == true) && targetState.destination.route in topLevelScreens) {
                                                    fadeIn(tween(250))
                                                } else {
                                                    fadeIn(tween(250)) + slideInHorizontally { -it / 2 }
                                                }
                                            },
                                            popExitTransition = {
                                                if ((initialState.destination.route in topLevelScreens || initialState.destination.route?.startsWith("search/") == true) && targetState.destination.route in topLevelScreens) {
                                                    fadeOut(tween(200))
                                                } else {
                                                    fadeOut(tween(200)) + slideOutHorizontally { it / 2 }
                                                }
                                            },
                                            modifier = Modifier.nestedScroll(
                                                if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route } ||
                                                    navBackStackEntry?.destination?.route?.startsWith("search/") == true
                                                ) {
                                                    searchBarScrollBehavior.nestedScrollConnection
                                                } else {
                                                    topAppBarScrollBehavior.nestedScrollConnection
                                                }
                                            )
                                        ) {
                                            navigationBuilder(
                                                navController,
                                                topAppBarScrollBehavior,
                                                latestVersionName
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Color de marca bajo las barras del sistema (edge-to-edge).
                        // Se oculta con el reproductor expandido, que tiene su propio fondo.
                        SystemBarScrims(
                            color = MaterialTheme.colorScheme.primary,
                            visible = !playerBottomSheetState.isExpanded && !isStyledTheme,
                            isDarkTheme = useDarkTheme,
                        )

                        com.dezzy.music.ui.component.FloatingUpdateProgressBanner(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(
                                    playerAwareWindowInsets.only(
                                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                                    ),
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )

                        BottomSheetMenu(
                            state = LocalMenuState.current,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )

                        BottomSheetPage(
                            state = LocalBottomSheetPageState.current,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )

                        if (showAccountDialog) {
                            AccountSettingsDialog(
                                navController = navController,
                                onDismiss = { showAccountDialog = false },
                                latestVersionName = latestVersionName
                            )
                        }

                        sharedSong?.let { song ->
                            playerConnection?.let {
                                Dialog(
                                    onDismissRequest = { sharedSong = null },
                                    properties = DialogProperties(usePlatformDefaultWidth = false),
                                ) {
                                    Surface(
                                        modifier = Modifier.padding(24.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        color = AlertDialogDefaults.containerColor,
                                        tonalElevation = AlertDialogDefaults.TonalElevation,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            YouTubeSongMenu(
                                                song = song,
                                                navController = navController,
                                                onDismiss = { sharedSong = null },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LaunchedEffect(shouldShowSearchBar, openSearchImmediately) {
                        if (shouldShowSearchBar && openSearchImmediately) {
                            onActiveChange(true)
                            try {
                                delay(100)
                                searchBarFocusRequester.requestFocus()
                            } catch (_: Exception) {
                            }
                            openSearchImmediately = false
                        }
                    }
                }

                // Imagen en imagen del modo video: dice a la Activity si puede entrar en PiP
                // y, ya en PiP, tapa la interfaz con sólo el video.
                this@MainActivity.playerConnection?.let { pc ->
                    com.dezzy.music.ui.player.VideoPipLayer(
                        playerConnection = pc,
                        onEligibleChange = { setVideoPipEligible(it) },
                    )
                }
            }
        }
    }

    private fun handleDeepLinkIntent(intent: Intent, navController: NavHostController) {
        if (intent.action == P2PNotifications.ACTION_OPEN_CHAT && com.dezzy.music.constants.SocialFeatures.ENABLED) {
            val peer = intent.getStringExtra(P2PNotifications.EXTRA_PEER)
            if (!peer.isNullOrBlank()) {
                navController.openP2PChat(peer)
                return
            }
        }

        if (intent.action == P2PNotifications.ACTION_OPEN_SOCIAL && com.dezzy.music.constants.SocialFeatures.ENABLED) {
            navController.navigate("social")
            return
        }

        if (intent.action == android.content.Intent.ACTION_SEARCH || intent.action == ACTION_SEARCH) {
            val query = intent.getStringExtra(android.app.SearchManager.QUERY)
            if (!query.isNullOrBlank()) {
                val encoded = java.net.URLEncoder.encode(query, "UTF-8")
                navController.navigate("search/$encoded")
                return
            }
        }

        if (intent.action == ACTION_DOWNLOAD_QUEUE) {
            navController.navigate(Screens.DownloadQueue.route)
            return
        }

        // Botón de micro del widget de inicio: abre el reconocimiento y lo arranca.
        if (intent.action == com.dezzy.music.widget.MusicWidgetProvider.ACTION_RECOGNIZE) {
            navController.openMusicRecognition()
            return
        }

        if (intent.action == com.dezzy.music.recognition.RecognitionBubbleService.ACTION_PLAY_RECOGNIZED_SONG) {
            val songTitle = intent.getStringExtra(
                com.dezzy.music.recognition.RecognitionBubbleService.EXTRA_SONG_TITLE,
            ).orEmpty()
            val songArtist = intent.getStringExtra(
                com.dezzy.music.recognition.RecognitionBubbleService.EXTRA_SONG_ARTIST,
            ).orEmpty()
            if (songTitle.isNotBlank()) {
                lifecycleScope.launch {
                    val song = com.dezzy.music.recognition.MusicRecognitionEngine
                        .resolveSongOnYouTube(songTitle, songArtist)
                    val connection = playerConnection
                    if (song != null && connection != null) {
                        connection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                    } else {
                        navController.navigate("search/${android.net.Uri.encode("$songTitle $songArtist".trim())}")
                    }
                }
            }
            return
        }

        val uri = intent.data ?: intent.extras?.getString(Intent.EXTRA_TEXT)?.toUri() ?: return
        val coroutineScope = lifecycleScope

        // Red social P2P: enlace de perfil (dezzy://invite?npub=… o https://dezzy.space/?npub=…).
        runCatching { uri.getQueryParameter("npub") }.getOrNull()
            ?.takeIf { com.dezzy.music.constants.SocialFeatures.ENABLED }
            ?.let { com.dezzy.music.p2p.P2PSocial.parsePublicKey(it) }
            ?.let { pubkey ->
                navController.navigate("social/profile/$pubkey")
                return
            }

        // Social referral: an invite link (dezzy://invite?ref=… or https://dezzy.space/?ref=…)
        // carries the inviter's id. Store it; once signed in, auto-link them as friends.
        uri.getQueryParameter("ref")?.takeIf { it.isNotBlank() && com.dezzy.music.constants.SocialFeatures.ENABLED }?.let { inviterId ->
            lifecycleScope.launch {
                runCatching {
                    this@MainActivity.dataStore.edit { it[com.dezzy.music.constants.PendingReferralKey] = inviterId }
                }
                com.dezzy.music.social.SocialRepository.consumePendingReferral()
            }
            navController.navigate("social")
            return
        }

        val authority = uri.authority?.lowercase()
        if ((uri.scheme.equals("Dezzy", ignoreCase = true) || uri.scheme.equals("dezzy", ignoreCase = true)) && authority == "together") {
            // El servicio espera el código de sala, no el enlace completo.
            pendingTogetherJoinLink = runCatching { uri.getQueryParameter("code") }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: uri.toString()
            startMusicServiceSafely()
            joinPendingTogetherIfReady()
            return
        }

        if (uri.scheme.equals("Dezzy", ignoreCase = true) && authority == "login") {
            navController.navigate(buildLoginRoute(uri.getQueryParameter(LOGIN_URL_ARGUMENT)))
            return
        }

        // Google OAuth redirect for the social network, coming back from the Custom Tab
        // (see GoogleIdentityBridge.launchGoogleLink / handleCallback).
        if (uri.scheme.equals("dezzy", ignoreCase = true) && authority == "social-callback") {
            lifecycleScope.launch {
                com.dezzy.music.social.GoogleIdentityBridge.handleCallback(uri)
                com.dezzy.music.social.SocialRepository.consumePendingReferral()
            }
            return
        }

        when (val path = uri.pathSegments.firstOrNull()) {
            "playlist" -> uri.getQueryParameter("list")?.let { playlistId ->
                if (playlistId.startsWith("OLAK5uy_")) {
                    coroutineScope.launch {
                        YouTube.albumSongs(playlistId).onSuccess { songs ->
                            songs.firstOrNull()?.album?.id?.let { browseId ->
                                navController.navigate("album/$browseId")
                            }
                        }.onFailure { reportException(it) }
                    }
                } else {
                    navController.navigate("online_playlist/$playlistId")
                }
            }

            "browse" -> uri.lastPathSegment?.let { browseId ->
                navController.navigate("album/$browseId")
            }

            "channel", "c" -> uri.lastPathSegment?.let { artistId ->
                navController.navigate("artist/$artistId")
            }

            else -> {
                val videoId = when {
                    path == "watch" -> uri.getQueryParameter("v")
                    uri.host == "youtu.be" -> uri.pathSegments.firstOrNull()
                    else -> null
                }

                val playlistId = uri.getQueryParameter("list")

                videoId?.let { vid ->
                    coroutineScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            YouTube.queue(listOf(vid), playlistId)
                        }

                        result.onSuccess { queued ->
                            val mediaItem =
                                queued.firstOrNull { it.id == vid }?.toMediaItem()
                                    ?: queued.firstOrNull()?.toMediaItem()
                                    ?: MediaItem
                                        .Builder()
                                        .setMediaId(vid)
                                        .setUri(vid)
                                        .setCustomCacheKey(vid)
                                        .build()
                            pendingDeepLinkSong =
                                PendingDeepLinkSong(
                                    mediaItem = mediaItem,
                                )
                            startMusicServiceSafely()
                            playPendingDeepLinkSongIfReady()
                        }.onFailure {
                            reportException(it)
                        }
                    }
                }
            }
        }
    }

    private fun startMusicServiceSafely() {
        runCatching { startService(Intent(this, MusicService::class.java)) }
            .onFailure { reportException(it) }
    }

    /**
     * Sin el velo gris que Android añade por contraste: el color de las barras y
     * de sus iconos lo gestiona [com.dezzy.music.ui.component.SystemBarScrims].
     */
    @Suppress("UNUSED_PARAMETER")
    private fun setSystemBarAppearance(isDark: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
    }

    companion object {
        const val ACTION_SEARCH = "com.dezzy.music.action.SEARCH"
        const val ACTION_LIBRARY = "com.dezzy.music.action.LIBRARY"
        const val ACTION_DOWNLOAD_QUEUE = "com.dezzy.music.action.DOWNLOAD_QUEUE"
    }
}

val LocalDatabase = staticCompositionLocalOf<MusicDatabase> { error("No database provided") }
val LocalPlayerConnection =
    staticCompositionLocalOf<PlayerConnection?> { error("No PlayerConnection provided") }
val LocalDjViewModel = staticCompositionLocalOf<com.dezzy.music.ui.screens.DJDezzyViewModel?> { null }
val LocalPlayerAwareWindowInsets =
    compositionLocalOf<WindowInsets> { error("No WindowInsets provided") }
val LocalDownloadUtil = staticCompositionLocalOf<DownloadUtil> { error("No DownloadUtil provided") }
val LocalSyncUtils = staticCompositionLocalOf<SyncUtils> { error("No SyncUtils provided") }
