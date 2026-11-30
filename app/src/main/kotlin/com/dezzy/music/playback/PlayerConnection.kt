/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */



package com.dezzy.music.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Timeline
import com.dezzy.music.db.MusicDatabase
import com.dezzy.music.extensions.getCurrentQueueIndex
import com.dezzy.music.extensions.getQueueWindows
import com.dezzy.music.extensions.toMediaItem
import com.dezzy.music.extensions.metadata
import com.dezzy.music.playback.MusicService.MusicBinder
import com.dezzy.music.playback.queues.Queue
import com.dezzy.music.utils.reportException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerConnection(
    context: Context,
    binder: MusicBinder,
    val database: MusicDatabase,
    scope: CoroutineScope,
) : Player.Listener {
    val service = binder.service
    val player = service.player

    val playbackState = MutableStateFlow(player.playbackState)
    private val playWhenReady = MutableStateFlow(player.playWhenReady)
    val playbackParameters = MutableStateFlow(player.playbackParameters)
    val isPlaying =
        combine(playbackState, playWhenReady) { playbackState, playWhenReady ->
            playWhenReady && playbackState != STATE_ENDED
        }.stateIn(
            scope,
            SharingStarted.Lazily,
            player.playWhenReady && player.playbackState != STATE_ENDED
        )
    val mediaMetadata = service.currentMediaMetadata
    val currentSong =
        mediaMetadata.flatMapLatest {
            database.song(it?.id)
        }

    // "Me gusta" optimista: se rellena AL INSTANTE al tocar, sin esperar el
    // viaje de ida y vuelta a la base de datos (que en algunos equipos tardaba
    // en reflejarse — "se tarda en rellenarse"). La BD lo confirma después; el
    // override se ignora en cuanto cambia de canción (comprueba el id).
    private val optimisticLike = MutableStateFlow<Pair<String, Boolean>?>(null)
    val currentSongLiked =
        combine(currentSong, optimisticLike) { song, opt ->
            if (opt != null && opt.first == song?.id) opt.second
            else song?.song?.liked == true
        }.stateIn(scope, SharingStarted.Lazily, false)
    val currentLyrics = mediaMetadata.flatMapLatest { mediaMetadata ->
        database.lyrics(mediaMetadata?.id)
    }
    val currentFormat =
        mediaMetadata.flatMapLatest { mediaMetadata ->
            database.format(mediaMetadata?.id)
        }

    val queueTitle = MutableStateFlow<String?>(null)
    val queueWindows = MutableStateFlow<List<Timeline.Window>>(emptyList())
    val currentMediaItemIndex = MutableStateFlow(-1)
    val currentWindowIndex = MutableStateFlow(-1)

    val shuffleModeEnabled = MutableStateFlow(false)
    val repeatMode = MutableStateFlow(REPEAT_MODE_OFF)

    val canSkipPrevious = MutableStateFlow(true)
    val canSkipNext = MutableStateFlow(true)

    val error = MutableStateFlow<PlaybackException?>(null)
    val waitingForNetworkConnection = service.waitingForNetworkConnection
    val queueRestoreCompleted = service.queueRestoreCompleted

    // Music video ("watch the video") mode — see MusicService's standalone video player.
    val videoModeActive = service.videoModeActive
    val videoModeLoading = service.videoModeLoading
    val videoModeError = service.videoModeError
    val videoPlayerInstance = service.videoPlayerInstance

    fun enableVideoMode() = service.enableVideoMode()
    fun disableVideoMode() = service.disableVideoMode()

    /** Alturas disponibles (p. ej. 1080, 720…), la elegida (null = automática) y la que suena. */
    val videoQualityOptions = service.videoQualityOptions
    val videoSelectedHeight = service.videoSelectedHeight
    val videoPlayingHeight = service.videoPlayingHeight
    fun setVideoQuality(height: Int?) = service.setVideoQuality(height)
    fun retryVideoMode() = service.retryVideoMode()
    fun downloadCurrentVideo() = service.downloadCurrentVideo()

    // Chromecast & Wi-Fi Cast
    val castConnected = service.castConnected
    val castDeviceName = service.castDeviceName
    val castDisplayMode = service.castDisplayMode
    val castShowQr = service.castShowQr
    val wifiCastConnected = service.wifiCastConnected
    val wifiCastLabel = service.wifiCastLabel
    val wifiCastJoinUrl = service.wifiCastJoinUrl
    val wifiCastDlnaDevices = service.wifiCastDlnaDevices
    val wifiCastScanning = service.wifiCastScanning
    val wifiCastActiveDlna = service.wifiCastActiveDlna
    fun stopCasting() = service.stopCasting()
    fun setCastDisplayMode(mode: com.dezzy.music.constants.CastDisplayMode) = service.setCastDisplayMode(mode)
    fun setCastShowQr(show: Boolean) = service.setCastShowQr(show)
    fun startWifiCastServer() = service.startWifiCastServer()
    fun discoverWifiCastTvs() = service.discoverWifiCastTvs()
    fun connectWifiDlnaTv(tv: com.dezzy.music.playback.cast.WifiCastServer.DlnaTvDevice) = service.connectWifiDlnaTv(tv)
    fun stopWifiCasting() = service.stopWifiCasting()

    init {
        player.addListener(this)

        playbackState.value = player.playbackState
        playWhenReady.value = player.playWhenReady
        playbackParameters.value = player.playbackParameters
        queueTitle.value = service.queueTitle
        queueWindows.value = player.getQueueWindows()
        currentWindowIndex.value = player.getCurrentQueueIndex()
        currentMediaItemIndex.value = player.currentMediaItemIndex
        shuffleModeEnabled.value = player.shuffleModeEnabled
        repeatMode.value = player.repeatMode
    }

    fun requestDjSong(request: String) {
        service.requestDjSong(request)
    }

    fun playQueue(queue: Queue) {
        service.playQueue(queue)
    }

    fun startRadioSeamlessly() {
        service.startRadioSeamlessly()
    }

    fun playNext(item: MediaItem) = playNext(listOf(item))

    fun playNext(items: List<MediaItem>) {
        service.playNext(items)
    }

    fun addToQueue(item: MediaItem) = addToQueue(listOf(item))

    fun addToQueue(items: List<MediaItem>) {
        service.addToQueue(items)
    }

    fun toggleLike() {
        // Voltea el estado optimista ya, para que el corazón responda al toque.
        mediaMetadata.value?.id?.let { id ->
            optimisticLike.value = id to !currentSongLiked.value
        }
        service.toggleLike()
    }

    /**
     * Reproduce un stream lossless (FLAC del resolver) de inmediato: registra la
     * URL bajo el mediaId y encola la pista. El player la reproduce progresivamente
     * (ver el passthrough "flacstream_" en MusicService), sin pasar por YouTube.
     */
    fun playLosslessStream(metadata: com.dezzy.music.models.MediaMetadata, streamUrl: String) {
        service.flacStreamUrls[metadata.id] = streamUrl
        playQueue(
            com.dezzy.music.playback.queues.ListQueue(
                title = metadata.title,
                items = listOf(metadata.toMediaItem()),
            ),
        )
    }

    fun seekToNext() {
        val state = service.togetherSessionState.value as? com.dezzy.music.together.TogetherSessionState.Joined
        if (state?.role is com.dezzy.music.together.TogetherRole.Guest) {
            service.requestTogetherControl(com.dezzy.music.together.ControlAction.SkipNext)
            return
        }
        service.skipToNextManual()
        // Immediately restart the Discord presence updater so it picks up the new track without waiting
        if (com.dezzy.music.ui.screens.settings.DiscordPresenceManager.isRunning()) {
            try {
                com.dezzy.music.ui.screens.settings.DiscordPresenceManager.restart()
            } catch (_: Exception) {}
        }
    }

    fun seekToPrevious() {
        val state = service.togetherSessionState.value as? com.dezzy.music.together.TogetherSessionState.Joined
        if (state?.role is com.dezzy.music.together.TogetherRole.Guest) {
            service.requestTogetherControl(com.dezzy.music.together.ControlAction.SkipPrevious)
            return
        }
        service.skipToPreviousManual()
        // Immediately restart the Discord presence updater so it picks up the new track without waiting
        if (com.dezzy.music.ui.screens.settings.DiscordPresenceManager.isRunning()) {
            try {
                com.dezzy.music.ui.screens.settings.DiscordPresenceManager.restart()
            } catch (_: Exception) {}
        }
    }

    override fun onPlaybackStateChanged(state: Int) {
        playbackState.value = state
        error.value = player.playerError
    }

    override fun onPlayWhenReadyChanged(
        newPlayWhenReady: Boolean,
        reason: Int,
    ) {
        playWhenReady.value = newPlayWhenReady
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        this.playbackParameters.value = playbackParameters
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        currentMediaItemIndex.value = player.currentMediaItemIndex
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onTimelineChanged(
        timeline: Timeline,
        reason: Int,
    ) {
        queueWindows.value = player.getQueueWindows()
        queueTitle.value = service.queueTitle
        currentMediaItemIndex.value = player.currentMediaItemIndex
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onShuffleModeEnabledChanged(enabled: Boolean) {
        shuffleModeEnabled.value = enabled
        queueWindows.value = player.getQueueWindows()
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onRepeatModeChanged(mode: Int) {
        repeatMode.value = mode
        updateCanSkipPreviousAndNext()
    }

    override fun onPlayerErrorChanged(playbackError: PlaybackException?) {
        if (playbackError != null) {
            reportException(playbackError)
        }
        error.value = playbackError
    }

    private fun updateCanSkipPreviousAndNext() {
        if (!player.currentTimeline.isEmpty) {
            val window =
                player.currentTimeline.getWindow(player.currentMediaItemIndex, Timeline.Window())
            canSkipPrevious.value = player.isCommandAvailable(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) ||
                    !window.isLive ||
                    player.isCommandAvailable(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            canSkipNext.value = window.isLive &&
                    window.isDynamic ||
                    player.isCommandAvailable(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        } else {
            canSkipPrevious.value = false
            canSkipNext.value = false
        }
    }

    fun dispose() {
        player.removeListener(this)
    }
}
