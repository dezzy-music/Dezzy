/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.platforms

import android.content.Context
import com.dezzy.music.db.MusicDatabase
import com.dezzy.music.db.entities.PlaylistEntity
import com.dezzy.music.db.entities.PlaylistSongMap
import com.dezzy.music.spotify.SpotifyYouTubeMapper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Motor unificado de importación y sincronización automática de bibliotecas para
 * Deezer, SoundCloud, Apple Music y Tidal (paridad exacta con SpotifyLibrarySync):
 *
 * - Respeta la bifurcación de Me gusta (`likedAsPlaylistOnly`):
 *   - true (por defecto): crea la playlist dedicada sin mezclar con Me gusta globales.
 *   - false: además de la playlist, marca cada pista como Me gusta global en la app.
 * - Respeta playlists eliminadas localmente y no duplica playlists existentes.
 * - Permite elegir exactamente qué playlists/favoritos importar desde ajustes.
 */
@Singleton
class ExternalLibrarySync @Inject constructor(
    private val database: MusicDatabase,
    private val sessionStore: ExternalPlatformSessionStore,
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val started = AtomicBoolean(false)
    private val prefs by lazy { context.getSharedPreferences("external_library_sync", Context.MODE_PRIVATE) }

    private val _syncingPlatform = MutableStateFlow<ExternalPlatform?>(null)
    val syncingPlatform: StateFlow<ExternalPlatform?> = _syncingPlatform.asStateFlow()

    private val _syncProgress = MutableStateFlow(0 to 0)
    val syncProgress: StateFlow<Pair<Int, Int>> = _syncProgress.asStateFlow()

    private val clients: Map<ExternalPlatform, ExternalPlatformClient> = mapOf(
        ExternalPlatform.DEEZER to DeezerPlatformClient,
        ExternalPlatform.SOUNDCLOUD to SoundCloudPlatformClient,
        ExternalPlatform.APPLE_MUSIC to AppleMusicPlatformClient,
        ExternalPlatform.TIDAL to TidalPlatformClient,
    )

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            sessionStore.reloadFromDisk()
            val accounts = sessionStore.accounts.value
            for ((platform, state) in accounts) {
                if (state.connected && state.enabled && state.autoSync) {
                    syncPlatformInternal(platform, force = false)
                }
            }
        }
    }

    fun requestSync(platform: ExternalPlatform, forceLikesOnly: Boolean = false) {
        scope.launch { syncPlatformInternal(platform, force = true, likesOnly = forceLikesOnly) }
    }

    suspend fun requestSyncAll() {
        val accounts = sessionStore.accounts.value
        for ((platform, state) in accounts) {
            if (state.connected && state.enabled) {
                syncPlatformInternal(platform, force = true)
            }
        }
    }

    suspend fun fetchSnapshotPreview(platform: ExternalPlatform): Result<RemoteLibrarySnapshot> {
        val client = clients[platform] ?: return Result.failure(IllegalArgumentException("Plataforma no soportada"))
        val creds = sessionStore.getDecryptedCredentials(platform)
            ?: return Result.failure(IllegalStateException("Inicia sesión primero en ${platform.displayName}"))
        return client.fetchLibrary(creds)
    }

    suspend fun importSelectedSnapshot(
        platform: ExternalPlatform,
        snapshot: RemoteLibrarySnapshot,
        selectedPlaylistIds: Set<String>,
        includeLiked: Boolean,
        likedAsPlaylistOnly: Boolean,
    ): Result<Int> = runCatching {
        mutex.withLock {
            _syncingPlatform.value = platform
            _syncProgress.value = 0 to 0
            try {
                val filteredSnapshot = snapshot.copy(
                    likedTracks = if (includeLiked) snapshot.likedTracks else emptyList(),
                    playlists = snapshot.playlists.filter { it.id in selectedPlaylistIds },
                )
                val stats = importSnapshot(
                    platform = platform,
                    snapshot = filteredSnapshot,
                    includeLikesInLibrary = includeLiked,
                    likedAsPlaylistOnly = likedAsPlaylistOnly,
                    bypassRemovedFlags = true,
                )
                prefs.edit().putLong(KEY_LAST_SYNC + platform.id, System.currentTimeMillis()).apply()
                val summary = "${stats.playlistsUpdated} playlists • ${stats.tracksMatched} canciones"
                sessionStore.updateSyncResult(
                    platform = platform,
                    username = snapshot.username,
                    avatarUrl = snapshot.avatarUrl,
                    summary = summary,
                )
                stats.tracksMatched
            } finally {
                _syncingPlatform.value = null
                _syncProgress.value = 0 to 0
            }
        }
    }

    private suspend fun syncPlatformInternal(
        platform: ExternalPlatform,
        force: Boolean,
        likesOnly: Boolean = false,
    ) {
        val lastRunKey = KEY_LAST_SYNC + platform.id
        if (!force && System.currentTimeMillis() - prefs.getLong(lastRunKey, 0L) < MIN_INTERVAL_MS) return

        val state = sessionStore.accounts.value[platform]
        if (state == null || !state.connected || !state.enabled) return

        val client = clients[platform] ?: return
        val creds = sessionStore.getDecryptedCredentials(platform) ?: return

        mutex.withLock {
            _syncingPlatform.value = platform
            _syncProgress.value = 0 to 0
            try {
                val snapshot = client.fetchLibrary(creds).getOrThrow()
                val effSnapshot = if (likesOnly) snapshot.copy(playlists = emptyList()) else snapshot
                val stats = importSnapshot(
                    platform = platform,
                    snapshot = effSnapshot,
                    includeLikesInLibrary = state.syncLikes || likesOnly,
                    likedAsPlaylistOnly = state.likedAsPlaylistOnly,
                    bypassRemovedFlags = false,
                )
                prefs.edit().putLong(lastRunKey, System.currentTimeMillis()).apply()
                val summary = "${stats.playlistsUpdated} playlists • ${stats.tracksMatched} canciones"
                sessionStore.updateSyncResult(
                    platform = platform,
                    username = snapshot.username,
                    avatarUrl = snapshot.avatarUrl,
                    summary = summary,
                )
                Timber.d("ExternalLibrarySync[${platform.id}]: $summary")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "ExternalLibrarySync[${platform.id}] falló")
                sessionStore.updateSyncResult(
                    platform = platform,
                    username = null,
                    avatarUrl = null,
                    summary = "Error al sincronizar: ${e.message?.take(60) ?: "red"}",
                )
            } finally {
                _syncingPlatform.value = null
                _syncProgress.value = 0 to 0
            }
        }
    }

    private data class ImportStats(val playlistsUpdated: Int, val tracksMatched: Int)

    private suspend fun importSnapshot(
        platform: ExternalPlatform,
        snapshot: RemoteLibrarySnapshot,
        includeLikesInLibrary: Boolean,
        likedAsPlaylistOnly: Boolean,
        bypassRemovedFlags: Boolean,
    ): ImportStats = withContext(Dispatchers.IO) {
        val mapper = SpotifyYouTubeMapper(database, context)
        val localByName = runCatching {
            database.playlistsByNameAsc().first().associateBy { it.playlist.name }
        }.getOrDefault(emptyMap())

        val totalTracksCount = snapshot.playlists.sumOf { it.tracks.size } +
            if (includeLikesInLibrary) snapshot.likedTracks.size else 0
        var processedSoFar = 0
        _syncProgress.value = 0 to totalTracksCount

        var totalMatched = 0
        var updatedPlaylists = 0

        for (pl in snapshot.playlists) {
            val remoteKey = "${KEY_PLAYLIST}${platform.id}_${pl.id}"
            if (!bypassRemovedFlags && prefs.getBoolean(KEY_REMOVED + remoteKey, false)) {
                processedSoFar += pl.tracks.size
                _syncProgress.value = processedSoFar to totalTracksCount
                continue
            }
            if (bypassRemovedFlags) {
                prefs.edit().remove(KEY_REMOVED + remoteKey).apply()
            }
            val songIds = resolveTracks(platform, pl.tracks, mapper) {
                processedSoFar++
                _syncProgress.value = processedSoFar to totalTracksCount
            }
            if (songIds.isEmpty()) continue
            totalMatched += songIds.size
            if (writePlaylist(
                    remoteKey = remoteKey,
                    name = pl.name,
                    thumbnailUrl = pl.thumbnailUrl,
                    songIds = songIds,
                    localByName = localByName,
                )
            ) {
                updatedPlaylists++
            }
            delay(100)
        }

        if (includeLikesInLibrary && snapshot.likedTracks.isNotEmpty()) {
            val likedKey = "${KEY_PLAYLIST}${platform.id}_liked"
            val likedIds = resolveTracks(platform, snapshot.likedTracks, mapper) {
                processedSoFar++
                _syncProgress.value = processedSoFar to totalTracksCount
            }
            totalMatched += likedIds.size

            // Bifurcación exacta a Spotify:
            // Si likedAsPlaylistOnly == false, también los marca en los Me gusta globales de la app.
            if (!likedAsPlaylistOnly) {
                val baseNow = LocalDateTime.now()
                likedIds.forEachIndexed { idx, songId ->
                    runCatching { database.setLiked(songId, true, baseNow.minusSeconds(idx * 5L)) }
                }
            }

            if (likedIds.isNotEmpty() && (bypassRemovedFlags || !prefs.getBoolean(KEY_REMOVED + likedKey, false))) {
                if (bypassRemovedFlags) {
                    prefs.edit().remove(KEY_REMOVED + likedKey).apply()
                }
                if (writePlaylist(
                        remoteKey = likedKey,
                        name = "Me gusta de ${platform.displayName}",
                        thumbnailUrl = null,
                        songIds = likedIds,
                        localByName = localByName,
                    )
                ) {
                    updatedPlaylists++
                }
            }
        }

        ImportStats(playlistsUpdated = updatedPlaylists, tracksMatched = totalMatched)
    }

    private suspend fun resolveTracks(
        platform: ExternalPlatform,
        tracks: List<RemoteTrack>,
        mapper: SpotifyYouTubeMapper,
        onStep: () -> Unit,
    ): List<String> {
        val ids = LinkedHashSet<String>()
        for (track in tracks) {
            runCatching {
                val metadata = mapper.mapExternalTrack(
                    platformPrefix = platform.id,
                    remoteId = track.remoteId,
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs,
                    thumbnailUrl = track.thumbnailUrl,
                    albumTitle = track.albumTitle,
                    explicit = track.explicit,
                    isrc = track.isrc,
                ) ?: return@runCatching
                val now = LocalDateTime.now()
                database.insert(metadata) { it.copy(inLibrary = it.inLibrary ?: now) }
                database.inLibrary(metadata.id, now)
                ids += metadata.id
            }.onFailure { e ->
                if (e is CancellationException) throw e
                Timber.w(e, "ExternalLibrarySync[${platform.id}]: omitida '${track.title}'")
            }
            onStep()
        }
        return ids.toList()
    }

    private suspend fun writePlaylist(
        remoteKey: String,
        name: String,
        thumbnailUrl: String?,
        songIds: List<String>,
        localByName: Map<String, com.dezzy.music.db.entities.Playlist>,
    ): Boolean {
        val linkedId = prefs.getString(remoteKey, null)
        var entity: PlaylistEntity? = null
        if (linkedId != null) {
            entity = database.getPlaylistById(linkedId)?.playlist
            if (entity == null) {
                prefs.edit().putBoolean(KEY_REMOVED + remoteKey, true).apply()
                return false
            }
        }
        if (entity == null) {
            val adopted = localByName[name]?.playlist
            entity = adopted ?: PlaylistEntity(
                name = name,
                browseId = "ext:$remoteKey",
                thumbnailUrl = thumbnailUrl,
                isEditable = true,
            ).also { database.insert(it) }
            prefs.edit().putString(remoteKey, entity.id).apply()
        }

        val currentSongs = database.playlistSongs(entity.id).first()
            .sortedBy { it.map.position }
            .map { it.song.id }
        if (currentSongs == songIds) return false

        database.clearPlaylist(entity.id)
        songIds.forEachIndexed { pos, songId ->
            database.insert(PlaylistSongMap(playlistId = entity.id, songId = songId, position = pos))
        }
        return true
    }

    companion object {
        private const val KEY_LAST_SYNC = "last_sync_"
        private const val KEY_PLAYLIST = "pl_"
        private const val KEY_REMOVED = "removed_"
        private const val MIN_INTERVAL_MS = 30 * 60 * 1000L
    }
}
