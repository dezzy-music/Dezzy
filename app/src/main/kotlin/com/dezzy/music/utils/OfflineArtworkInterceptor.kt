package com.dezzy.music.utils

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import coil3.imageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Dimension
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import java.io.File

/**
 * Universal Offline Artwork Interceptor & Anti-Gray Image Resolver.
 *
 * 1. Checks validated local persistent cache (`filesDir/artwork/$hash.jpg`) before network,
 *    automatically evicting corrupted/truncated entries and falling back to network.
 * 2. On network success: persists original encoded bytes from Coil's disk cache (or safely
 *    converts software/hardware bitmaps to JPEG) atomically with per-hash locking.
 * 3. On network failure or offline mode: falls back to base URL hash or video ID artwork.
 * 4. Intercepts YouTube 120x90 gray error placeholders and transparently redirects to hq/mq/default.
 */
class OfflineArtworkInterceptor(private val context: Context) : Interceptor {

    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val data = request.data

        val rawUrl = when (data) {
            is String -> data
            is Uri -> data.toString()
            is HttpUrl -> data.toString()
            else -> null
        }

        // 0. Las miniaturas de YouTube Music suelen venir a 60-226 px. Se piden al
        // tamaño en que se van a pintar (mínimo 544 px) para que no se vean borrosas.
        val requestedMaxPx = chain.size.let { maxOf(it.width.px(), it.height.px()) }
        val wantedPx = requestedMaxPx.coerceIn(MIN_ARTWORK_PX, MAX_ARTWORK_PX)
        val urlString = rawUrl?.let { upgradeGoogleArtwork(it, wantedPx) }
        val upgradedRequest = if (urlString != null && urlString != rawUrl) {
            request.newBuilder().data(urlString).build()
        } else {
            request
        }

        // 1. Fast-path: portada guardada en disco (validada y atómica). Si falla la lectura
        // o decodificación (archivo corrupto heredado), se invalida y se descarga de red.
        var smallLocal: File? = null
        if (urlString != null && urlString.startsWith("http")) {
            val hash = urlString.toArtworkHash()
            val minRequiredPx = minOf(wantedPx, GOOD_ENOUGH_PX)
            val cachedFile = OfflineArtworkCache.getValidFile(context, hash, minRequiredPx)
            if (cachedFile != null) {
                val diskPx = OfflineArtworkCache.cachedSizePx(cachedFile)
                GlobalLog.artwork(
                    GlobalLog.LEVEL_DEBUG,
                    "ArtworkLoader",
                    "Disk cache hit (${diskPx}px) -> ${GlobalLog.summarizeUrl(urlString)}",
                )
                val localRequest = chain.request.newBuilder()
                    .data(cachedFile)
                    .build()
                val localResult = chain.withRequest(localRequest).proceed()
                if (localResult is SuccessResult &&
                    !ImagePayloadValidator.isGrayPlaceholder(localResult.image.width, localResult.image.height)
                ) {
                    return localResult
                }
                GlobalLog.artwork(
                    GlobalLog.LEVEL_WARN,
                    "ArtworkLoader",
                    "Evicting unreadable cached artwork for ${GlobalLog.summarizeUrl(urlString)}",
                )
                OfflineArtworkCache.invalidate(context, hash)
            } else {
                smallLocal = OfflineArtworkCache.getValidFile(context, hash, 1)
            }
        }

        // 2. Proceed with normal pipeline (memory cache, disk cache, network)
        var result = chain.withRequest(upgradedRequest).proceed()
        if (result is ErrorResult && rawUrl != null && urlString != null && urlString != rawUrl) {
            val rawResult = chain.withRequest(request).proceed()
            if (rawResult is SuccessResult) {
                result = rawResult
            }
        }
        if (result is ErrorResult) {
            GlobalLog.artwork(
                GlobalLog.LEVEL_WARN,
                "ArtworkLoader",
                "Network/decode error for ${GlobalLog.summarizeUrl(urlString)}: ${result.throwable::class.java.simpleName}: ${result.throwable.message}",
            )
            if (smallLocal != null && smallLocal.exists()) {
                GlobalLog.artwork(
                    GlobalLog.LEVEL_INFO,
                    "ArtworkLoader",
                    "Using cached small fallback for ${GlobalLog.summarizeUrl(urlString)}",
                )
                val fallbackRes = chain.withRequest(chain.request.newBuilder().data(smallLocal).build()).proceed()
                if (fallbackRes is SuccessResult) return fallbackRes
                urlString?.let { OfflineArtworkCache.invalidate(context, it.toArtworkHash()) }
            }
        }

