/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */


package com.dezzy.music.ui.screens.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.dezzy.music.ui.component.glass.DezzyIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dezzy.music.innertube.YouTube.SearchFilter.Companion.FILTER_ALBUM
import com.dezzy.music.innertube.YouTube.SearchFilter.Companion.FILTER_ARTIST
import com.dezzy.music.innertube.YouTube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import com.dezzy.music.innertube.YouTube.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import com.dezzy.music.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import com.dezzy.music.innertube.YouTube.SearchFilter.Companion.FILTER_VIDEO
import com.dezzy.music.innertube.models.AlbumItem
import com.dezzy.music.innertube.models.ArtistItem
import com.dezzy.music.innertube.models.PlaylistItem
import com.dezzy.music.innertube.models.SongItem
import com.dezzy.music.innertube.models.WatchEndpoint
import com.dezzy.music.innertube.models.YTItem
import com.dezzy.music.LocalPlayerAwareWindowInsets
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.constants.AppBarHeight
import com.dezzy.music.constants.SearchFilterHeight
import com.dezzy.music.extensions.togglePlayPause
import com.dezzy.music.models.toMediaMetadata
import com.dezzy.music.playback.queues.YouTubeQueue
import com.dezzy.music.ui.component.ChipsRow
import com.dezzy.music.ui.component.EmptyPlaceholder
import com.dezzy.music.ui.component.LocalMenuState
import com.dezzy.music.ui.component.YouTubeListItem
import com.dezzy.music.ui.component.shimmer.ListItemPlaceHolder
import com.dezzy.music.ui.component.shimmer.ShimmerHost
import com.dezzy.music.ui.menu.YouTubeAlbumMenu
import com.dezzy.music.ui.menu.YouTubeArtistMenu
import com.dezzy.music.ui.menu.YouTubePlaylistMenu
import com.dezzy.music.ui.menu.YouTubeSongMenu
import com.dezzy.music.innertube.pages.SearchSummary
import com.dezzy.music.viewmodels.OnlineSearchViewModel
import com.dezzy.music.ui.component.SpotifyTrackRow
import com.dezzy.music.ui.component.rememberSpotifyTrackPlayer
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import kotlin.text.get

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnlineSearchResult(
    navController: NavController,
    viewModel: OnlineSearchViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()

    val searchFilter by viewModel.filter.collectAsState()
    val spotifyPlayer = rememberSpotifyTrackPlayer()
    val searchSummary = viewModel.summaryPage
    val itemsPage by remember(searchFilter) {
        derivedStateOf {
            searchFilter?.value?.let {
                viewModel.viewStateMap[it]
            }
        }
    }
    val allModeSections =
        buildList<SearchSummary> {
            searchSummary?.summaries?.firstOrNull()?.takeIf { it.items.isNotEmpty() }?.let(::add)

            listOf(
                FILTER_SONG to stringResource(R.string.filter_songs),
                FILTER_VIDEO to stringResource(R.string.filter_videos),
                FILTER_ALBUM to stringResource(R.string.filter_albums),
                FILTER_ARTIST to stringResource(R.string.filter_artists),
                FILTER_COMMUNITY_PLAYLIST to stringResource(R.string.filter_community_playlists),
                FILTER_FEATURED_PLAYLIST to stringResource(R.string.filter_featured_playlists),
            ).forEach { (sectionFilter, sectionTitle) ->
                viewModel.viewStateMap[sectionFilter.value]
                    ?.items
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { items ->
                        add(SearchSummary(title = sectionTitle, items = items))
                    }
            }
        }
    val isAllModeLoaded =
        searchSummary != null ||
                listOf(
                    FILTER_SONG,
                    FILTER_VIDEO,
                    FILTER_ALBUM,
                    FILTER_ARTIST,
                    FILTER_COMMUNITY_PLAYLIST,
                    FILTER_FEATURED_PLAYLIST,
                ).all { viewModel.viewStateMap.containsKey(it.value) }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (!shouldLoadMore) return@collect
            viewModel.loadMore()
        }
    }

    val showItemMenu: (YTItem) -> Unit = { item ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            when (item) {
                is SongItem ->
                    YouTubeSongMenu(
                        song = item,
                        navController = navController,
                        onDismiss = menuState::dismiss,
                    )

                is AlbumItem ->
                    YouTubeAlbumMenu(
                        albumItem = item,
                        navController = navController,
                        onDismiss = menuState::dismiss,
                    )

                is ArtistItem ->
                    YouTubeArtistMenu(
                        artist = item,
                        onDismiss = menuState::dismiss,
                    )

                is PlaylistItem ->
                    YouTubePlaylistMenu(
                        playlist = item,
                        coroutineScope = coroutineScope,
                        onDismiss = menuState::dismiss,
                    )
            }
        }
    }

    val openItem: (YTItem) -> Unit = { item ->
        when (item) {
            is SongItem -> {
                if (item.id == mediaMetadata?.id) {
                    playerConnection.player.togglePlayPause()
                } else {
                    playerConnection.playQueue(
                        YouTubeQueue(
                            WatchEndpoint(videoId = item.id),
                            item.toMediaMetadata()
                        )
                    )
                }
            }

            is AlbumItem -> navController.navigate("album/${item.id}")
            is ArtistItem -> navController.navigate("artist/${item.id}")
            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
        }
    }

    // Acciones de la tarjeta «Mejor resultado».
    fun playActionFor(item: YTItem): (() -> Unit)? = when (item) {
        is SongItem -> ({ openItem(item) })
        is AlbumItem -> ({ playerConnection.playQueue(YouTubeQueue(WatchEndpoint(playlistId = item.playlistId))) })
        is ArtistItem -> (item.playEndpoint ?: item.shuffleEndpoint)?.let { endpoint -> { playerConnection.playQueue(YouTubeQueue(endpoint)) } }
        is PlaylistItem -> item.playEndpoint?.let { endpoint -> { playerConnection.playQueue(YouTubeQueue(endpoint)) } }
    }

    fun shuffleActionFor(item: YTItem): (() -> Unit)? = when (item) {
        is ArtistItem -> item.shuffleEndpoint
        is PlaylistItem -> item.shuffleEndpoint
        else -> null
    }?.let { endpoint -> { playerConnection.playQueue(YouTubeQueue(endpoint)) } }

    val hasTopResultSection = searchSummary?.summaries?.firstOrNull()?.items?.isNotEmpty() == true

    val ytItemContent: @Composable LazyItemScope.(YTItem) -> Unit = { item: YTItem ->
        val longClick = { showItemMenu(item) }
        YouTubeListItem(
            item = item,
            isActive =
                when (item) {
                    is SongItem -> mediaMetadata?.id == item.id
                    is AlbumItem -> mediaMetadata?.album?.id == item.id
                    else -> false
                },
            isPlaying = isPlaying,
            trailingContent = {
                IconButton(
                    onClick = longClick,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.more_vert),
                        contentDescription = null,
                    )
                }
            },
            modifier =
                Modifier
                    .combinedClickable(
                        onClick = { openItem(item) },
                        onLongClick = longClick,
                    )
                    .animateItem(),
        )
    }

    LazyColumn(
        state = lazyListState,
        contentPadding =
            LocalPlayerAwareWindowInsets.current
                .add(WindowInsets(top = SearchFilterHeight + 8.dp))
                .asPaddingValues(),
    ) {
        if (searchFilter == null) {
            // Resultados de Spotify (Ajustes > Spotify > Usar para búsquedas).
            if (viewModel.spotifyTracks.isNotEmpty()) {
                item(key = "spotify_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF1DB954))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Spotify",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                items(
                    items = viewModel.spotifyTracks,
                    key = { "spotify/${it.id}" },
                ) { track ->
                    SpotifyTrackRow(track = track, player = spotifyPlayer)
                }
                item(key = "spotify_divider") {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                }
            }

            allModeSections.forEachIndexed { index, summary ->
                val topItem = if (index == 0 && hasTopResultSection) summary.items.first() else null

                item(key = "section_header_${summary.title}_$index") {
                    SearchResultSectionHeader(title = summary.title)
                }

                if (topItem != null) {
                    item(key = "top_result_${topItem.id}") {
                        SearchTopResultCard(
                            item = topItem,
                            onOpen = { openItem(topItem) },
                            onPlay = playActionFor(topItem),
                            onShuffle = shuffleActionFor(topItem),
                            onMenu = { showItemMenu(topItem) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                itemsIndexed(
                    items = if (topItem != null) summary.items.drop(1) else summary.items,
                    key = { itemIndex, item -> "${summary.title}/${item.id}/$itemIndex" },
                ) { _, item ->
                    ytItemContent(item)
                }

                item(key = "section_spacer_${summary.title}_$index") {
                    Spacer(Modifier.height(4.dp))
                }
            }

            if (allModeSections.isEmpty() && isAllModeLoaded) {
                item {
                    EmptyPlaceholder(
                        icon = R.drawable.search,
                        text = stringResource(R.string.no_results_found),
                    )
                }
            }
        } else {
            items(
                items = itemsPage?.items.orEmpty().distinctBy { it.id },
                key = { "filtered_${it.id}" },
                itemContent = ytItemContent,
            )

            if (itemsPage?.continuation != null) {
                item(key = "loading") {
                    ShimmerHost {
                        repeat(3) {
                            ListItemPlaceHolder()
                        }
                    }
                }
            }

            if (itemsPage?.items?.isEmpty() == true) {
                item {
                    EmptyPlaceholder(
                        icon = R.drawable.search,
                        text = stringResource(R.string.no_results_found),
                    )
                }
            }
        }

        if (searchFilter == null && allModeSections.isEmpty() && !isAllModeLoaded || searchFilter != null && itemsPage == null) {
            item {
                ShimmerHost {
                    repeat(8) {
                        ListItemPlaceHolder()
                    }
                }
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 1.dp,
        modifier = Modifier
            .windowInsetsPadding(
                WindowInsets.systemBars.only(WindowInsetsSides.Top)
                    .add(WindowInsets(top = AppBarHeight))
            )
            .fillMaxWidth()
    ) {
        ChipsRow(
            chips =
                listOf(
                    null to stringResource(R.string.filter_all),
                    FILTER_SONG to stringResource(R.string.filter_songs),
                    FILTER_VIDEO to stringResource(R.string.filter_videos),
                    FILTER_ALBUM to stringResource(R.string.filter_albums),
                    FILTER_ARTIST to stringResource(R.string.filter_artists),
                    FILTER_COMMUNITY_PLAYLIST to stringResource(R.string.filter_community_playlists),
                    FILTER_FEATURED_PLAYLIST to stringResource(R.string.filter_featured_playlists),
                ),
            currentValue = searchFilter,
            onValueUpdate = {
                if (viewModel.filter.value != it) {
                    viewModel.filter.value = it
                }
                coroutineScope.launch {
                    lazyListState.animateScrollToItem(0)
                }
            },
            icons = mapOf(
                null to R.drawable.search,
                FILTER_SONG to R.drawable.music_note,
                FILTER_VIDEO to R.drawable.slow_motion_video,
                FILTER_ALBUM to R.drawable.album,
                FILTER_ARTIST to R.drawable.person,
                FILTER_COMMUNITY_PLAYLIST to R.drawable.queue_music,
                FILTER_FEATURED_PLAYLIST to R.drawable.playlist_play,
            ),
        )
    }
}