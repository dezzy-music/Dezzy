/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.playback

import android.annotation.SuppressLint
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import androidx.core.content.res.ResourcesCompat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
import android.widget.SeekBar
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.dezzy.music.MainActivity
import com.dezzy.music.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * Boceto B — Isla Dinámica LiquidGlass nativa sobre [WindowManager].
 *
 * - Posición centrada arriba junto al recorte de cámara.
 * - Se oculta automáticamente mientras Dezzy está en primer plano para no tapar la UI.
 * - Animaciones ligeras bajo demanda (sin bucles infinitos de pulso) y fallback multicapa
 *   en API 26–30 para ser sostenible en dispositivos antiguos.
 */
class BubbleService : Service() {

    companion object {
        const val ACTION_UPDATE = "com.dezzy.music.BUBBLE_UPDATE"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_IS_PLAYING = "isPlaying"
        const val EXTRA_ART_URL = "artUrl"
        const val EXTRA_POSITION = "position"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_THEME = "theme"
        const val THEME_NOTHING = "NOTHING"

        /**
         * Proyecta cualquier coordenada (x, y) estrictamente sobre uno de los 4 bordes
         * del rectángulo válido [minX..maxX] x [minY..maxY], impidiendo que la isla quede
         * flotando en el centro de la pantalla.
         */
        internal fun projectToScreenEdges(
            x: Int,
            y: Int,
            minX: Int,
            maxX: Int,
            minY: Int,
            maxY: Int,
        ): Pair<Int, Int> {
            val safeMaxX = maxX.coerceAtLeast(minX)
            val safeMaxY = maxY.coerceAtLeast(minY)
            val cx = x.coerceIn(minX, safeMaxX)
            val cy = y.coerceIn(minY, safeMaxY)

            val distTop = abs(cy - minY)
            val distBottom = abs(safeMaxY - cy)
            val distLeft = abs(cx - minX)
            val distRight = abs(safeMaxX - cx)

            val minDist = minOf(distTop, distBottom, distLeft, distRight)
            return when (minDist) {
                distTop -> cx to minY
                distBottom -> cx to safeMaxY
                distLeft -> minX to cy
                else -> safeMaxX to cy
            }
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var pillView: View
    private lateinit var expandedView: View
    private lateinit var pillParams: WindowManager.LayoutParams
    private lateinit var expandedParams: WindowManager.LayoutParams

    private var isExpanded = false
    private var viewsAdded = false
    private var pillWidthPx = 0
    private var pillHeightPx = 0
    private var expandedInBottomHalf = false
    private var destroyed = false
    private var receiverRegistered = false
    private var hiddenByForeground = false
    private var musicService: MusicService? = null
    private var musicServiceBound = false

    private val musicConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? MusicService.MusicBinder ?: return
            musicService = binder.service.also { ms ->
                ms.bubbleStateListener = { title, artist, isPlaying, artUrl, positionMs, durationMs, themeName ->
                    handler.post {
                        if (!destroyed) {
                            applyState(title, artist, isPlaying, artUrl, positionMs, durationMs, themeName)
                        }
                    }
                }
            }
            musicService?.handleBubbleCommand("SYNC")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            musicService?.bubbleStateListener = null
            musicService = null
        }
    }