        // 3. YouTube gray-placeholder / missing-thumbnail fallback chain.
        fun isGrayOrError(r: ImageResult): Boolean {
            if (r is ErrorResult) return true
            if (r is SuccessResult) {
                return ImagePayloadValidator.isGrayPlaceholder(r.image.width, r.image.height)
            }
            return false
        }

        if (result is SuccessResult &&
            ImagePayloadValidator.isGrayPlaceholder(result.image.width, result.image.height)
        ) {
            GlobalLog.artwork(
                GlobalLog.LEVEL_WARN,
                "ArtworkLoader",
                "Gray placeholder detected (${result.image.width}x${result.image.height}) for ${GlobalLog.summarizeUrl(urlString)}",
            )
        }

        val isYtimgThumb = urlString != null && urlString.contains("i.ytimg.com") &&
            (urlString.contains("default.jpg") || urlString.contains("default1.jpg") ||
                urlString.contains("default2.jpg") || urlString.contains("default3.jpg") ||
                urlString.contains("1.jpg") || urlString.contains("2.jpg") || urlString.contains("3.jpg"))
        if (urlString != null &&
            (isYtimgThumb || urlString.contains("maxresdefault.jpg") || urlString.contains("sddefault.jpg")) &&
            isGrayOrError(result)
        ) {
            val fallbacks = listOf("hqdefault.jpg", "mqdefault.jpg", "default.jpg")
            var currentUrl: String = urlString
            for (token in fallbacks) {
                val fallbackUrl = currentUrl
                    .replace("maxresdefault.jpg", token)
                    .replace("sddefault.jpg", token)
                    .replace("hqdefault.jpg", token)
                    .replace("mqdefault.jpg", token)
                if (fallbackUrl == currentUrl) continue
                currentUrl = fallbackUrl
                val fallbackRequest = chain.request.newBuilder()
                    .data(fallbackUrl)
                    .build()
                val fallbackResult = chain.withRequest(fallbackRequest).proceed()
                if (!isGrayOrError(fallbackResult)) {
                    GlobalLog.artwork(
                        GlobalLog.LEVEL_INFO,
                        "ArtworkLoader",
                        "Fallback $token succeeded for ${GlobalLog.summarizeUrl(urlString)}",
                    )
                    if (fallbackResult is SuccessResult) {
                        persistResultAsync(fallbackResult, urlString, fallbackUrl, requestedMaxPx)
                    }
                    return fallbackResult
                }
            }
            GlobalLog.artwork(
                GlobalLog.LEVEL_ERROR,
                "ArtworkLoader",
                "All YouTube fallbacks failed/gray for ${GlobalLog.summarizeUrl(urlString)}",
            )
        }

        // 4. If network failed (offline) and no direct hash file was found:
        // Attempt recovery from any matching artwork for this YouTube video ID
        if (result is ErrorResult && urlString != null) {
            val videoId = extractVideoId(urlString)
            if (videoId != null) {
                val fallbackFile = findLocalArtworkForVideoId(videoId)
                if (fallbackFile != null && fallbackFile.exists() && fallbackFile.length() > 0) {
                    GlobalLog.artwork(
                        GlobalLog.LEVEL_INFO,
                        "ArtworkLoader",
                        "Offline videoId=$videoId artwork recovery hit",
                    )
                    val localRequest = chain.request.newBuilder()
                        .data(fallbackFile)
                        .build()
                    return chain.withRequest(localRequest).proceed()
                }
            }
        }

        // 5. If successful and valid image: auto-persist to disk cache asynchronously
        if (result is SuccessResult && urlString != null && urlString.startsWith("http")) {
            if (!ImagePayloadValidator.isGrayPlaceholder(result.image.width, result.image.height)) {
                persistResultAsync(result, urlString, urlString, requestedMaxPx)
            }
        }

