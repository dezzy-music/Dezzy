/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.recognition

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.datastore.preferences.core.edit
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.dezzy.music.MainActivity
import com.dezzy.music.R
import com.dezzy.music.appicon.AppIcon
import com.dezzy.music.appicon.AppIconStyle
import com.dezzy.music.constants.AppInterfaceTheme
import com.dezzy.music.constants.AppInterfaceThemeKey
import com.dezzy.music.constants.EnableRecognitionBubbleKey
import com.dezzy.music.constants.RecognitionAudioSource
import com.dezzy.music.constants.RecognitionAudioSourceKey
import com.dezzy.music.shazamkit.models.RecognitionResult
import com.dezzy.music.ui.screens.musicrecognition.RecognitionHistory
import com.dezzy.music.utils.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Floating draggable music recognition bubble & foreground listener service.
 * Lets the user identify songs playing in any other app (TikTok, Instagram, YouTube, etc.)
 * via Microphone or Internal System Audio (Android 10+) without leaving that app.
 */
class RecognitionBubbleService : Service() {

    companion object {
        const val ACTION_SHOW = "com.dezzy.music.RECOGNITION_SHOW"
        const val ACTION_START_LISTEN = "com.dezzy.music.RECOGNITION_START_LISTEN"
        const val ACTION_STOP_AND_DISABLE = "com.dezzy.music.RECOGNITION_STOP_AND_DISABLE"
        const val ACTION_SWITCH_TO_MIC = "com.dezzy.music.RECOGNITION_SWITCH_MIC"
        const val ACTION_SWITCH_TO_INTERNAL = "com.dezzy.music.RECOGNITION_SWITCH_INTERNAL"
        const val ACTION_PROJECTION_RESULT = "com.dezzy.music.RECOGNITION_PROJECTION_RESULT"
        const val ACTION_PROJECTION_CANCELLED = "com.dezzy.music.RECOGNITION_PROJECTION_CANCELLED"
        const val ACTION_PERMISSION_DENIED = "com.dezzy.music.RECOGNITION_PERMISSION_DENIED"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        const val ACTION_PLAY_RECOGNIZED_SONG = "com.dezzy.music.ACTION_PLAY_RECOGNIZED_SONG"
        const val EXTRA_SONG_TITLE = "song_title"
        const val EXTRA_SONG_ARTIST = "song_artist"

        private const val NOTIFICATION_ID = 4920
        private const val CHANNEL_ID = "recognition_bubble_channel"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun startOverlay(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, RecognitionBubbleService::class.java).apply {
                action = ACTION_SHOW
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startAndListen(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, RecognitionBubbleService::class.java).apply {
                action = ACTION_START_LISTEN
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RecognitionBubbleService::class.java))
        }
    }

    private enum class BubbleUiState {
        IDLE,
        LISTENING,
        PROCESSING,
        SUCCESS,
        ERROR,
    }

    private lateinit var windowManager: WindowManager
    private lateinit var orbView: View
    private lateinit var cardView: View
    private lateinit var orbParams: WindowManager.LayoutParams
    private lateinit var cardParams: WindowManager.LayoutParams

    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())

    private var viewsAdded = false
    private var destroyed = false
    private var isExpanded = false

    private var uiState = BubbleUiState.IDLE
    private var statusMessage = ""
    private var currentTheme = AppInterfaceTheme.NORMAL
    private var currentSource = RecognitionAudioSource.MICROPHONE
    private var currentLauncherAlias: String? = null
    private var currentLauncherIconStyle = AppIconStyle.Default
    private var lastResult: RecognitionResult? = null
    private var lastCoverBitmap: Bitmap? = null
    private var activeRecognizeJob: Job? = null
    private var artLoadJob: Job? = null

    private var mediaProjection: MediaProjection? = null
    private var waitingForProjectionToListen = false

    private val nothingDotTypeface: Typeface? by lazy {
        runCatching { ResourcesCompat.getFont(this, R.font.ndot_matrix) }.getOrNull()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        isRunning = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        currentLauncherAlias = AppIcon.activeLauncherAlias(this)
        currentLauncherIconStyle = AppIcon.styleForLauncherAlias(currentLauncherAlias)
        ensureNotificationChannel()
        promoteForeground(initialForegroundServiceType())

        try {
            createOrbView()
            createCardView()
            viewsAdded = true
            refreshThemeStyling()
            updateAllViews()
        } catch (_: Exception) {
            cleanupViews()
            stopSelf()
            return
        }

        observePreferences()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (destroyed || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP_AND_DISABLE -> {
                disableAndStop()
            }
            ACTION_SWITCH_TO_MIC -> {
                setPreferredSource(RecognitionAudioSource.MICROPHONE)
            }
            ACTION_SWITCH_TO_INTERNAL -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setPreferredSource(RecognitionAudioSource.INTERNAL_AUDIO)
                }
            }
            ACTION_START_LISTEN -> {
                triggerRecognition(expandOnFailure = true)
            }
            ACTION_PROJECTION_RESULT -> {
                handleMediaProjectionResult(intent)
            }
            ACTION_PROJECTION_CANCELLED -> {
                waitingForProjectionToListen = false
                if (uiState == BubbleUiState.LISTENING || uiState == BubbleUiState.PROCESSING) {
                    uiState = BubbleUiState.IDLE
                    statusMessage = ""
                    updateAllViews()
                }
            }
            ACTION_PERMISSION_DENIED -> {
                activeRecognizeJob?.cancel()
                uiState = BubbleUiState.ERROR
                statusMessage = getString(R.string.music_recognition_permission_desc)
                expandCard()
                updateAllViews()
            }
            else -> {
                promoteForeground(initialForegroundServiceType())
            }
        }
        return START_STICKY
    }

    private fun observePreferences() {
        scope.launch {
            dataStore.data
                .map { prefs ->
                    val themeName = prefs[AppInterfaceThemeKey] ?: AppInterfaceTheme.NORMAL.name
                    val sourceName = prefs[RecognitionAudioSourceKey] ?: RecognitionAudioSource.MICROPHONE.name
                    val launcherAlias = prefs[AppIcon.LauncherKey] ?: AppIcon.activeLauncherAlias(applicationContext)
                    val theme = runCatching { AppInterfaceTheme.valueOf(themeName) }
                        .getOrDefault(AppInterfaceTheme.NORMAL)
                    val source = runCatching { RecognitionAudioSource.valueOf(sourceName) }
                        .getOrDefault(RecognitionAudioSource.MICROPHONE)
                    Triple(theme, source, launcherAlias)
                }
                .distinctUntilChanged()
                .collectLatest { (theme, source, launcherAlias) ->
                    val normalizedSource = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        source == RecognitionAudioSource.INTERNAL_AUDIO
                    ) {
                        RecognitionAudioSource.MICROPHONE
                    } else {
                        source
                    }
                    val themeChanged = theme != currentTheme
                    val iconChanged = launcherAlias != currentLauncherAlias
                    currentTheme = theme
                    currentSource = normalizedSource
                    currentLauncherAlias = launcherAlias
                    currentLauncherIconStyle = AppIcon.styleForLauncherAlias(launcherAlias)
                    if (themeChanged && viewsAdded) {
                        refreshThemeStyling()
                    }
                    if ((iconChanged || themeChanged) && viewsAdded) {
                        refreshNotification()
                    }
                    if (viewsAdded) {
                        updateAllViews()
                    }
                }
        }
    }

    private fun setPreferredSource(source: RecognitionAudioSource) {
        currentSource = source
        scope.launch(Dispatchers.IO) {
            dataStore.edit { it[RecognitionAudioSourceKey] = source.name }
        }
        updateAllViews()
    }

    private fun triggerRecognition(expandOnFailure: Boolean = false) {
        if (destroyed) return
        if (uiState == BubbleUiState.LISTENING || uiState == BubbleUiState.PROCESSING) {
            expandCard()
            return
        }

        if (currentSource == RecognitionAudioSource.INTERNAL_AUDIO &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            if (mediaProjection == null) {
                waitingForProjectionToListen = true
                RecognitionCapturePermissionActivity.launchForMediaProjection(this)
                return
            }
            startInternalAudioRecognition()
        } else {
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                RecognitionCapturePermissionActivity.launchForMicrophone(this)
                return
            }
            if (!promoteForeground(micForegroundServiceType())) {
                // On Android 14+, launch translucent top Activity to regain mic FGS eligibility
                // without pulling the user out of TikTok/Reels/YouTube.
                RecognitionCapturePermissionActivity.launchForMicrophone(this)
                return
            }
            startMicrophoneRecognition(expandOnFailure)
        }
    }

    private fun startMicrophoneRecognition(expandOnFailure: Boolean) {
        activeRecognizeJob?.cancel()
        lastResult = null
        lastCoverBitmap = null
        uiState = BubbleUiState.LISTENING
        statusMessage = getString(R.string.music_recognition_listening_mic)
        updateAllViews()
        refreshNotification()

        activeRecognizeJob = scope.launch {
            val outcome = MusicRecognitionEngine.recognizeFromMicrophone(
                onPhase = { phase ->
                    uiState = if (phase == RecognitionCapturePhase.PROCESSING) {
                        BubbleUiState.PROCESSING
                    } else {
                        BubbleUiState.LISTENING
                    }
                    statusMessage = if (phase == RecognitionCapturePhase.PROCESSING) {
                        getString(R.string.music_recognition_processing)
                    } else {
                        getString(R.string.music_recognition_listening_mic)
                    }
                    updateAllViews()
                },
                onAmplitude = { amp ->
                    pulseOrbWithAmplitude(amp)
                },
            )
            handleRecognitionOutcome(outcome, expandOnFailure)
        }
    }

    private fun handleMediaProjectionResult(intent: Intent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        @Suppress("DEPRECATION")
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            waitingForProjectionToListen = false
            return
        }

        if (!promoteForeground(projectionForegroundServiceType())) {
            waitingForProjectionToListen = false
            uiState = BubbleUiState.ERROR
            statusMessage = getString(R.string.music_recognition_recognition_failed)
            expandCard()
            updateAllViews()
            return
        }

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        val projection = manager?.getMediaProjection(resultCode, data) ?: run {
            waitingForProjectionToListen = false
            return
        }
        mediaProjection?.stop()
        mediaProjection = projection
        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    mediaProjection = null
                }
            },
            handler,
        )

        if (waitingForProjectionToListen) {
            waitingForProjectionToListen = false
            startInternalAudioRecognition()
        }
    }

    private fun startInternalAudioRecognition() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val projection = mediaProjection ?: run {
            waitingForProjectionToListen = true
            RecognitionCapturePermissionActivity.launchForMediaProjection(this)
            return
        }

        activeRecognizeJob?.cancel()
        lastResult = null
        lastCoverBitmap = null
        uiState = BubbleUiState.LISTENING
        statusMessage = getString(R.string.music_recognition_listening_internal)
        updateAllViews()
        refreshNotification()

        activeRecognizeJob = scope.launch {
            val outcome = MusicRecognitionEngine.recognizeFromInternalAudio(
                mediaProjection = projection,
                onPhase = { phase ->
                    uiState = if (phase == RecognitionCapturePhase.PROCESSING) {
                        BubbleUiState.PROCESSING
                    } else {
                        BubbleUiState.LISTENING
                    }
                    statusMessage = if (phase == RecognitionCapturePhase.PROCESSING) {
                        getString(R.string.music_recognition_processing)
                    } else {
                        getString(R.string.music_recognition_listening_internal)
                    }
                    updateAllViews()
                },
                onAmplitude = { amp ->
                    pulseOrbWithAmplitude(amp)
                },
            )
            handleRecognitionOutcome(outcome, expandOnFailure = true)
        }
    }

    private fun handleRecognitionOutcome(
        outcome: RecognitionOutcome,
        expandOnFailure: Boolean,
    ) {
        if (destroyed) return
        resetOrbScale()
        when (outcome) {
            is RecognitionOutcome.Success -> {
                lastResult = outcome.result
                uiState = BubbleUiState.SUCCESS
                statusMessage = ""
                expandCard()
                updateAllViews()
                loadCoverArtwork(outcome.result.coverArtHqUrl ?: outcome.result.coverArtUrl)
                scope.launch(Dispatchers.IO) {
                    runCatching { RecognitionHistory.add(applicationContext, outcome.result) }
                }
            }
            is RecognitionOutcome.NoMatch -> {
                uiState = BubbleUiState.ERROR
                statusMessage = getString(R.string.music_recognition_no_match)
                if (expandOnFailure || isExpanded) expandCard()
                updateAllViews()
            }
            RecognitionOutcome.SilentInternalAudio -> {
                uiState = BubbleUiState.ERROR
                statusMessage = getString(R.string.music_recognition_internal_silent)
                expandCard()
                updateAllViews()
            }
            RecognitionOutcome.PermissionDenied -> {
                uiState = BubbleUiState.ERROR
                statusMessage = getString(R.string.music_recognition_permission_desc)
                expandCard()
                updateAllViews()
            }
            RecognitionOutcome.SignatureFailed -> {
                uiState = BubbleUiState.ERROR
                statusMessage = getString(R.string.music_recognition_signature_failed)
                if (expandOnFailure || isExpanded) expandCard()
                updateAllViews()
            }
            is RecognitionOutcome.Error -> {
                uiState = BubbleUiState.ERROR
                statusMessage = outcome.message.ifBlank { getString(R.string.music_recognition_recognition_failed) }
                if (expandOnFailure || isExpanded) expandCard()
                updateAllViews()
            }
        }
        refreshNotification()
    }

    private fun cancelRecognition() {
        activeRecognizeJob?.cancel()
        activeRecognizeJob = null
        resetOrbScale()
        uiState = BubbleUiState.IDLE
        statusMessage = ""
        updateAllViews()
        refreshNotification()
    }

    private fun loadCoverArtwork(url: String?) {
        artLoadJob?.cancel()
        if (url.isNullOrBlank()) {
            lastCoverBitmap = null
            updateAllViews()
            return
        }
        artLoadJob = scope.launch(Dispatchers.IO) {
            val bitmap = runCatching {
                val request = ImageRequest.Builder(applicationContext)
                    .data(url)
                    .size(220, 220)
                    .allowHardware(false)
                    .build()
                val raw = SingletonImageLoader.get(applicationContext).execute(request).image?.toBitmap()
                    ?: return@runCatching null
                if (raw.config == Bitmap.Config.HARDWARE) {
                    raw.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    raw
                }
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (!destroyed && bitmap != null) {
                    lastCoverBitmap = bitmap
                    updateAllViews()
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createOrbView() {
        val dp = resources.displayMetrics.density
        val orbSizePx = (56 * dp).toInt()

        val orb = android.widget.FrameLayout(this).apply {
            clipToOutline = true
            outlineProvider = circularOutlineProvider()
            layoutParams = LinearLayout.LayoutParams(orbSizePx, orbSizePx)
        }

        val icon = ImageView(this).apply {
            tag = "orbIcon"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(AppIcon.launcherDrawable(this@RecognitionBubbleService, currentLauncherIconStyle, orbSizePx))
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        orb.addView(icon)

        val badgePad = (4 * dp).toInt()
        val dotSize = (10 * dp).toInt()
        val dot = View(this).apply {
            tag = "orbStatusDot"
            layoutParams = android.widget.FrameLayout.LayoutParams(dotSize, dotSize).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(0, 0, badgePad, badgePad)
            }
        }
        orb.addView(dot)

        orbView = orb
        val screenW = resources.displayMetrics.widthPixels
        val marginPx = (10 * dp).toInt()
        orbParams = createOverlayParams(
            width = orbSizePx,
            height = orbSizePx,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenW - orbSizePx - marginPx
            y = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var rawStartX = 0f
        var rawStartY = 0f
        var dragging = false
        var longPressed = false
        val longPressRunnable = Runnable {
            longPressed = true
            expandCard()
        }

        orbView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = orbParams.x
                    startY = orbParams.y
                    rawStartX = event.rawX
                    rawStartY = event.rawY
                    dragging = false
                    longPressed = false
                    handler.postDelayed(longPressRunnable, 420L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - rawStartX).toInt()
                    val dy = (event.rawY - rawStartY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (dragging) {
                        val maxX = (resources.displayMetrics.widthPixels - orbSizePx).coerceAtLeast(0)
                        val maxY = (resources.displayMetrics.heightPixels - orbSizePx).coerceAtLeast(0)
                        orbParams.x = (startX + dx).coerceIn(0, maxX)
                        orbParams.y = (startY + dy).coerceIn(0, maxY)
                        runCatching { windowManager.updateViewLayout(orbView, orbParams) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    if (dragging) {
                        snapOrbToNearestEdge(orbSizePx)
                    } else if (!longPressed) {
                        if (uiState == BubbleUiState.LISTENING || uiState == BubbleUiState.PROCESSING) {
                            expandCard()
                        } else if (uiState == BubbleUiState.SUCCESS && lastResult != null) {
                            expandCard()
                        } else {
                            triggerRecognition(expandOnFailure = true)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(orbView, orbParams)
    }

    private fun snapOrbToNearestEdge(orbSizePx: Int) {
        val dp = resources.displayMetrics.density
        val marginPx = (10 * dp).toInt()
        val screenW = resources.displayMetrics.widthPixels
        val targetX = if (orbParams.x + orbSizePx / 2 < screenW / 2) {
            marginPx
        } else {
            screenW - orbSizePx - marginPx
        }
        val startX = orbParams.x
        val animator = android.animation.ValueAnimator.ofInt(startX, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                if (!destroyed && viewsAdded) {
                    orbParams.x = anim.animatedValue as Int
                    runCatching { windowManager.updateViewLayout(orbView, orbParams) }
                }
            }
        }
        animator.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createCardView() {
        val dp = resources.displayMetrics.density
        val pad = (14 * dp).toInt()
        val widthPx = (316 * dp).toInt().coerceAtMost(resources.displayMetrics.widthPixels - (24 * dp).toInt())

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
            alpha = 0f
            scaleX = 0.90f
            scaleY = 0.90f
        }

        // Header: Dezzy ID + Minimize + Close Bubble
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brandTitle = TextView(this).apply {
            tag = "cardBrand"
            text = getString(R.string.music_recognition)
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerRow.addView(brandTitle)

        val btnSize = (32 * dp).toInt()
        val minBtn = createCardIconButton(R.drawable.expand_less, btnSize, tag = "cardMinimize") {
            collapseCard(animate = true)
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = (6 * dp).toInt()
        }
        headerRow.addView(minBtn)

        val closeBtn = createCardIconButton(R.drawable.close, btnSize, tag = "cardClose") {
            disableAndStop()
        }
        headerRow.addView(closeBtn)
        container.addView(headerRow)

        // Source selector row (Mic vs Internal Audio on Android 10+)
        val sourceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (10 * dp).toInt()
            }
        }
        val micChip = TextView(this).apply {
            tag = "sourceMic"
            text = getString(R.string.music_recognition_source_mic)
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) marginEnd = (6 * dp).toInt()
            }
            setOnClickListener { setPreferredSource(RecognitionAudioSource.MICROPHONE) }
        }
        sourceRow.addView(micChip)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val internalChip = TextView(this).apply {
                tag = "sourceInternal"
                text = getString(R.string.music_recognition_source_internal)
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { setPreferredSource(RecognitionAudioSource.INTERNAL_AUDIO) }
            }
            sourceRow.addView(internalChip)
        }
        container.addView(sourceRow)

        // Listening / Error / Ready status container
        val statusBox = LinearLayout(this).apply {
            tag = "statusBox"
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (12 * dp).toInt()
            }
        }
        val statusSpinner = ProgressBar(this).apply {
            tag = "statusSpinner"
            visibility = View.GONE
            val s = (28 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(s, s).apply {
                bottomMargin = (8 * dp).toInt()
            }
        }
        statusBox.addView(statusSpinner)

        val statusTv = TextView(this).apply {
            tag = "statusText"
            textSize = 13.5f
            setTextColor(0xEEFFFFFF.toInt())
            gravity = Gravity.CENTER
            text = getString(R.string.music_recognition_tap_to_listen)
        }
        statusBox.addView(statusTv)

        val primaryListenBtn = TextView(this).apply {
            tag = "listenActionBtn"
            text = getString(R.string.music_recognition_bubble_listen_now)
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding((16 * dp).toInt(), (10 * dp).toInt(), (16 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (12 * dp).toInt()
            }
            setOnClickListener {
                if (uiState == BubbleUiState.LISTENING || uiState == BubbleUiState.PROCESSING) {
                    cancelRecognition()
                } else {
                    triggerRecognition(expandOnFailure = true)
                }
            }
        }
        statusBox.addView(primaryListenBtn)
        container.addView(statusBox)

        // Result container (shown on match)
        val resultBox = LinearLayout(this).apply {
            tag = "resultBox"
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (12 * dp).toInt()
            }
        }

        val trackRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val artSize = (56 * dp).toInt()
        val coverIv = ImageView(this).apply {
            tag = "resultCover"
            setImageResource(R.drawable.music_note)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = roundedOutlineProvider(14 * dp)
            layoutParams = LinearLayout.LayoutParams(artSize, artSize).apply {
                marginEnd = (12 * dp).toInt()
            }
        }
        trackRow.addView(coverIv)

        val metaCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val songTitleTv = TextView(this).apply {
            tag = "resultTitle"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        metaCol.addView(songTitleTv)

        val songArtistTv = TextView(this).apply {
            tag = "resultArtist"
            textSize = 13f
            setTextColor(0xCCFFFFFF.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        metaCol.addView(songArtistTv)

        val songAlbumTv = TextView(this).apply {
            tag = "resultAlbum"
            textSize = 11f
            setTextColor(0x99FFFFFF.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        metaCol.addView(songAlbumTv)
        trackRow.addView(metaCol)
        resultBox.addView(trackRow)

        val playInDezzyBtn = TextView(this).apply {
            tag = "playInDezzyBtn"
            text = getString(R.string.music_recognition_play_in_app)
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding((16 * dp).toInt(), (10 * dp).toInt(), (16 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (12 * dp).toInt()
            }
            setOnClickListener {
                val res = lastResult ?: return@setOnClickListener
                collapseCard(animate = false)
                val openIntent = Intent(this@RecognitionBubbleService, MainActivity::class.java).apply {
                    action = ACTION_PLAY_RECOGNIZED_SONG
                    putExtra(EXTRA_SONG_TITLE, res.title)
                    putExtra(EXTRA_SONG_ARTIST, res.artist)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(openIntent)
            }
        }
        resultBox.addView(playInDezzyBtn)

        val resultSecondaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (8 * dp).toInt()
            }
        }
        val listenAgainBtn = TextView(this).apply {
            tag = "listenAgainBtn"
            text = getString(R.string.music_recognition_listen_again)
            textSize = 12f
            setTextColor(0xEEFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6 * dp).toInt()
            }
            setOnClickListener { triggerRecognition(expandOnFailure = true) }
        }
        resultSecondaryRow.addView(listenAgainBtn)

        val shareBtn = TextView(this).apply {
            tag = "shareResultBtn"
            text = getString(R.string.share)
            textSize = 12f
            setTextColor(0xEEFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val res = lastResult ?: return@setOnClickListener
                val text = buildString {
                    append(res.title).append(" — ").append(res.artist)
                    res.shazamUrl?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
                }
                val shareIntent = Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    },
                    getString(R.string.share),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(shareIntent)
            }
        }
        resultSecondaryRow.addView(shareBtn)
        resultBox.addView(resultSecondaryRow)

        container.addView(resultBox)

        cardView = container
        cardParams = createOverlayParams(
            width = widthPx,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            extraFlags = WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (resources.displayMetrics.heightPixels * 0.14f).toInt()
        }

        cardView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                collapseCard(animate = true)
                true
            } else {
                false
            }
        }

        windowManager.addView(cardView, cardParams)
    }

    private fun createCardIconButton(
        iconRes: Int,
        sizePx: Int,
        tag: String,
        onClick: () -> Unit,
    ): ImageButton {
        val dp = resources.displayMetrics.density
        val pad = (7 * dp).toInt()
        return ImageButton(this).apply {
            this.tag = tag
            setImageResource(iconRes)
            setColorFilter(0xFFFFFFFF.toInt())
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnClickListener { onClick() }
        }
    }

    private fun expandCard() {
        if (destroyed || !viewsAdded || isExpanded) return
        isExpanded = true
        orbView.visibility = View.GONE
        cardView.visibility = View.VISIBLE
        cardView.animate().cancel()
        cardView.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(190L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        updateAllViews()
    }

    private fun collapseCard(animate: Boolean) {
        if (destroyed || !viewsAdded || !isExpanded) return
        isExpanded = false
        if (!animate) {
            cardView.visibility = View.GONE
            cardView.alpha = 0f
            cardView.scaleX = 0.90f
            cardView.scaleY = 0.90f
            orbView.visibility = View.VISIBLE
            return
        }
        cardView.animate().cancel()
        cardView.animate()
            .alpha(0f)
            .scaleX(0.90f)
            .scaleY(0.90f)
            .setDuration(150L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!destroyed && viewsAdded) {
                    cardView.visibility = View.GONE
                    orbView.visibility = View.VISIBLE
                }
            }
            .start()
    }

    private fun updateAllViews() {
        if (destroyed || !viewsAdded) return

        // Update orb state: mirrors active launcher icon + shows subtle status LED / ring
        val orbIcon = orbView.findViewWithTag<ImageView>("orbIcon")
        val orbSizePx = (56 * resources.displayMetrics.density).toInt()
        orbIcon?.setImageDrawable(AppIcon.launcherDrawable(this, currentLauncherIconStyle, orbSizePx))
        val orbDot = orbView.findViewWithTag<View>("orbStatusDot")
        when (uiState) {
            BubbleUiState.LISTENING -> {
                orbDot?.background = createDotDrawable(
                    if (currentTheme == AppInterfaceTheme.NOTHING) 0xFFD71920.toInt() else 0xFF7BE4FF.toInt(),
                )
            }
            BubbleUiState.PROCESSING -> {
                orbDot?.background = createDotDrawable(0xFFFFC857.toInt())
            }
            BubbleUiState.SUCCESS -> {
                orbDot?.background = createDotDrawable(0xFF28D68D.toInt())
            }
            BubbleUiState.ERROR -> {
                orbDot?.background = createDotDrawable(0xFFD71920.toInt())
            }
            BubbleUiState.IDLE -> {
                orbDot?.background = createDotDrawable(
                    if (currentTheme == AppInterfaceTheme.NOTHING) 0xFFD71920.toInt() else 0xAAFFFFFF.toInt(),
                )
            }
        }

        // Update source pills
        styleSourceChip(
            cardView.findViewWithTag("sourceMic"),
            selected = currentSource == RecognitionAudioSource.MICROPHONE,
        )
        styleSourceChip(
            cardView.findViewWithTag("sourceInternal"),
            selected = currentSource == RecognitionAudioSource.INTERNAL_AUDIO,
        )

        // Update body panels
        val statusBox = cardView.findViewWithTag<View>("statusBox")
        val resultBox = cardView.findViewWithTag<View>("resultBox")
        val spinner = cardView.findViewWithTag<View>("statusSpinner")
        val statusTv = cardView.findViewWithTag<TextView>("statusText")
        val listenBtn = cardView.findViewWithTag<TextView>("listenActionBtn")

        if (uiState == BubbleUiState.SUCCESS && lastResult != null) {
            val res = lastResult!!
            statusBox?.visibility = View.GONE
            resultBox?.visibility = View.VISIBLE
            cardView.findViewWithTag<TextView>("resultTitle")?.text = res.title
            cardView.findViewWithTag<TextView>("resultArtist")?.text = res.artist
            val sub = listOfNotNull(
                res.album?.takeIf { it.isNotBlank() },
                res.genre?.takeIf { it.isNotBlank() },
            ).joinToString(" • ")
            cardView.findViewWithTag<TextView>("resultAlbum")?.apply {
                text = sub
                visibility = if (sub.isNotBlank()) View.VISIBLE else View.GONE
            }
            val coverIv = cardView.findViewWithTag<ImageView>("resultCover")
            if (lastCoverBitmap != null) {
                coverIv?.setImageBitmap(lastCoverBitmap)
            } else {
                coverIv?.setImageResource(R.drawable.music_note)
            }
        } else {
            resultBox?.visibility = View.GONE
            statusBox?.visibility = View.VISIBLE
            val busy = uiState == BubbleUiState.LISTENING || uiState == BubbleUiState.PROCESSING
            spinner?.visibility = if (busy) View.VISIBLE else View.GONE
            statusTv?.text = when (uiState) {
                BubbleUiState.IDLE -> getString(R.string.music_recognition_tap_to_listen)
                BubbleUiState.LISTENING, BubbleUiState.PROCESSING, BubbleUiState.ERROR -> statusMessage
                BubbleUiState.SUCCESS -> ""
            }
            listenBtn?.text = if (busy) {
                getString(R.string.cancel)
            } else {
                getString(R.string.music_recognition_bubble_listen_now)
            }
        }
    }

    private fun refreshThemeStyling() {
        if (destroyed || !viewsAdded) return
        applySurfaceStyle(orbView, cornerDp = 28f, isProminent = false)
        applySurfaceStyle(cardView, cornerDp = 26f, isProminent = false)

        val dotFace = if (currentTheme == AppInterfaceTheme.NOTHING) nothingDotTypeface else null
        cardView.findViewWithTag<TextView>("cardBrand")?.let { tv ->
            if (dotFace != null) tv.typeface = dotFace else tv.setTypeface(null, Typeface.BOLD)
        }

        cardView.findViewWithTag<TextView>("listenActionBtn")?.background = createButtonDrawable(prominent = true, cornerDp = 22f)
        cardView.findViewWithTag<TextView>("playInDezzyBtn")?.background = createButtonDrawable(prominent = true, cornerDp = 22f)
        cardView.findViewWithTag<TextView>("listenAgainBtn")?.background = createButtonDrawable(prominent = false, cornerDp = 18f)
        cardView.findViewWithTag<TextView>("shareResultBtn")?.background = createButtonDrawable(prominent = false, cornerDp = 18f)
        cardView.findViewWithTag<View>("cardMinimize")?.background = createButtonDrawable(prominent = false, cornerDp = 16f)
        cardView.findViewWithTag<View>("cardClose")?.background = createButtonDrawable(prominent = false, cornerDp = 16f)

        styleSourceChip(
            cardView.findViewWithTag("sourceMic"),
            selected = currentSource == RecognitionAudioSource.MICROPHONE,
        )
        styleSourceChip(
            cardView.findViewWithTag("sourceInternal"),
            selected = currentSource == RecognitionAudioSource.INTERNAL_AUDIO,
        )
    }

    private fun styleSourceChip(chip: TextView?, selected: Boolean) {
        chip ?: return
        chip.background = createButtonDrawable(prominent = selected, cornerDp = 18f)
        chip.setTextColor(
            when {
                selected && currentTheme == AppInterfaceTheme.NOTHING -> 0xFF000000.toInt()
                selected -> 0xFFFFFFFF.toInt()
                else -> 0xAAFFFFFF.toInt()
            },
        )
        if (selected && currentTheme == AppInterfaceTheme.NOTHING) {
            val dp = resources.displayMetrics.density
            chip.background = GradientDrawable().apply {
                cornerRadius = 18f * dp
                setColor(0xFFF4F4F0.toInt())
                setStroke((1 * dp).toInt().coerceAtLeast(1), 0xFFFFFFFF.toInt())
            }
        }
    }

    private fun applySurfaceStyle(view: View, cornerDp: Float, isProminent: Boolean) {
        val dp = resources.displayMetrics.density
        val radius = cornerDp * dp
        when (currentTheme) {
            AppInterfaceTheme.NOTHING -> {
                view.background = GradientDrawable().apply {
                    cornerRadius = radius
                    setColor(0xFF0D0E11.toInt())
                    setStroke((1 * dp).toInt().coerceAtLeast(1), 0x48FFFFFF)
                }
            }
            AppInterfaceTheme.LIQUID_GLASS -> {
                val base = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xCC1E2638.toInt(), 0xBA111622.toInt()),
                ).apply { cornerRadius = radius }
                val spec = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0x4DFFFFFF, 0x0AFFFFFF, 0x1A7BE4FF.toInt()),
                ).apply {
                    cornerRadius = radius
                    setStroke((1 * dp).toInt().coerceAtLeast(1), 0x7AFFFFFF)
                }
                view.background = LayerDrawable(arrayOf(base, spec))
            }
            AppInterfaceTheme.NORMAL -> {
                view.background = GradientDrawable().apply {
                    cornerRadius = radius
                    setColor(if (isProminent) 0xFF282B36.toInt() else 0xEA181A22.toInt())
                    setStroke((1 * dp).toInt().coerceAtLeast(1), 0x33FFFFFF)
                }
            }
        }
        view.clipToOutline = true
        view.outlineProvider = roundedOutlineProvider(radius)
    }

    private fun createButtonDrawable(prominent: Boolean, cornerDp: Float): GradientDrawable {
        val dp = resources.displayMetrics.density
        return when (currentTheme) {
            AppInterfaceTheme.NOTHING -> GradientDrawable().apply {
                cornerRadius = cornerDp * dp
                setColor(if (prominent) 0xFFD71920.toInt() else 0xFF17191D.toInt())
                setStroke(
                    (1 * dp).toInt().coerceAtLeast(1),
                    if (prominent) 0xCCFFFFFF.toInt() else 0x3DFFFFFF,
                )
            }
            AppInterfaceTheme.LIQUID_GLASS -> GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (prominent) {
                    intArrayOf(0xB83EC6FF.toInt(), 0x993572FF.toInt())
                } else {
                    intArrayOf(0x36FFFFFF, 0x16FFFFFF)
                },
            ).apply {
                cornerRadius = cornerDp * dp
                setStroke((1 * dp).toInt().coerceAtLeast(1), if (prominent) 0xAAFFFFFF.toInt() else 0x52FFFFFF)
            }
            AppInterfaceTheme.NORMAL -> GradientDrawable().apply {
                cornerRadius = cornerDp * dp
                setColor(if (prominent) 0xFF4A6CF7.toInt() else 0x26FFFFFF)
                setStroke((1 * dp).toInt().coerceAtLeast(1), if (prominent) 0x66FFFFFF else 0x2EFFFFFF)
            }
        }
    }

    private fun createDotDrawable(color: Int): GradientDrawable {
        val strokePx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(strokePx, 0xCC000000.toInt())
        }
    }

    private fun pulseOrbWithAmplitude(amplitude: Float) {
        if (destroyed || !viewsAdded || isExpanded) return
        val scale = 1f + (amplitude * 0.22f)
        orbView.animate()
            .scaleX(scale)
            .scaleY(scale)
            .setDuration(90L)
            .start()
    }

    private fun resetOrbScale() {
        if (!viewsAdded) return
        orbView.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
    }

    private fun createOverlayParams(
        width: Int,
        height: Int,
        extraFlags: Int = 0,
    ): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            width,
            height,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                extraFlags,
            PixelFormat.TRANSLUCENT,
        )
    }

    private fun circularOutlineProvider(): ViewOutlineProvider =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }

    private fun roundedOutlineProvider(radius: Float): ViewOutlineProvider =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }

    private fun initialForegroundServiceType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }

    private fun micForegroundServiceType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }

    private fun projectionForegroundServiceType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }

    private fun promoteForeground(typeMask: Int): Boolean =
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), typeMask)
            true
        }.getOrDefault(false)

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.music_recognition_bubble_channel),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        setShowBadge(false)
                    },
                )
            }
        }
    }

    private fun refreshNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val listenPi = PendingIntent.getForegroundService(
            this,
            51,
            Intent(this, RecognitionBubbleService::class.java).apply { action = ACTION_START_LISTEN },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            52,
            Intent(this, RecognitionBubbleService::class.java).apply { action = ACTION_STOP_AND_DISABLE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openPi = PendingIntent.getActivity(
            this,
            53,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentText = when (uiState) {
            BubbleUiState.LISTENING -> statusMessage
            BubbleUiState.PROCESSING -> getString(R.string.music_recognition_processing)
            BubbleUiState.SUCCESS -> lastResult?.let { "${it.title} — ${it.artist}" }
                ?: getString(R.string.music_recognition_bubble_active)
            else -> getString(R.string.music_recognition_bubble_active)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(AppIcon.smallIconFor(currentLauncherAlias))
            .setContentTitle(getString(R.string.music_recognition_bubble))
            .setContentText(contentText)
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.mic, getString(R.string.music_recognition_bubble_listen_now), listenPi)
            .addAction(R.drawable.close, getString(R.string.music_recognition_bubble_close), stopPi)
            .build()
    }

    private fun disableAndStop() {
        scope.launch(Dispatchers.IO) {
            runCatching { dataStore.edit { it[EnableRecognitionBubbleKey] = false } }
            withContext(Dispatchers.Main) {
                stopSelf()
            }
        }
    }

    private fun cleanupViews() {
        if (viewsAdded) {
            runCatching { if (::orbView.isInitialized) windowManager.removeView(orbView) }
            runCatching { if (::cardView.isInitialized) windowManager.removeView(cardView) }
            viewsAdded = false
        }
    }

    override fun onDestroy() {
        destroyed = true
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        activeRecognizeJob?.cancel()
        artLoadJob?.cancel()
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        cleanupViews()
        scope.cancel()
        super.onDestroy()
    }
}