    private var currentTitle = ""
    private var currentArtist = ""
    private var currentIsPlaying = false
    private var currentPosition = 0L
    private var currentDuration = 0L
    private var currentArtBitmap: Bitmap? = null
    private var lastRequestedArtUrl: String? = null
    private var artLoadJob: Job? = null
    private var isScrubbingProgress = false
    private var accentColor: Int = 0xFFED5564.toInt()
    private var tintPrimary: Int = 0xCC1E1F29.toInt()
    private var tintSecondary: Int = 0xBB12131A.toInt()
    private var isNothingTheme = false
    private val nothingDotTypeface: Typeface? by lazy {
        runCatching { ResourcesCompat.getFont(this, R.font.ndot_matrix) }.getOrNull()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var positionAnchorElapsedMs = 0L

    private val foregroundObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_START -> {
                hiddenByForeground = true
                if (isExpanded) collapseExpanded(animate = false)
                updateVisibility()
            }
            Lifecycle.Event.ON_STOP -> {
                hiddenByForeground = false
                updateVisibility()
            }
            else -> Unit
        }
    }

    private val progressTicker = object : Runnable {
        override fun run() {
            if (destroyed) return
            if (currentIsPlaying && isExpanded && !hiddenByForeground) {
                if (!isScrubbingProgress) {
                    updateProgressBar()
                }
                handler.postDelayed(this, 500L)
            }
        }
    }

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent ?: return
            handleStateIntent(intent)
        }
    }

    private fun handleStateIntent(intent: Intent) {
        if (!intent.hasExtra(EXTRA_TITLE) && !intent.hasExtra(EXTRA_ART_URL) && !intent.hasExtra(EXTRA_IS_PLAYING) && !intent.hasExtra(EXTRA_THEME)) {
            return
        }
        applyState(
            title = intent.getStringExtra(EXTRA_TITLE) ?: currentTitle,
            artist = intent.getStringExtra(EXTRA_ARTIST) ?: currentArtist,
            isPlaying = if (intent.hasExtra(EXTRA_IS_PLAYING)) intent.getBooleanExtra(EXTRA_IS_PLAYING, false) else currentIsPlaying,
            artUrl = if (intent.hasExtra(EXTRA_ART_URL)) intent.getStringExtra(EXTRA_ART_URL) else lastRequestedArtUrl,
            positionMs = if (intent.hasExtra(EXTRA_POSITION)) intent.getLongExtra(EXTRA_POSITION, 0L).coerceAtLeast(0L) else currentPosition,
            durationMs = if (intent.hasExtra(EXTRA_DURATION)) intent.getLongExtra(EXTRA_DURATION, 0L).coerceAtLeast(0L) else currentDuration,
            themeName = intent.getStringExtra(EXTRA_THEME) ?: if (isNothingTheme) THEME_NOTHING else "NORMAL",
        )
    }

    private fun applyState(
        title: String,
        artist: String,
        isPlaying: Boolean,
        artUrl: String?,
        positionMs: Long,
        durationMs: Long,
        themeName: String = if (isNothingTheme) THEME_NOTHING else "NORMAL",
    ) {
        val nextNothing = themeName == THEME_NOTHING
        val themeChanged = nextNothing != isNothingTheme
        isNothingTheme = nextNothing
        currentTitle = title
        currentArtist = artist
        currentIsPlaying = isPlaying
        currentPosition = positionMs
        currentDuration = durationMs
        positionAnchorElapsedMs = android.os.SystemClock.elapsedRealtime()

        if (themeChanged) {
            applyThemeStyling()
        }
        updatePillUI()
        if (isExpanded) {
            updateExpandedUI()
        }
        syncProgressTicker()

        if (artUrl.isNullOrBlank()) {
            if (lastRequestedArtUrl != null) {
                lastRequestedArtUrl = null
                currentArtBitmap = null
                updatePillUI()
                if (isExpanded) updateExpandedUI()
            }
            return
        }

        if (artUrl == lastRequestedArtUrl && currentArtBitmap != null) return
        lastRequestedArtUrl = artUrl
        artLoadJob?.cancel()
        artLoadJob = scope.launch(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(applicationContext)
                    .data(artUrl)
                    .size(240, 240)
                    .allowHardware(false)
                    .build()
                val rawBitmap = SingletonImageLoader.get(applicationContext).execute(request).image?.toBitmap()
                    ?: return@launch
                val safeBitmap = if (rawBitmap.config == Bitmap.Config.HARDWARE) {
                    rawBitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    rawBitmap
                }
                val palette = runCatching {
                    Palette.from(safeBitmap).maximumColorCount(12).generate()
                }.getOrNull()
                val dominant = palette?.getDominantColor(0xFF1A1B24.toInt()) ?: 0xFF1A1B24.toInt()
                val vibrant = palette?.getVibrantColor(dominant) ?: dominant

                withContext(Dispatchers.Main) {
                    if (destroyed || lastRequestedArtUrl != artUrl) return@withContext
                    currentArtBitmap = safeBitmap
                    accentColor = vibrant
                    tintPrimary = adjustAlpha(dominant, 0.72f)
                    tintSecondary = adjustAlpha(vibrant, 0.38f)
                    applyGlassBackground(pillView, cornerDp = 18f)
                    applyGlassBackground(expandedView, cornerDp = 28f)
                    updatePillUI()
                    if (isExpanded) updateExpandedUI()
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        hiddenByForeground = SystemIslandDetector.isAppInForeground()

        try {
            createPillView()
            createExpandedView()
            viewsAdded = true
            updateVisibility()
        } catch (_: Exception) {
            runCatching { if (::pillView.isInitialized) windowManager.removeView(pillView) }
            runCatching { if (::expandedView.isInitialized) windowManager.removeView(expandedView) }
            stopSelf()
            return
        }

        ProcessLifecycleOwner.get().lifecycle.addObserver(foregroundObserver)

        val filter = IntentFilter(ACTION_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(updateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(updateReceiver, filter)
        }
        receiverRegistered = true

        musicServiceBound = runCatching {
            bindService(
                Intent(this, MusicService::class.java),
                musicConnection,
                Context.BIND_AUTO_CREATE,
            )
        }.getOrDefault(false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null && !destroyed) {
            handleStateIntent(intent)
        }
        return START_NOT_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createPillView() {
        val dp = resources.displayMetrics.density
        val widthPx = (196 * dp).toInt()
        val heightPx = (36 * dp).toInt()
        pillWidthPx = widthPx
        pillHeightPx = heightPx

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val padH = (8 * dp).toInt()
            val padV = (5 * dp).toInt()
            setPadding(padH, padV, padH, padV)
            applyGlassBackground(this, cornerDp = 18f)
        }

        val artSize = (24 * dp).toInt()
        val artView = ImageView(this).apply {
            tag = "pillArt"
            setImageResource(R.drawable.music_note)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = circularOutlineProvider()
            layoutParams = LinearLayout.LayoutParams(artSize, artSize).apply {
                marginEnd = (8 * dp).toInt()
            }
        }
        row.addView(artView)

        val titleView = TextView(this).apply {
            tag = "pillTitle"
            text = currentTitle.ifBlank { "Dezzy" }
            textSize = 12f
            setTextColor(0xFFFFFFFF.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(titleView)

        val stateIcon = ImageView(this).apply {
            tag = "pillState"
            setImageResource(if (currentIsPlaying) R.drawable.graphic_eq else R.drawable.play)
            setColorFilter(0xEEFFFFFF.toInt())
            val s = (16 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(s, s).apply {
                marginStart = (6 * dp).toInt()
            }
        }
        row.addView(stateIcon)

        pillView = row

        val bounds = pillEdgeBounds()
        pillParams = createOverlayParams(
            width = widthPx,
            height = heightPx,
            extraFlags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((resources.displayMetrics.widthPixels - widthPx) / 2).coerceIn(bounds.minX, bounds.maxX)
            y = bounds.minY
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startParamX = 0
        var startParamY = 0
        var rawStartX = 0f
        var rawStartY = 0f
        var moved = false

        pillView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startParamX = pillParams.x
                    startParamY = pillParams.y
                    rawStartX = event.rawX
                    rawStartY = event.rawY
                    moved = false
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(85).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - rawStartX).toInt()
                    val dy = (event.rawY - rawStartY).toInt()
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                    }
                    if (moved) {
                        val b = pillEdgeBounds()
                        val (edgeX, edgeY) = projectToScreenEdges(
                            x = startParamX + dx,
                            y = startParamY + dy,
                            minX = b.minX,
                            maxX = b.maxX,
                            minY = b.minY,
                            maxY = b.maxY,
                        )
                        pillParams.x = edgeX
                        pillParams.y = edgeY
                        runCatching { windowManager.updateViewLayout(pillView, pillParams) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                    if (!moved) {
                        expandIsland()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                    false
                }
                else -> false
            }
        }

        windowManager.addView(pillView, pillParams)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createExpandedView() {
        val dp = resources.displayMetrics.density
        val pad = (14 * dp).toInt()
        val widthPx = (318 * dp).toInt().coerceAtMost(resources.displayMetrics.widthPixels - (24 * dp).toInt())

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
            alpha = 0f
            scaleX = 0.88f
            scaleY = 0.82f
            applyGlassBackground(this, cornerDp = 28f)
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val artSize = (52 * dp).toInt()
        val artView = ImageView(this).apply {
            tag = "expandedArt"
            setImageResource(R.drawable.music_note)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = roundedOutlineProvider(14 * dp)
            layoutParams = LinearLayout.LayoutParams(artSize, artSize).apply {
                marginEnd = (12 * dp).toInt()
            }
        }
        topRow.addView(artView)

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleView = TextView(this).apply {
            tag = "title"
            text = currentTitle.ifBlank { "Dezzy" }
            textSize = 15f
            setTextColor(0xFFFFFFFF.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        infoCol.addView(titleView)

        val artistView = TextView(this).apply {
            tag = "artist"
            text = currentArtist.ifBlank { "..." }
            textSize = 12.5f
            setTextColor(0xCCFFFFFF.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        infoCol.addView(artistView)
        topRow.addView(infoCol)

        val openBtn = TextView(this).apply {
            tag = "openBtn"
            text = getString(R.string.app_name)
            textSize = 11f
            setTextColor(0xFFFFFFFF.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            background = createGlassButtonDrawable(prominent = false, cornerDp = 14f)
            setOnClickListener {
                collapseExpanded(animate = false)
                val openIntent = Intent(this@BubbleService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(openIntent)
            }
        }
        topRow.addView(openBtn)
        container.addView(topRow)

        // Interactive LiquidGlass / Nothing Glyph progress SeekBar + timestamps
        val progressSeekBar = SeekBar(this).apply {
            tag = "progressSeekBar"
            max = 1000
            progress = 0
            splitTrack = false
            setPadding((6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt())
            applySeekBarTheme(this)
            thumbOffset = (6 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (8 * dp).toInt()
            }
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {
                        isScrubbingProgress = true
                    }

                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser && currentDuration > 0L) {
                            val previewMs = (currentDuration * (progress / 1000.0)).toLong()
                            expandedView.findViewWithTag<TextView>("elapsedTime")?.text = formatTimeMs(previewMs)
                        }
                    }

                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        val bar = seekBar ?: run {
                            isScrubbingProgress = false
                            return
                        }
                        if (currentDuration > 0L) {
                            val targetMs = (currentDuration * (bar.progress / 1000.0)).toLong().coerceIn(0L, currentDuration)
                            currentPosition = targetMs
                            positionAnchorElapsedMs = android.os.SystemClock.elapsedRealtime()
                            expandedView.findViewWithTag<TextView>("elapsedTime")?.text = formatTimeMs(targetMs)
                            sendPlayerCommand("SEEK_TO", positionMs = targetMs)
                        }
                        isScrubbingProgress = false
                    }
                },
            )
        }
        container.addView(progressSeekBar)

        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setPadding((6 * dp).toInt(), 0, (6 * dp).toInt(), 0)
        }
        val elapsedView = TextView(this).apply {
            tag = "elapsedTime"
            text = "0:00"
            textSize = 10.5f
            setTextColor(0xCCFFFFFF.toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val durationView = TextView(this).apply {
            tag = "durationTime"
            text = "0:00"
            textSize = 10.5f
            setTextColor(0x99FFFFFF.toInt())
        }
        timeRow.addView(elapsedView)
        timeRow.addView(durationView)
        container.addView(timeRow)

        // Transport row with LiquidGlass circular buttons
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (12 * dp).toInt()
            }
        }

        val smallBtnSize = (42 * dp).toInt()
        val playBtnSize = (50 * dp).toInt()

        val prevBtn = createGlassTransportButton(R.drawable.skip_previous, smallBtnSize, prominent = false, tag = "prevBtn") {
            sendPlayerCommand("PREVIOUS")
        }
        controlsRow.addView(prevBtn)

        val playPauseBtn = createGlassTransportButton(
            if (currentIsPlaying) R.drawable.pause else R.drawable.play,
            playBtnSize,
            prominent = true,
            tag = "playPause",
        ) {
            sendPlayerCommand("PLAY_PAUSE")
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = (14 * dp).toInt()
                marginEnd = (14 * dp).toInt()
            }
        }
        controlsRow.addView(playPauseBtn)

        val nextBtn = createGlassTransportButton(R.drawable.skip_next, smallBtnSize, prominent = false, tag = "nextBtn") {
            sendPlayerCommand("NEXT")
        }
        controlsRow.addView(nextBtn)

        val collapseBtn = createGlassTransportButton(R.drawable.expand_less, smallBtnSize, prominent = false, tag = "collapseBtn") {
            collapseExpanded(animate = true)
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = (14 * dp).toInt()
        }
        controlsRow.addView(collapseBtn)

        container.addView(controlsRow)

        expandedView = container
        expandedParams = createOverlayParams(
            width = widthPx,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            extraFlags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = getTopIslandMarginPx()
        }

        var swipeStartY = 0f
        expandedView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    collapseExpanded(animate = true)
                    true
                }
                MotionEvent.ACTION_DOWN -> {
                    swipeStartY = event.rawY
                    false
                }
                MotionEvent.ACTION_UP -> {
                    val delta = if (expandedInBottomHalf) event.rawY - swipeStartY else swipeStartY - event.rawY
                    if (delta > 36 * dp) {
                        collapseExpanded(animate = true)
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        windowManager.addView(expandedView, expandedParams)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createGlassTransportButton(
        iconRes: Int,
        sizePx: Int,
        prominent: Boolean,
        tag: String? = null,
        onClick: () -> Unit,
    ): ImageButton {
        val dp = resources.displayMetrics.density
        val pad = (10 * dp).toInt()
        return ImageButton(this).apply {
            if (tag != null) this.tag = tag
            setImageResource(iconRes)
            setColorFilter(0xFFFFFFFF.toInt())
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            background = createGlassButtonDrawable(prominent = prominent, cornerDp = sizePx / (2f * dp))
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(75).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                }
                false
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createGlassButtonDrawable(prominent: Boolean, cornerDp: Float): GradientDrawable {
        val dp = resources.displayMetrics.density
        if (isNothingTheme) {
            return GradientDrawable().apply {
                cornerRadius = cornerDp * dp
                setColor(if (prominent) 0xFFD71920.toInt() else 0xFF17191D.toInt())
                setStroke(
                    (1 * dp).toInt().coerceAtLeast(1),
                    if (prominent) 0xCCFFFFFF.toInt() else 0x3DFFFFFF,
                )
            }
        }
        val colors = if (prominent) {
            intArrayOf(adjustAlpha(accentColor, 0.78f), adjustAlpha(accentColor, 0.36f))
        } else {
            intArrayOf(0x3DFFFFFF, 0x16FFFFFF)
        }
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadius = cornerDp * dp
            setStroke((1 * dp).toInt().coerceAtLeast(1), if (prominent) 0x99FFFFFF.toInt() else 0x55FFFFFF)
        }
    }

    private fun applySeekBarTheme(bar: SeekBar) {
        val dp = resources.displayMetrics.density
        val trackBg = GradientDrawable().apply {
            setColor(if (isNothingTheme) 0x2EFFFFFF else 0x3DFFFFFF)
            cornerRadius = 3 * dp
        }
        val progressFill = ClipDrawable(
            GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                if (isNothingTheme) {
                    intArrayOf(0xFFD71920.toInt(), 0xFFD71920.toInt())
                } else {
                    intArrayOf(0xFFFFFFFF.toInt(), 0xFF7BE4FF.toInt())
                },
            ).apply {
                cornerRadius = 3 * dp
            },
            Gravity.START,
            ClipDrawable.HORIZONTAL,
        )
        bar.progressDrawable = LayerDrawable(arrayOf(trackBg, progressFill)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
        bar.thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize((16 * dp).toInt(), (16 * dp).toInt())
            setColor(if (isNothingTheme) 0xFFD71920.toInt() else 0xFFFFFFFF.toInt())
            setStroke(
                (1 * dp).toInt().coerceAtLeast(1),
                if (isNothingTheme) 0xFFFFFFFF.toInt() else 0xAA8BE2FF.toInt(),
            )
        }
    }

    private fun applyThemeStyling() {
        if (destroyed || !viewsAdded) return
        applyGlassBackground(pillView, cornerDp = 18f)
        applyGlassBackground(expandedView, cornerDp = 28f)
        val dotFace = if (isNothingTheme) nothingDotTypeface else null
        pillView.findViewWithTag<TextView>("pillTitle")?.let { tv ->
            if (dotFace != null) tv.typeface = dotFace else tv.setTypeface(null, Typeface.BOLD)
        }
        expandedView.findViewWithTag<TextView>("title")?.let { tv ->
            if (dotFace != null) tv.typeface = dotFace else tv.setTypeface(null, Typeface.BOLD)
        }
        expandedView.findViewWithTag<SeekBar>("progressSeekBar")?.let(::applySeekBarTheme)
        expandedView.findViewWithTag<View>("openBtn")?.background =
            createGlassButtonDrawable(prominent = false, cornerDp = 14f)
        expandedView.findViewWithTag<View>("playPause")?.background =
            createGlassButtonDrawable(prominent = true, cornerDp = 25f)
        listOf("prevBtn", "nextBtn", "collapseBtn").forEach { tag ->
            expandedView.findViewWithTag<View>(tag)?.background =
                createGlassButtonDrawable(prominent = false, cornerDp = 21f)
        }
    }

    private fun applyGlassBackground(view: View, cornerDp: Float) {
        val dp = resources.displayMetrics.density
        val radius = cornerDp * dp

        if (isNothingTheme) {
            val oledSurface = GradientDrawable().apply {
                cornerRadius = radius
                setColor(0xFF0D0E11.toInt())
                setStroke((1 * dp).toInt().coerceAtLeast(1), 0x42FFFFFF)
            }
            view.background = oledSurface
            view.clipToOutline = true
            view.outlineProvider = roundedOutlineProvider(radius)
            return
        }

        // Base adaptive translucent layer (safe on API 26-30 and fallback)
        val baseLayer = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(tintPrimary, tintSecondary),
        ).apply {
            cornerRadius = radius
        }

        // Specular top-edge liquid highlight
        val specularLayer = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x42FFFFFF, 0x0AFFFFFF, 0x14FFFFFF),
        ).apply {
            cornerRadius = radius
            setStroke((1 * dp).toInt().coerceAtLeast(1), 0x6EFFFFFF)
        }

        view.background = LayerDrawable(arrayOf(baseLayer, specularLayer))
        view.clipToOutline = true
        view.outlineProvider = roundedOutlineProvider(radius)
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
        val blurFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isCrossWindowBlurSupported()) {
            WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        } else {
            0
        }
        return WindowManager.LayoutParams(
            width,
            height,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                extraFlags or
                blurFlag,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isCrossWindowBlurSupported()) {
                blurBehindRadius = (18 * resources.displayMetrics.density).toInt()
            }
        }
    }

    private fun isCrossWindowBlurSupported(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
        } else {
            false
        }

    private data class EdgeBounds(
        val minX: Int,
        val maxX: Int,
        val minY: Int,
        val maxY: Int,
    )

    private fun pillEdgeBounds(): EdgeBounds {
        val dp = resources.displayMetrics.density
        val marginX = (8 * dp).toInt()
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val minY = getTopIslandMarginPx()
        val maxY = (screenH - pillHeightPx - getBottomEdgeMarginPx()).coerceAtLeast(minY)
        val maxX = (screenW - pillWidthPx - marginX).coerceAtLeast(marginX)
        return EdgeBounds(minX = marginX, maxX = maxX, minY = minY, maxY = maxY)
    }

    private fun getTopIslandMarginPx(): Int {
        val dp = resources.displayMetrics.density
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarPx = if (resId > 0) resources.getDimensionPixelSize(resId) else (28 * dp).toInt()
        return (statusBarPx * 0.22f).toInt().coerceAtLeast((8 * dp).toInt())
    }

    private fun getBottomEdgeMarginPx(): Int {
        val dp = resources.displayMetrics.density
        val resId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val navBarPx = if (resId > 0) resources.getDimensionPixelSize(resId) else (20 * dp).toInt()
        return (navBarPx * 0.45f).toInt().coerceAtLeast((10 * dp).toInt())
    }

    private fun expandIsland() {
        if (destroyed || !viewsAdded || isExpanded) return
        val dp = resources.displayMetrics.density
        val margin = (10 * dp).toInt()
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val expW = expandedParams.width
        val alignedX = (pillParams.x + pillWidthPx / 2 - expW / 2)
            .coerceIn(margin, (screenW - expW - margin).coerceAtLeast(margin))
        val inBottomHalf = (pillParams.y + pillHeightPx / 2) > (screenH / 2)
        expandedInBottomHalf = inBottomHalf
        if (!inBottomHalf) {
            expandedParams.gravity = Gravity.TOP or Gravity.START
            expandedParams.x = alignedX
            expandedParams.y = pillParams.y.coerceAtLeast(getTopIslandMarginPx())
        } else {
            expandedParams.gravity = Gravity.BOTTOM or Gravity.START
            expandedParams.x = alignedX
            expandedParams.y = (screenH - pillParams.y - pillHeightPx).coerceAtLeast(getBottomEdgeMarginPx())
        }
        runCatching { windowManager.updateViewLayout(expandedView, expandedParams) }

        isExpanded = true
        updateExpandedUI()
        pillView.visibility = View.GONE
        expandedView.visibility = View.VISIBLE
        expandedView.animate().cancel()
        expandedView.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200)
            .setInterpolator(DecelerateInterpolator())
            .start()
        syncProgressTicker()
    }

    private fun collapseExpanded(animate: Boolean) {
        if (destroyed || !viewsAdded || !isExpanded) return
        isExpanded = false
        syncProgressTicker()
        if (!animate) {
            expandedView.visibility = View.GONE
            expandedView.alpha = 0f
            expandedView.scaleX = 0.88f
            expandedView.scaleY = 0.82f
            updateVisibility()
            return
        }
        expandedView.animate().cancel()
        expandedView.animate()
            .alpha(0f)
            .scaleX(0.88f)
            .scaleY(0.82f)
            .setDuration(160)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!destroyed) {
                    expandedView.visibility = View.GONE
                    updateVisibility()
                }
            }
            .start()
    }

    private fun updateVisibility() {
        if (destroyed || !viewsAdded) return
        if (hiddenByForeground) {
            pillView.visibility = View.GONE
            expandedView.visibility = View.GONE
        } else {
            pillView.visibility = if (isExpanded) View.GONE else View.VISIBLE
            expandedView.visibility = if (isExpanded) View.VISIBLE else View.GONE
        }
    }

    private fun syncProgressTicker() {
        handler.removeCallbacks(progressTicker)
        if (!destroyed && isExpanded && currentIsPlaying && !hiddenByForeground) {
            handler.post(progressTicker)
        }
    }

    private fun shownPositionMs(): Long {
        val extra = if (currentIsPlaying && positionAnchorElapsedMs > 0L) {
            android.os.SystemClock.elapsedRealtime() - positionAnchorElapsedMs
        } else {
            0L
        }
        val pos = currentPosition + extra
        return if (currentDuration > 0) pos.coerceAtMost(currentDuration) else pos
    }

    private fun updateProgressBar() {
        if (destroyed || !viewsAdded || isScrubbingProgress) return
        val seekBar = expandedView.findViewWithTag<SeekBar>("progressSeekBar")
        val elapsedView = expandedView.findViewWithTag<TextView>("elapsedTime")
        val durationView = expandedView.findViewWithTag<TextView>("durationTime")
        val shownMs = shownPositionMs()
        if (currentDuration > 0L) {
            val ratio = (shownMs.toFloat() / currentDuration.toFloat()).coerceIn(0f, 1f)
            seekBar?.progress = (ratio * 1000f).toInt()
            elapsedView?.text = formatTimeMs(shownMs)
            durationView?.text = formatTimeMs(currentDuration)
        } else {
            seekBar?.progress = 0
            elapsedView?.text = formatTimeMs(shownMs)
            durationView?.text = "0:00"
        }
    }

    private fun formatTimeMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private fun updatePillUI() {
        if (destroyed || !viewsAdded) return
        pillView.findViewWithTag<TextView>("pillTitle")?.text = currentTitle.ifBlank { "Dezzy" }
        pillView.findViewWithTag<ImageView>("pillState")?.apply {
            setImageResource(if (currentIsPlaying) R.drawable.graphic_eq else R.drawable.play)
            setColorFilter(if (isNothingTheme && currentIsPlaying) 0xFFD71920.toInt() else 0xEEFFFFFF.toInt())
        }
        val artView = pillView.findViewWithTag<ImageView>("pillArt")
        if (currentArtBitmap != null) {
            artView?.setImageBitmap(currentArtBitmap)
        } else {
            artView?.setImageResource(R.drawable.music_note)
        }
    }

    private fun updateExpandedUI() {
        if (destroyed || !viewsAdded) return
        expandedView.findViewWithTag<TextView>("title")?.text = currentTitle.ifBlank { "Dezzy" }
        expandedView.findViewWithTag<TextView>("artist")?.text = currentArtist.ifBlank { "..." }
        expandedView.findViewWithTag<ImageButton>("playPause")?.setImageResource(
            if (currentIsPlaying) R.drawable.pause else R.drawable.play
        )
        val artView = expandedView.findViewWithTag<ImageView>("expandedArt")
        if (currentArtBitmap != null) {
            artView?.setImageBitmap(currentArtBitmap)
        } else {
            artView?.setImageResource(R.drawable.music_note)
        }
        updateProgressBar()
    }

    private fun adjustAlpha(color: Int, factor: Float): Int {
        val alpha = Math.round(android.graphics.Color.alpha(color) * factor)
        return android.graphics.Color.argb(
            alpha,
            android.graphics.Color.red(color),
            android.graphics.Color.green(color),
            android.graphics.Color.blue(color),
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

    private fun sendPlayerCommand(command: String, positionMs: Long = -1L) {
        if (command == "PLAY_PAUSE") {
            currentIsPlaying = !currentIsPlaying
            updatePillUI()
            if (isExpanded) updateExpandedUI()
            syncProgressTicker()
        }
        val boundService = musicService
        if (boundService != null) {
            boundService.handleBubbleCommand(command, positionMs)
            return
        }
        val intent = Intent("com.dezzy.music.BUBBLE_COMMAND").apply {
            putExtra("command", command)
            if (positionMs >= 0L) {
                putExtra(EXTRA_POSITION, positionMs)
            }
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        destroyed = true
        handler.removeCallbacks(progressTicker)
        runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(foregroundObserver) }
        if (musicServiceBound) {
            musicService?.bubbleStateListener = null
            runCatching { unbindService(musicConnection) }
            musicServiceBound = false
        }
        musicService = null
        scope.cancel()
        if (receiverRegistered) {
            runCatching { unregisterReceiver(updateReceiver) }
        }
        if (::pillView.isInitialized) {
            runCatching { pillView.animate().cancel() }
            runCatching { windowManager.removeView(pillView) }
        }
        if (::expandedView.isInitialized) {
            runCatching { expandedView.animate().cancel() }
            runCatching { windowManager.removeView(expandedView) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
