/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dezzy.music.constants.HideExplicitKey
import com.dezzy.music.constants.HideVideoKey
import com.dezzy.music.db.MusicDatabase
import com.dezzy.music.innertube.YouTube
import com.dezzy.music.innertube.models.ArtistItem
import com.dezzy.music.innertube.models.SongItem
import com.dezzy.music.innertube.models.WatchEndpoint
import com.dezzy.music.innertube.models.filterExplicit
import com.dezzy.music.innertube.models.filterVideo
import com.dezzy.music.innertube.pages.MoodAndGenres
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.models.toMediaMetadata
import com.dezzy.music.ui.player.CanvasArtworkPlaybackCache
import com.dezzy.music.utils.dataStore
import com.dezzy.music.utils.get
import com.dezzy.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchShortItem(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val badge: String,
    val metadata: MediaMetadata,
)

data class SearchArtistCardData(
    val id: String,
    val name: String,
    val thumbnailUrl: String?,
    val badge: String,
    val subtitle: String,
    val highlighted: Boolean,
    val playEndpoint: WatchEndpoint? = null,
    val fallbackSong: MediaMetadata? = null,
)

@HiltViewModel
class SearchHomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) : ViewModel() {

    private val _moodAndGenres = MutableStateFlow<List<MoodAndGenres.Item>?>(null)
    val moodAndGenres: StateFlow<List<MoodAndGenres.Item>?> = _moodAndGenres.asStateFlow()

    private val _shortSongs = MutableStateFlow<List<SearchShortItem>>(emptyList())
    val shortSongs: StateFlow<List<SearchShortItem>> = _shortSongs.asStateFlow()

    private val _artistCards = MutableStateFlow<List<SearchArtistCardData>>(emptyList())
    val artistCards: StateFlow<List<SearchArtistCardData>> = _artistCards.asStateFlow()

    init {
        loadLocalSeed()
        loadRemoteDiscovery()
    }

    private fun loadLocalSeed() {
        viewModelScope.launch(Dispatchers.IO) {
            val localSongs = runCatching { database.mostPlayedSongs(0L, limit = 16).first() }
                .getOrDefault(emptyList())
            val localArtists = runCatching { database.allArtistsByPlayTime().first() }
                .getOrDefault(emptyList())

            val seedShorts = localSongs
                .filter { !it.id.startsWith("local_") }
                .take(10)
                .map { song ->
                    val hasCanvas = CanvasArtworkPlaybackCache.get(song.id) != null
                    val meta = song.toMediaMetadata()
                    SearchShortItem(
                        id = song.id,
                        title = song.title,
                        artist = song.artists.joinToString(", ") { it.name }.ifBlank { "Dezzy" },
                        thumbnailUrl = song.thumbnailUrl,
                        badge = if (hasCanvas) "CANVAS" else "TU TOP",
                        metadata = meta,
                    )
                }
            if (seedShorts.isNotEmpty() && _shortSongs.value.isEmpty()) {
                _shortSongs.value = seedShorts
            }

            val seedArtists = localArtists
                .filter { it.artist.isYouTubeArtist && !it.thumbnailUrl.isNullOrBlank() }
                .take(10)
                .map { a ->
                    val fallback = localSongs.firstOrNull { s -> s.artists.any { it.id == a.id } }?.toMediaMetadata()
                    SearchArtistCardData(
                        id = a.id,
                        name = a.title,
                        thumbnailUrl = a.thumbnailUrl,
                        badge = if (a.artist.bookmarkedAt != null) "FAVORITO" else "TU TOP",
                        subtitle = if (a.songCount > 0) "${a.songCount} canciones" else "En tu historial",
                        highlighted = a.artist.bookmarkedAt != null,
                        fallbackSong = fallback,
                    )
                }
            if (seedArtists.isNotEmpty() && _artistCards.value.isEmpty()) {
                _artistCards.value = seedArtists
            }
        }
    }