        return result
    }

    private fun persistResultAsync(
        result: SuccessResult,
        hashKeyUrl: String,
        fetchedUrl: String,
        requestedMaxPx: Int,
    ) {
        val hash = hashKeyUrl.toArtworkHash()
        val diskCacheKey = result.diskCacheKey ?: fetchedUrl
        // Only snapshot-copy bitmap if the caller didn't request a tiny palette thumbnail (100x100/128x128).
        val allowBitmapFallback = requestedMaxPx == 0 || requestedMaxPx >= MIN_PERSIST_BITMAP_PX
        val bitmapToPersist: Bitmap? = if (allowBitmapFallback) {
            runCatching { result.image.toBitmap() }.getOrNull()
        } else {
            null
        }

        persistenceScope.launch {
            try {
                // 1. Prefer raw encoded bytes from Coil's disk cache (zero re-encoding, full CDN resolution,
                //    works even when the UI requested a HARDWARE bitmap or a tiny 100x100 palette resize).
                val diskCache = context.imageLoader.diskCache
                if (diskCache != null) {
                    val savedFromDiskCache = runCatching {
                        diskCache.openSnapshot(diskCacheKey)?.use { snap ->
                            val bytes = snap.data.toFile().readBytes()
                            OfflineArtworkCache.saveBytes(context, hash, bytes)
                        } ?: false
                    }.getOrDefault(false)
                    if (savedFromDiskCache) return@launch
                }

                // 2. Fallback (e.g. disk cache disabled): safely convert HARDWARE -> ARGB_8888 and persist.
                if (bitmapToPersist != null &&
                    maxOf(bitmapToPersist.width, bitmapToPersist.height) >= MIN_PERSIST_BITMAP_PX
                ) {
                    OfflineArtworkCache.saveBitmap(context, hash, bitmapToPersist)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun extractVideoId(url: String): String? {
        return when {
            url.contains("/vi/") -> url.substringAfter("/vi/").substringBefore("/")
            url.contains("v=") -> url.substringAfter("v=").substringBefore("&")
            else -> null
        }
    }

    private fun findLocalArtworkForVideoId(videoId: String): File? {
        val artworkDir = OfflineArtworkCache.artworkDir(context)
        val idFile = File(artworkDir, "$videoId.jpg")
        if (idFile.exists() && OfflineArtworkCache.isValidCachedFile(idFile)) return idFile

        val candidates = artworkDir.listFiles()?.filter {
            it.name.contains(videoId) && it.name.endsWith(".jpg") && OfflineArtworkCache.isValidCachedFile(it)
        }
        return candidates?.firstOrNull()
    }

    private fun Dimension.px(): Int = (this as? Dimension.Pixels)?.px ?: 0

    private companion object {
        const val MIN_ARTWORK_PX = 544
        const val MAX_ARTWORK_PX = 1200
        /** Con esto basta para cualquier lista; sólo el reproductor pide más. */
        const val GOOD_ENOUGH_PX = 540
        const val MIN_PERSIST_BITMAP_PX = 300

        private val GOOGLE_WH = Regex("""=w(\d+)-h(\d+)""")
        private val GOOGLE_S = Regex("""=s(\d+)""")

        /** Sube la resolución de una portada de lh3/yt3 si viene más pequeña de lo que se pinta. */
        fun upgradeGoogleArtwork(url: String, px: Int): String {
            if (!url.contains("googleusercontent.com") && !url.contains("ggpht.com")) return url
            GOOGLE_WH.find(url)?.let { m ->
                val w = m.groupValues[1].toIntOrNull() ?: return url
                val h = m.groupValues[2].toIntOrNull() ?: return url
                // Sólo portadas cuadradas: los banners y fondos tienen otra proporción.
                if (w != h || w >= px) return url
                return url.substring(0, m.range.first) + "=w$px-h$px" + url.substring(m.range.last + 1)
            }
            GOOGLE_S.findAll(url).lastOrNull()?.let { m ->
                val s = m.groupValues[1].toIntOrNull() ?: return url
                // =s0 requests original uncompressed size on Google CDN; never downgrade/overwrite it.
                if (s == 0 || s >= px) return url
                return url.substring(0, m.range.first) + "=s$px" + url.substring(m.range.last + 1)
            }
            return url
        }
    }
}
