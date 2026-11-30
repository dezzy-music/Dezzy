/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.playback

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.webkit.CookieManager
import com.dezzy.music.constants.AudioQuality as AppAudioQuality
import com.dezzy.music.innertube.YouTube
import com.dezzy.music.innertube.models.response.PlayerResponse
import com.dezzy.music.playback.potoken.PlaybackPoTokenController
import com.dezzy.music.utils.YTPlayerUtils
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality as ItxAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import com.metrolist.innertubex.models.YouTubeLocale
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Song-only fast stream resolver modeled after BitChord's `InnerTubeXResolver` + `StreamResolver`
 * pipeline. Does NOT handle video-mode playback or `:artistvideo`.
 *
 * - Pre-warms remote player configs, preprocessed EJS cipher solvers (on disk), and BotGuard
 *   PoTokens right after startup so the first song avoids cold QuickJS startup latency.
 * - Walks InnerTubeX's client catalog and probes minted URLs past the 1 MiB auth boundary before
 *   handing them to ExoPlayer, skipping dead/403 clients immediately.
 * - Exposes exact per-URL headers so `mediaOkHttpClient` sends the exact client identity that
 *   minted the googlevideo URL.
 */
object InnerTubeXSongResolver {

    private const val TAG = "InnerTubeXSong"
    private const val PLAYER_CONFIG_URL =
        "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
    private const val WARM_DELAY_MS = 1_500L
    private const val KEPT_PLAYERS = 3
    private const val EXCLUDE_MS = 10 * 60 * 1000L
    private const val MAX_REMEMBERED = 64
    private const val INNERTUBEX_ATTEMPTS = 3
    private const val PROBE_TIMEOUT_SECONDS = 6L
    private const val AUTH_BOUNDARY_BYTES = 1024L * 1024L
    private const val PROBE_READ_BYTES = 16L * 1024L
    private const val DEFAULT_EXPIRES_SECONDS = 6 * 3600

    private val REFUSAL_CODES = setOf(403, 404, 410)

    private class MintedEntry(
        val videoId: String,
        val profileId: String,
        val headers: Map<String, String>,
    )

    private enum class Probe { OK, REFUSED, UNREACHABLE }

    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var playerDir: File? = null
    @Volatile private var initialized = false
    private var warmupJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val minted = ConcurrentHashMap<String, MintedEntry>()
    private val excluded = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    @Volatile private var sharedOkHttpPair: Pair<java.net.Proxy?, OkHttpClient>? = null