    private fun loadRemoteDiscovery() {
        viewModelScope.launch(Dispatchers.IO) {
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideo = context.dataStore.get(HideVideoKey, false)

            val exploreJob = async { YouTube.explore().onFailure { reportException(it) }.getOrNull() }
            val homeJob = async { YouTube.home().getOrNull() }
            val chartsJob = async { YouTube.getChartsPage().getOrNull() }

            val explore = exploreJob.await()
            if (explore != null) {
                _moodAndGenres.value = explore.moodAndGenres
            }

            val home = homeJob.await()
            val charts = chartsJob.await()

            val localSongs = runCatching { database.mostPlayedSongs(0L, limit = 16).first() }
                .getOrDefault(emptyList())
            val localArtists = runCatching { database.allArtistsByPlayTime().first() }
                .getOrDefault(emptyList())

            // ── Shorts: mezcla personalizada + recomendaciones de Home y Charts ──
            val shortsMap = linkedMapOf<String, SearchShortItem>()
            fun addSong(song: SongItem, badge: String) {
                if (shortsMap.containsKey(song.id) || shortsMap.size >= 14) return
                val hasCanvas = CanvasArtworkPlaybackCache.get(song.id) != null
                val meta = song.toMediaMetadata()
                shortsMap[song.id] = SearchShortItem(
                    id = song.id,
                    title = song.title,
                    artist = song.artists.joinToString(", ") { it.name }.ifBlank { "Dezzy" },
                    thumbnailUrl = song.thumbnail,
                    badge = if (hasCanvas) "CANVAS" else badge,
                    metadata = meta,
                )
            }

            home?.sections?.forEach { section ->
                section.items.filterIsInstance<SongItem>()
                    .filterExplicit(hideExplicit)
                    .filterVideo(hideVideo)
                    .take(4)
                    .forEach { addSong(it, "PARA TI") }
            }
            charts?.sections?.forEach { section ->
                section.items.filterIsInstance<SongItem>()
                    .filterExplicit(hideExplicit)
                    .filterVideo(hideVideo)
                    .take(4)
                    .forEach { addSong(it, "TENDENCIA") }
            }
            localSongs.filter { !it.id.startsWith("local_") }.take(6).forEach { song ->
                if (!shortsMap.containsKey(song.id) && shortsMap.size < 14) {
                    val hasCanvas = CanvasArtworkPlaybackCache.get(song.id) != null
                    shortsMap[song.id] = SearchShortItem(
                        id = song.id,
                        title = song.title,
                        artist = song.artists.joinToString(", ") { it.name }.ifBlank { "Dezzy" },
                        thumbnailUrl = song.thumbnailUrl,
                        badge = if (hasCanvas) "CANVAS" else "TU TOP",
                        metadata = song.toMediaMetadata(),
                    )
                }
            }
            if (shortsMap.isNotEmpty()) {
                _shortSongs.value = shortsMap.values.toList()
            }

            // ── Artistas en tarjetas: favoritos/historial + artistas en tendencia ──
            val artistMap = linkedMapOf<String, SearchArtistCardData>()
            localArtists
                .filter { it.artist.isYouTubeArtist && !it.thumbnailUrl.isNullOrBlank() }
                .take(6)
                .forEach { a ->
                    val fallback = localSongs.firstOrNull { s -> s.artists.any { it.id == a.id } }?.toMediaMetadata()
                    artistMap[a.id] = SearchArtistCardData(
                        id = a.id,
                        name = a.title,
                        thumbnailUrl = a.thumbnailUrl,
                        badge = if (a.artist.bookmarkedAt != null) "FAVORITO" else "TU TOP",
                        subtitle = if (a.songCount > 0) "${a.songCount} canciones" else "De tu historial",
                        highlighted = a.artist.bookmarkedAt != null,
                        fallbackSong = fallback,
                    )
                }

            fun addRemoteArtist(item: ArtistItem, badge: String, highlighted: Boolean) {
                if (artistMap.containsKey(item.id) || artistMap.size >= 12) return
                artistMap[item.id] = SearchArtistCardData(
                    id = item.id,
                    name = item.title,
                    thumbnailUrl = item.thumbnail,
                    badge = badge,
                    subtitle = item.monthlyListenerCountText ?: item.subscriberCountText ?: "Artista",
                    highlighted = highlighted,
                    playEndpoint = item.playEndpoint ?: item.shuffleEndpoint,
                )
            }

            charts?.sections?.forEach { section ->
                section.items.filterIsInstance<ArtistItem>()
                    .forEach { addRemoteArtist(it, "EN TENDENCIA", highlighted = true) }
            }
            home?.sections?.forEach { section ->
                section.items.filterIsInstance<ArtistItem>()
                    .forEach { addRemoteArtist(it, "DESCUBRE", highlighted = false) }
            }

            if (artistMap.isNotEmpty()) {
                _artistCards.value = artistMap.values.toList()
            }
        }
    }
}
