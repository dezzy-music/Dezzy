/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.platforms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PlatformImportPickerState {
    data object Closed : PlatformImportPickerState
    data object Loading : PlatformImportPickerState
    data class Selecting(
        val snapshot: RemoteLibrarySnapshot,
        val selectedPlaylistIds: Set<String>,
        val includeLiked: Boolean,
    ) : PlatformImportPickerState
    data class Error(val message: String) : PlatformImportPickerState
}

@HiltViewModel
class ExternalPlatformViewModel @Inject constructor(
    val sessionStore: ExternalPlatformSessionStore,
    val librarySync: ExternalLibrarySync,
) : ViewModel() {
    val accounts: StateFlow<Map<ExternalPlatform, ExternalAccountState>> = sessionStore.accounts
    val syncingPlatform: StateFlow<ExternalPlatform?> = librarySync.syncingPlatform
    val syncProgress: StateFlow<Pair<Int, Int>> = librarySync.syncProgress

    private val _pickerState = MutableStateFlow<PlatformImportPickerState>(PlatformImportPickerState.Closed)
    val pickerState: StateFlow<PlatformImportPickerState> = _pickerState.asStateFlow()

    fun setEnabled(platform: ExternalPlatform, enabled: Boolean) {
        viewModelScope.launch { sessionStore.setEnabled(platform, enabled) }
    }

    fun setUseForSearch(platform: ExternalPlatform, enabled: Boolean) {
        viewModelScope.launch { sessionStore.setUseForSearch(platform, enabled) }
    }

    fun setAutoSync(platform: ExternalPlatform, enabled: Boolean) {
        viewModelScope.launch { sessionStore.setAutoSync(platform, enabled) }
    }

    fun setSyncLikes(platform: ExternalPlatform, enabled: Boolean) {
        viewModelScope.launch {
            sessionStore.setSyncLikes(platform, enabled)
            if (enabled) librarySync.requestSync(platform, forceLikesOnly = true)
        }
    }

    fun setLikedAsPlaylistOnly(platform: ExternalPlatform, playlistOnly: Boolean) {
        viewModelScope.launch { sessionStore.setLikedAsPlaylistOnly(platform, playlistOnly) }
    }

    fun syncNow(platform: ExternalPlatform) {
        librarySync.requestSync(platform)
    }

    fun openPlaylistPicker(platform: ExternalPlatform) {
        _pickerState.value = PlatformImportPickerState.Loading
        viewModelScope.launch {
            librarySync.fetchSnapshotPreview(platform)
                .onSuccess { snapshot ->
                    _pickerState.value = PlatformImportPickerState.Selecting(
                        snapshot = snapshot,
                        selectedPlaylistIds = snapshot.playlists.mapTo(LinkedHashSet()) { it.id },
                        includeLiked = snapshot.likedTracks.isNotEmpty(),
                    )
                }
                .onFailure { err ->
                    _pickerState.value = PlatformImportPickerState.Error(
                        err.message ?: "No se pudieron cargar tus playlists de ${platform.displayName}",
                    )
                }
        }
    }

    fun togglePickerLiked(include: Boolean) {
        val cur = _pickerState.value as? PlatformImportPickerState.Selecting ?: return
        _pickerState.value = cur.copy(includeLiked = include)
    }

    fun togglePickerPlaylist(id: String) {
        val cur = _pickerState.value as? PlatformImportPickerState.Selecting ?: return
        val next = cur.selectedPlaylistIds.toMutableSet()
        if (!next.add(id)) next.remove(id)
        _pickerState.value = cur.copy(selectedPlaylistIds = next)
    }

    fun selectAllPicker(all: Boolean) {
        val cur = _pickerState.value as? PlatformImportPickerState.Selecting ?: return
        _pickerState.value = if (all) {
            cur.copy(
                selectedPlaylistIds = cur.snapshot.playlists.mapTo(LinkedHashSet()) { it.id },
                includeLiked = cur.snapshot.likedTracks.isNotEmpty(),
            )
        } else {
            cur.copy(selectedPlaylistIds = emptySet(), includeLiked = false)
        }
    }

    fun startSelectedImport(platform: ExternalPlatform, likedAsPlaylistOnly: Boolean) {
        val cur = _pickerState.value as? PlatformImportPickerState.Selecting ?: return
        _pickerState.value = PlatformImportPickerState.Closed
        viewModelScope.launch {
            librarySync.importSelectedSnapshot(
                platform = platform,
                snapshot = cur.snapshot,
                selectedPlaylistIds = cur.selectedPlaylistIds,
                includeLiked = cur.includeLiked,
                likedAsPlaylistOnly = likedAsPlaylistOnly,
            )
        }
    }

    fun closePicker() {
        _pickerState.value = PlatformImportPickerState.Closed
    }

    fun logout(platform: ExternalPlatform) {
        viewModelScope.launch { sessionStore.logout(platform) }
    }
}