    private fun currentOkHttpClient(): OkHttpClient {
        val currentProxy = YouTube.streamProxy
        sharedOkHttpPair?.let { (proxy, client) ->
            if (proxy == currentProxy) return client
        }
        val built = OkHttpClient.Builder()
            .proxy(currentProxy)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 16 })
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .build()
        sharedOkHttpPair = currentProxy to built
        return built
    }

    private fun probeClient(): OkHttpClient =
        currentOkHttpClient().newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

    private val httpClient by lazy {
        HttpClient(OkHttp) {
            engine { preconfigured = currentOkHttpClient() }
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 20_000
            }
            expectSuccess = false
        }
    }

    private val logger = InnerTubeLogger { event ->
        if (event.level == InnerTubeLogLevel.DEBUG) return@InnerTubeLogger
        val details = if (event.details.isEmpty()) {
            ""
        } else {
            event.details.entries.joinToString(prefix = " [", postfix = "]") { "${it.key}=${it.value}" }
        }
        val line = "ITX ${event.tag}: ${event.message}$details"
        if (event.level == InnerTubeLogLevel.INFO) Timber.tag(TAG).d(line) else Timber.tag(TAG).w(line)
    }

    private val repository = object : PlayerConfigRepository {
        override val enabled: Boolean get() = prefs != null
        override val sourceUrl: String = PLAYER_CONFIG_URL
        override val defaultSourceUrl: String = PLAYER_CONFIG_URL
        override var cachedJson: String
            get() = prefs?.getString("json", "").orEmpty()
            set(value) { prefs?.edit()?.putString("json", value)?.apply() }
        override var cachedAtMs: Long
            get() = prefs?.getLong("cached_at_ms", 0L) ?: 0L
            set(value) { prefs?.edit()?.putLong("cached_at_ms", value)?.apply() }
        override var cachedSourceUrl: String
            get() = prefs?.getString("source_url", "").orEmpty()
            set(value) { prefs?.edit()?.putString("source_url", value)?.apply() }
        override var cachedEtag: String
            get() = prefs?.getString("etag", "").orEmpty()
            set(value) { prefs?.edit()?.putString("etag", value)?.apply() }
    }

    private val webViewSupported by lazy {
        runCatching { CookieManager.getInstance() }.isSuccess
    }

    private val tokenProvider = object : TokenProvider {
        override val capabilities: TokenProviderCapabilities
            get() = if (webViewSupported) {
                TokenProviderCapabilities(
                    providers = setOf(PoTokenProviderKind.WEB_BOTGUARD),
                    usesWebView = true,
                )
            } else {
                TokenProviderCapabilities()
            }

        override suspend fun getPoToken(
            videoId: String,
            visitorData: String,
            cookie: String?,
        ): PoTokenResult? {
            val pair = PlaybackPoTokenController.mintPoTokenPair(videoId, visitorData) ?: return null
            return PoTokenResult(
                playerRequestToken = pair.first,
                streamingDataToken = pair.second,
                visitorData = visitorData,
            )
        }
    }

    private val innerTube by lazy { InnerTube(httpClient, logger = logger) }
    private val remoteStore by lazy { RemotePlayerConfigStore(httpClient, repository, logger) }
    private val cipherService by lazy { YouTubeCipherService(httpClient, remoteStore, logger) }
    private val extractor by lazy {
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(httpClient, innerTube, remoteStore, logger),
            cipherService = cipherService,
            innerTube = innerTube,
            tokenProvider = tokenProvider,
            logger = logger,
        )
    }

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        prefs = app.getSharedPreferences("innertubex_player_config", Context.MODE_PRIVATE)
        playerDir = File(app.filesDir, "innertubex_players").apply { mkdirs() }
        scope.launch {
            cipherService.setPreprocessedPlayerCache(::readPlayer, ::writePlayer)
            warm(WARM_DELAY_MS)
        }
    }

    fun onSessionChanged() {
        excluded.clear()
        minted.clear()
        if (initialized) warm(0L)
    }

    fun warm(delayMs: Long = WARM_DELAY_MS) {
        if (!initialized) return
        warmupJob?.cancel()
        warmupJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            val start = SystemClock.elapsedRealtime()
            runCatching {
                syncInnerTubeSession()
                extractor.prewarm()
            }.onFailure {
                if (it is CancellationException) throw it
                Timber.tag(TAG).w("InnerTubeX warm-up failed: ${it.message}")
            }.onSuccess {
                Timber.tag(TAG).d("InnerTubeX warmed in ${SystemClock.elapsedRealtime() - start}ms")
            }
        }
    }

    /** Exact headers required by [url] when minted by InnerTubeX. */
    fun headersFor(url: String): Map<String, String>? = minted[url]?.headers

    /** Marks a mid-playback refusal so the offending profile is skipped for 10m for that song. */
    fun onPlaybackRefused(url: String, responseCode: Int) {
        if (responseCode !in REFUSAL_CODES) return
        if (url.toHttpUrlOrNull()?.host?.endsWith("googlevideo.com") != true) return
        val refused = minted.remove(url) ?: return
        exclude(refused.videoId, refused.profileId)
        scope.launch { runCatching { cipherService.refreshAfterStreamRejection() } }
    }

    /**
     * Resolves a song's audio stream via InnerTubeX and verifies it serves audio bytes before
     * returning. Returns null if InnerTubeX couldn't obtain a playable stream so the legacy
     * client ladder can try.
     */
    suspend fun resolveSongPlayback(
        videoId: String,
        audioQuality: AppAudioQuality,
        isMetered: Boolean,
        avoidCodecs: Set<String>,
        isCancelled: (() -> Boolean)? = null,
    ): YTPlayerUtils.PlaybackData? {
        if (!initialized) return null
        val startMs = SystemClock.elapsedRealtime()
        syncInnerTubeSession()
        val requireM4a = "opus" in avoidCodecs
        val quality = when {
            requireM4a -> ItxAudioQuality.MP4
            audioQuality == AppAudioQuality.LOW -> ItxAudioQuality.LOW
            audioQuality == AppAudioQuality.AUTO && isMetered -> ItxAudioQuality.LOW
            audioQuality == AppAudioQuality.HIGHEST -> ItxAudioQuality.HIGH
            else -> ItxAudioQuality.AUTO
        }

        val skip = mutableSetOf<String>()
        repeat(INNERTUBEX_ATTEMPTS) {
            if (isCancelled?.invoke() == true) throw CancellationException("Playback cancelled")
            val stream = try {
                extractor.extract(
                    videoId = videoId,
                    hints = ContentHints()
                        .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true),
                    excludedClients = excludedFor(videoId) + skip,
                    audioQuality = quality,
                    clientPlaybackNonce = generateClientPlaybackNonce(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w("InnerTubeX extract failed for $videoId: ${e.message}")
                return null
            } ?: return null

            if (stream.sabrBootstrap != null || isLiveUrl(stream.audioUrl)) {
                return null
            }

            if (minted.size >= MAX_REMEMBERED) minted.clear()
            minted[stream.audioUrl] = MintedEntry(videoId, stream.profileId, stream.headers)

            val probeVerdict = probe(stream.audioUrl, stream.headers)
            if (probeVerdict == Probe.OK) {
                val parsed = stream.audioUrl.toHttpUrlOrNull()
                val itag = parsed?.queryParameter("itag")?.toIntOrNull()
                    ?: if (requireM4a) 140 else 251
                val clen = parsed?.queryParameter("clen")?.toLongOrNull() ?: 0L
                val expireSec = parsed?.queryParameter("expire")?.toLongOrNull()?.let { exp ->
                    (exp - System.currentTimeMillis() / 1000L).toInt().coerceAtLeast(120)
                } ?: DEFAULT_EXPIRES_SECONDS
                val baseMime = stream.mimeType?.takeIf { it.isNotBlank() }
                    ?: if (requireM4a) "audio/mp4" else "audio/webm"
                val codecs = stream.codecs?.takeIf { it.isNotBlank() }
                    ?: if ("mp4" in baseMime) "mp4a.40.2" else "opus"
                val fullMime = if ("codecs=" in baseMime) baseMime else "$baseMime; codecs=\"$codecs\""
                val format = PlayerResponse.StreamingData.Format(
                    itag = itag,
                    url = stream.audioUrl,
                    mimeType = fullMime,
                    bitrate = stream.bitrate ?: 128_000,
                    width = null,
                    height = null,
                    contentLength = clen.takeIf { it > 0L },
                    quality = if (isMetered) "tiny" else "medium",
                    fps = null,
                    qualityLabel = null,
                    averageBitrate = stream.bitrate,
                    audioQuality = if (isMetered) "AUDIO_QUALITY_LOW" else "AUDIO_QUALITY_MEDIUM",
                    approxDurationMs = null,
                    audioSampleRate = 48_000,
                    audioChannels = 2,
                    loudnessDb = stream.loudnessDb,
                    lastModified = null,
                    signatureCipher = null,
                    cipher = null,
                )
                val audioConfig = stream.loudnessDb?.let {
                    PlayerResponse.PlayerConfig.AudioConfig(loudnessDb = it, perceptualLoudnessDb = it)
                }
                Timber.tag(TAG).d(
                    "Resolved $videoId via ${stream.profileId} (${stream.clientName}) @ ${(stream.bitrate ?: 0) / 1000}kbps in ${SystemClock.elapsedRealtime() - startMs}ms"
                )
                return YTPlayerUtils.PlaybackData(
                    audioConfig = audioConfig,
                    videoDetails = null,
                    playbackTracking = null,
                    format = format,
                    streamUrl = stream.audioUrl,
                    streamExpiresInSeconds = expireSec,
                )
            }

            Timber.tag(TAG).w("Probe $probeVerdict for $videoId via ${stream.profileId}")
            minted.remove(stream.audioUrl)
            skip += stream.profileId
            exclude(videoId, stream.profileId)
        }
        return null
    }

    private fun probe(url: String, headers: Map<String, String>): Probe {
        val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
        val start = if (length != null && length > AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) {
            AUTH_BOUNDARY_BYTES
        } else {
            0L
        }
        val window = ChunkedDataSource.rangeBytesFor(url)
        val range = when {
            window != Long.MAX_VALUE -> "bytes=$start-${minOf(start + window, length ?: Long.MAX_VALUE) - 1}"
            length != null -> "bytes=$start-${length - 1}"
            else -> "bytes=$start-"
        }
        val builder = Request.Builder().url(url).header("Range", range)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return try {
            probeClient().newCall(builder.build()).execute().use { response ->
                val contentType = response.header("Content-Type")
                when {
                    response.code in REFUSAL_CODES -> Probe.REFUSED
                    response.code !in 200..299 && response.code != 416 -> Probe.UNREACHABLE
                    contentType?.startsWith("audio/") != true -> Probe.REFUSED
                    response.body.source().request(PROBE_READ_BYTES) != true -> Probe.UNREACHABLE
                    else -> Probe.OK
                }
            }
        } catch (_: Exception) {
            Probe.UNREACHABLE
        }
    }

    private suspend fun syncInnerTubeSession() {
        innerTube.cookie = YouTube.cookie
        val existingVisitor = YouTube.visitorData?.takeIf { it.isNotBlank() && it != "null" }
        val visitor = existingVisitor ?: YouTube.visitorData().getOrNull()?.also {
            YouTube.visitorData = it
        }
        if (!visitor.isNullOrBlank()) {
            innerTube.visitorData = visitor
        }
        val appLocale = YouTube.locale
        innerTube.locale = YouTubeLocale(gl = appLocale.gl, hl = appLocale.hl)
    }

    private fun isLiveUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.encodedPath.contains("/hls_playlist") || parsed.queryParameter("live") == "1"
    }

    private fun exclude(videoId: String, profileId: String) {
        excluded.getOrPut(videoId) { ConcurrentHashMap() }[profileId] =
            SystemClock.elapsedRealtime() + EXCLUDE_MS
    }

    private fun excludedFor(videoId: String): Set<String> {
        val entries = excluded[videoId] ?: return emptySet()
        val now = SystemClock.elapsedRealtime()
        entries.entries.removeAll { it.value <= now }
        return entries.keys.toSet()
    }

    private fun readPlayer(key: String): String? =
        playerDir?.let { File(it, key) }?.takeIf { it.isFile }?.readText()

    private fun writePlayer(key: String, value: String?) {
        val dir = playerDir ?: return
        val file = File(dir, key)
        if (value == null) {
            file.delete()
            return
        }
        val tmp = File(dir, "$key.tmp")
        tmp.writeText(value)
        tmp.renameTo(file)
        dir.listFiles()?.filter { !it.name.endsWith(".tmp") }?.sortedByDescending { it.lastModified() }
            ?.drop(KEPT_PLAYERS)?.forEach { it.delete() }
    }
}
