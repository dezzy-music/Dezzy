/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.utils

import androidx.datastore.preferences.core.edit
import com.dezzy.music.BuildConfig
import com.dezzy.music.App
import com.dezzy.music.constants.GitHubReleasesEtagKey
import com.dezzy.music.constants.GitHubReleasesFingerprintKey
import com.dezzy.music.constants.GitHubReleasesJsonKey
import com.dezzy.music.constants.GitHubReleasesLastCheckedAtKey
import com.dezzy.music.constants.UpdateChannel
import com.dezzy.music.constants.UpdateChannelKey
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class GitCommit(
    val sha: String,
    val message: String,
    val author: String,
    val date: String,
    val url: String
)

data class ReleaseInfo(
    val tagName: String,
    val name: String,
    val body: String?,
    val publishedAt: String,
    val htmlUrl: String,
    val downloadUrl: String = "",
)

data class NightlyInfo(
    val versionName: String,
    val apkUrl: String,
    val changelog: String?,
    val publishedAt: String
)

/**
 * Resultado de [Updater.checkForUpdate].
 *
 * @param tagName        Tag del release en GitHub (ej. "v1.4.2")
 * @param versionName    Versión normalizada sin prefijo "v" (ej. "1.4.2")
 * @param downloadUrl    URL directa a `app-universal-release.apk` del release
 * @param releasePageUrl URL de la página HTML del release en GitHub
 * @param releaseNotes   Changelog / body del release (puede ser null)
 * @param publishedAt    Fecha de publicación en ISO 8601
 */
data class UpdateInfo(
    val tagName: String,
    val versionName: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val releaseNotes: String?,
    val publishedAt: String,
)

private const val APK_ASSET_NAME = "app-universal-release.apk"
private const val STABLE_JSON_URL = "https://dezzy.space/update.json"
private const val NIGHTLY_JSON_URL = "https://dezzy.space/update-nightly.json"

private data class ReleasesNetworkResult(
    val status: HttpStatusCode,
    val body: String?,
    val etag: String?,
)

object Updater {
    private val client = HttpClient()
    private const val ReleaseCacheCheckIntervalMs: Long = 6 * 60 * 60 * 1000L
    var lastCheckTime = -1L
        private set

    var cachedStableDownloadUrl: String = "https://github.com/dezzy-music/Dezzy/releases/latest"
    var cachedNightlyDownloadUrl: String = "https://github.com/dezzy-music/Dezzy/releases"

    @Volatile
    private var cachedStableReleaseInfo: ReleaseInfo? = null
    @Volatile
    private var cachedNightlyInfo: NightlyInfo? = null
    private var lastReleasesEtag: String? = null
    private var lastReleasesCache: List<ReleaseInfo>? = null
    private var lastCommitsEtag: String? = null
    private var lastCommitsCache: List<GitCommit>? = null

    private data class SemVer(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val preRelease: List<PreReleaseIdentifier>,
    ) : Comparable<SemVer> {
        override fun compareTo(other: SemVer): Int {
            val majorCompare = major.compareTo(other.major)
            if (majorCompare != 0) return majorCompare
            val minorCompare = minor.compareTo(other.minor)
            if (minorCompare != 0) return minorCompare
            val patchCompare = patch.compareTo(other.patch)
            if (patchCompare != 0) return patchCompare

            val thisIsStable = preRelease.isEmpty()
            val otherIsStable = other.preRelease.isEmpty()
            if (thisIsStable && !otherIsStable) return 1
            if (!thisIsStable && otherIsStable) return -1

            val maxIndex = minOf(preRelease.size, other.preRelease.size)
            for (i in 0 until maxIndex) {
                val c = preRelease[i].compareTo(other.preRelease[i])
                if (c != 0) return c
            }
            return preRelease.size.compareTo(other.preRelease.size)
        }

        fun normalizedName(): String =
            if (preRelease.isEmpty()) {
                "$major.$minor.$patch"
            } else {
                "$major.$minor.$patch-" + preRelease.joinToString(".") { it.raw }
            }
    }

    private sealed interface PreReleaseIdentifier : Comparable<PreReleaseIdentifier> {
        val raw: String
    }

    private data class NumericIdentifier(
        override val raw: String,
        val value: Long,
    ) : PreReleaseIdentifier {
        override fun compareTo(other: PreReleaseIdentifier): Int =
            when (other) {
                is NumericIdentifier -> value.compareTo(other.value)
                is AlphaIdentifier -> -1
            }
    }

    private data class AlphaIdentifier(
        override val raw: String,
    ) : PreReleaseIdentifier {
        override fun compareTo(other: PreReleaseIdentifier): Int =
            when (other) {
                is NumericIdentifier -> 1
                is AlphaIdentifier -> raw.compareTo(other.raw)
            }
    }

    private val semVerRegex =
        Regex("""(?i)\bv?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?\b""")

    private fun parseSemVerOrNull(text: String): SemVer? {
        val match = semVerRegex.find(text) ?: return null
        val major = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return null
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: return null
        val patch = match.groupValues.getOrNull(3)?.toIntOrNull() ?: return null
        val preReleaseText = match.groupValues.getOrNull(4)?.takeIf { it.isNotBlank() }
        val preRelease =
            preReleaseText
                ?.split('.')
                ?.filter { it.isNotBlank() }
                ?.map { identifier ->
                    if (identifier.all { it.isDigit() }) {
                        NumericIdentifier(raw = identifier, value = identifier.toLong())
                    } else {
                        AlphaIdentifier(raw = identifier)
                    }
                }
                ?: emptyList()
        return SemVer(
            major = major,
            minor = minor,
            patch = patch,
            preRelease = preRelease,
        )
    }

    private fun parseReleaseSemVerOrNull(release: ReleaseInfo): SemVer? =
        parseSemVerOrNull(release.tagName) ?: parseSemVerOrNull(release.name)

    internal fun isSameVersion(a: String, b: String): Boolean {
        val aSemVer = parseSemVerOrNull(a)
        val bSemVer = parseSemVerOrNull(b)
        return if (aSemVer != null && bSemVer != null) {
            aSemVer.major == bSemVer.major &&
                    aSemVer.minor == bSemVer.minor &&
                    aSemVer.patch == bSemVer.patch &&
                    aSemVer.preRelease == bSemVer.preRelease
        } else {
            a.trim() == b.trim()
        }
    }

    internal fun isNewerVersion(candidate: String, current: String): Boolean {
        val candidateSemVer = parseSemVerOrNull(candidate)
        val currentSemVer = parseSemVerOrNull(current)
        return if (candidateSemVer != null && currentSemVer != null) {
            candidateSemVer > currentSemVer
        } else {
            !isSameVersion(candidate, current)
        }
    }

    private fun pickApkAssetUrl(assets: JSONArray?): String {
        if (assets == null || assets.length() == 0) return ""
        var firstApkUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val assetName = asset.optString("name", "")
            val url = asset.optString("browser_download_url", "")
            if (url.isBlank() || !assetName.endsWith(".apk", ignoreCase = true)) continue
            if (assetName.equals(APK_ASSET_NAME, ignoreCase = true) ||
                assetName.startsWith("Dezzy-", ignoreCase = true) ||
                assetName.contains("universal", ignoreCase = true)
            ) {
                return url
            }
            if (firstApkUrl.isEmpty()) firstApkUrl = url
        }
        return firstApkUrl.ifEmpty {
            assets.optJSONObject(0)?.optString("browser_download_url", "").orEmpty()
        }
    }

    internal fun findLatestRelease(releases: List<ReleaseInfo>): ReleaseInfo? {
        if (releases.isEmpty()) return null
        val parsed =
            releases.mapNotNull { release ->
                parseReleaseSemVerOrNull(release)?.let { version -> version to release }
            }

        if (parsed.isEmpty()) return releases.firstOrNull()

        val stable = parsed.filter { it.first.preRelease.isEmpty() }
        val candidates = stable.ifEmpty { parsed }
        return candidates.maxWithOrNull(compareBy({ it.first }, { it.second.publishedAt }))?.second
    }

    private fun preferredReleaseVersionNameOrNull(release: ReleaseInfo): String? =
        parseReleaseSemVerOrNull(release)?.normalizedName()

    private fun parseReleaseObject(item: JSONObject): ReleaseInfo {
        val rawTag = item.optString("tag_name", "")
        val normalizedTag = rawTag.removePrefix("v")
        val downloadUrl = pickApkAssetUrl(item.optJSONArray("assets"))
        val htmlUrl = item.optString("html_url", "").ifBlank {
            if (rawTag.isNotBlank()) {
                "https://github.com/dezzy-music/Dezzy/releases/tag/$rawTag"
            } else {
                ""
            }
        }
        return ReleaseInfo(
            tagName = normalizedTag,
            name = item.optString("name", ""),
            body = if (item.has("body") && !item.isNull("body")) item.optString("body") else null,
            publishedAt = item.optString("published_at", ""),
            htmlUrl = htmlUrl,
            downloadUrl = downloadUrl,
        )
    }

    private fun parseReleasesJson(json: String): List<ReleaseInfo> {
        val jsonArray = JSONArray(json)
        val releases = ArrayList<ReleaseInfo>(jsonArray.length())
        for (i in 0 until jsonArray.length()) {
            releases.add(parseReleaseObject(jsonArray.getJSONObject(i)))
        }
        return releases
    }

    private fun parseCommitsJson(json: String): List<GitCommit> {
        val jsonArray = JSONArray(json)
        val commits = ArrayList<GitCommit>(jsonArray.length())
        for (i in 0 until jsonArray.length()) {
            val item = jsonArray.getJSONObject(i)
            val sha = item.optString("sha", "")
            val commitObj = item.optJSONObject("commit")
            val message = commitObj?.optString("message", "") ?: ""
            val authorObj = commitObj?.optJSONObject("author")
            val date = authorObj?.optString("date", "") ?: ""
            val authorName = authorObj?.optString("name", "") ?: ""
            val htmlUrl = item.optString("html_url", "")
            commits.add(
                GitCommit(
                    sha = sha,
                    message = message,
                    author = authorName,
                    date = date,
                    url = htmlUrl
                )
            )
        }
        return commits
    }

    private fun getTopReleaseFingerprint(releases: List<ReleaseInfo>): String {
        val latest = findLatestRelease(releases) ?: return ""
        return listOf(
            latest.tagName,
            latest.name,
            latest.publishedAt,
            latest.body.orEmpty(),
            latest.htmlUrl,
        ).joinToString("||")
    }

    private suspend fun fetchReleasesNetwork(
        perPage: Int,
        cachedEtag: String?,
    ): ReleasesNetworkResult {
        val response: HttpResponse =
            client.get("https://api.github.com/repos/dezzy-music/Dezzy/releases?per_page=$perPage") {
                headers {
                    append("Accept", "application/vnd.github+json")
                    append("User-Agent", "Dezzy")
                    if (!cachedEtag.isNullOrBlank()) {
                        append("If-None-Match", cachedEtag)
                    }
                }
            }
        val etag = response.headers["ETag"]
        return when (response.status) {
            HttpStatusCode.NotModified ->
                ReleasesNetworkResult(
                    status = response.status,
                    body = null,
                    etag = cachedEtag ?: etag,
                )
            else ->
                ReleasesNetworkResult(
                    status = response.status,
                    body = response.bodyAsText(),
                    etag = etag,
                )
        }
    }

    // ─── Canal helpers ─────────────────────────────────────────────────────────

    private suspend fun getCurrentUpdateChannel(): UpdateChannel {
        val channelName = App.instance.dataStore.getAsync(UpdateChannelKey) ?: UpdateChannel.STABLE.name
        return runCatching { UpdateChannel.valueOf(channelName) }.getOrDefault(UpdateChannel.STABLE)
    }

    private val okHttpClient = okhttp3.OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private suspend fun fetchJsonUrl(url: String, fallbackUrl: String? = null): String {
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val shortClient = okHttpClient.newBuilder()
                .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val urls = listOfNotNull(url, fallbackUrl)
            var lastException: Exception? = null
            for (u in urls) {
                try {
                    val request = okhttp3.Request.Builder()
                        .url(u)
                        .header("User-Agent", "Dezzy-Updater/3.0")
                        .header("Accept", "application/json, text/plain, */*")
                        .build()
                    shortClient.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string()
                            if (!body.isNullOrBlank()) return@withContext body
                        } else {
                            lastException = java.io.IOException("HTTP ${response.code} from $u")
                        }
                    }
                } catch (e: Exception) {
                    lastException = e
                }
            }
            throw lastException ?: java.io.IOException("Failed to fetch JSON from $url")
        }
    }

    private fun resolveApkUrlForTag(rawTag: String): String {
        val cleanTag = rawTag.trim()
        val normalized = cleanTag.removePrefix("v")
        // 1. Parse GitHub expanded_assets fragment (not subject to REST API rate limit)
        runCatching {
            val req = okhttp3.Request.Builder()
                .url("https://github.com/dezzy-music/Dezzy/releases/expanded_assets/$cleanTag")
                .header("User-Agent", "Dezzy-App")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val html = resp.body?.string().orEmpty()
                    val apkRegex = Regex("""href="([^"]*?/releases/download/[^"]+\.apk)"""")
                    val matches = apkRegex.findAll(html).map { "https://github.com${it.groupValues[1]}" }.toList()
                    val preferred = matches.firstOrNull {
                        it.contains("Dezzy-", ignoreCase = true) ||
                            it.contains("universal", ignoreCase = true) ||
                            it.endsWith("/$APK_ASSET_NAME", ignoreCase = true)
                    } ?: matches.firstOrNull()
                    if (!preferred.isNullOrBlank()) return preferred
                }
            }
        }
        // 2. Direct HEAD probe against standard naming conventions
        val candidates = listOf(
            "https://github.com/dezzy-music/Dezzy/releases/download/$cleanTag/Dezzy-$normalized.apk",
            "https://github.com/dezzy-music/Dezzy/releases/download/$cleanTag/$APK_ASSET_NAME",
        )
        for (url in candidates) {
            val ok = runCatching {
                val headReq = okhttp3.Request.Builder()
                    .url(url)
                    .head()
                    .header("User-Agent", "Dezzy-App")
                    .build()
                okHttpClient.newCall(headReq).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok) return url
        }
        return candidates.first()
    }

    private fun fetchLatestReleaseFromGitHubWeb(): ReleaseInfo? {
        return runCatching {
            val req = okhttp3.Request.Builder()
                .url("https://github.com/dezzy-music/Dezzy/releases/latest")
                .header("User-Agent", "Dezzy-App")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val finalUrl = resp.request.url.toString()
                val marker = "/releases/tag/"
                val rawTag = finalUrl.substringAfter(marker, "").substringBefore('?').substringBefore('#').trim()
                if (rawTag.isBlank()) return@runCatching null
                val normalized = rawTag.removePrefix("v")
                val apkUrl = resolveApkUrlForTag(rawTag)
                ReleaseInfo(
                    tagName = normalized,
                    name = "Dezzy $normalized",
                    body = null,
                    publishedAt = "",
                    htmlUrl = "https://github.com/dezzy-music/Dezzy/releases/tag/$rawTag",
                    downloadUrl = apkUrl,
                )
            }
        }.getOrNull()
    }

    private suspend fun fetchNightlyJson(): Result<NightlyInfo> = runCatching {
        withContext(Dispatchers.IO) {
            var lastError: Throwable? = null
            // Primary: GitHub Releases API (picks newest release/pre-release)
            try {
                val request = okhttp3.Request.Builder()
                    .url("https://api.github.com/repos/dezzy-music/Dezzy/releases?per_page=5")
                    .header("User-Agent", "Dezzy-App")
                    .header("Accept", "application/vnd.github.v3+json")
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bodyStr = response.body?.string()
                        if (!bodyStr.isNullOrBlank()) {
                            val releasesArray = JSONArray(bodyStr)
                            if (releasesArray.length() > 0) {
                                val firstRelease = releasesArray.getJSONObject(0)
                                val rawTag = firstRelease.optString("tag_name", "")
                                val tagName = rawTag.removePrefix("v")
                                val apkUrlVal = pickApkAssetUrl(firstRelease.optJSONArray("assets"))
                                    .ifBlank { resolveApkUrlForTag(rawTag) }
                                cachedNightlyDownloadUrl = apkUrlVal
                                return@withContext NightlyInfo(
                                    versionName = tagName,
                                    apkUrl = apkUrlVal,
                                    changelog = firstRelease.optString("body", ""),
                                    publishedAt = firstRelease.optString("published_at", "")
                                )
                            }
                        }
                    } else {
                        lastError = java.io.IOException("GitHub API HTTP ${response.code}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }

            // Secondary: rate-limit-free GitHub Web latest release redirect
            fetchLatestReleaseFromGitHubWeb()?.let { webRelease ->
                val apkUrl = webRelease.downloadUrl.ifBlank { cachedNightlyDownloadUrl }
                cachedNightlyDownloadUrl = apkUrl
                return@withContext NightlyInfo(
                    versionName = webRelease.tagName,
                    apkUrl = apkUrl,
                    changelog = webRelease.body,
                    publishedAt = webRelease.publishedAt,
                )
            }

            // Fallback: dezzy.space
            val response = try {
                fetchJsonUrl(
                    NIGHTLY_JSON_URL,
                    null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw (lastError ?: e)
            }

            val json = JSONObject(response)
            val assets = json.optJSONArray("assets")
            val firstAssetUrl = if (assets != null && assets.length() > 0) {
                assets.getJSONObject(0).optString("url")
            } else {
                ""
            }
            val versionName = json.optString("name", "").trim()
            if (versionName.isEmpty()) {
                throw (lastError ?: java.io.IOException("Nightly response missing version"))
            }
            val apkUrlVal = firstAssetUrl.ifEmpty { cachedNightlyDownloadUrl }
            cachedNightlyDownloadUrl = apkUrlVal

            NightlyInfo(
                versionName = versionName,
                apkUrl = apkUrlVal,
                changelog = json.optString("description", "").takeIf { it.isNotEmpty() },
                publishedAt = json.optString("date", "")
            )
        }
    }

    private suspend fun fetchStableJson(): Result<ReleaseInfo> = runCatching {
        withContext(Dispatchers.IO) {
            var lastError: Throwable? = null

            // Primary: GitHub Releases latest endpoint
            try {
                val request = okhttp3.Request.Builder()
                    .url("https://api.github.com/repos/dezzy-music/Dezzy/releases/latest")
                    .header("User-Agent", "Dezzy-App")
                    .header("Accept", "application/vnd.github.v3+json")
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bodyStr = response.body?.string()
                        if (!bodyStr.isNullOrBlank()) {
                            val json = JSONObject(bodyStr)
                            val rawTag = json.optString("tag_name", "")
                            val parsed = parseReleaseObject(json)
                            if (parsed.tagName.isNotBlank()) {
                                val resolvedDownload = parsed.downloadUrl.ifBlank {
                                    resolveApkUrlForTag(rawTag.ifBlank { parsed.tagName })
                                }
                                val resolved = parsed.copy(downloadUrl = resolvedDownload)
                                cachedStableDownloadUrl = resolvedDownload
                                cachedStableReleaseInfo = resolved
                                return@withContext resolved
                            }
                        }
                    } else {
                        lastError = java.io.IOException("GitHub releases/latest HTTP ${response.code}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }

            // Secondary: GitHub Releases list (picks highest stable SemVer)
            try {
                val request = okhttp3.Request.Builder()
                    .url("https://api.github.com/repos/dezzy-music/Dezzy/releases?per_page=10")
                    .header("User-Agent", "Dezzy-App")
                    .header("Accept", "application/vnd.github.v3+json")
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bodyStr = response.body?.string()
                        if (!bodyStr.isNullOrBlank()) {
                            val latest = findLatestRelease(parseReleasesJson(bodyStr))
                            if (latest != null && latest.tagName.isNotBlank()) {
                                val resolvedDownload = latest.downloadUrl.ifBlank {
                                    resolveApkUrlForTag(latest.tagName)
                                }
                                val resolved = latest.copy(downloadUrl = resolvedDownload)
                                cachedStableDownloadUrl = resolvedDownload
                                cachedStableReleaseInfo = resolved
                                return@withContext resolved
                            }
                        }
                    } else if (lastError == null) {
                        lastError = java.io.IOException("GitHub releases list HTTP ${response.code}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lastError == null) lastError = e
            }

            // Tertiary: GitHub Web redirect (/releases/latest + expanded_assets, immune to REST API rate limits)
            fetchLatestReleaseFromGitHubWeb()?.let { webRelease ->
                cachedStableDownloadUrl = webRelease.downloadUrl
                cachedStableReleaseInfo = webRelease
                return@withContext webRelease
            }

            // Fallback: dezzy.space JSON
            val response = try {
                fetchJsonUrl(STABLE_JSON_URL, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = lastError ?: e
                GlobalLog.log(
                    category = LogCategory.SYSTEM,
                    level = GlobalLog.LEVEL_WARN,
                    tag = "Updater",
                    message = "Stable update check failed across all endpoints",
                    throwable = failure,
                )
                throw failure
            }

            val json = JSONObject(response)
            val version = json.optString("version", "").trim()
            if (version.isEmpty()) {
                throw (lastError ?: java.io.IOException("Fallback JSON missing version"))
            }
            val assets = json.optJSONArray("assets")
            val firstAssetUrl = if (assets != null && assets.length() > 0) {
                assets.getJSONObject(0).optString("url")
            } else {
                ""
            }
            val apkUrlVal = firstAssetUrl.ifEmpty { resolveApkUrlForTag(version) }
            cachedStableDownloadUrl = apkUrlVal

            val resolved = ReleaseInfo(
                tagName = version.removePrefix("v"),
                name = json.optString("name", version),
                body = json.optString("description", "").takeIf { it.isNotEmpty() },
                publishedAt = json.optString("date", ""),
                htmlUrl = "https://github.com/dezzy-music/Dezzy/releases/tag/${version.removePrefix("v")}",
                downloadUrl = apkUrlVal,
            )
            cachedStableReleaseInfo = resolved
            resolved
        }
    }

    // ─── Funciones públicas (compatibilidad obligatoria) ───────────────────────

    suspend fun getCachedReleases(): List<ReleaseInfo> {
        if (getCurrentUpdateChannel() == UpdateChannel.NIGHTLY) return emptyList()
        val cachedJson = App.instance.dataStore.getAsync(GitHubReleasesJsonKey)
        return cachedJson
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { parseReleasesJson(it) }.getOrNull() }
            ?: emptyList()
    }

    suspend fun getLatestVersionName(): Result<String> = runCatching {
        when (getCurrentUpdateChannel()) {
            UpdateChannel.STABLE -> {
                val latest = getLatestReleaseInfo().getOrThrow()
                preferredReleaseVersionNameOrNull(latest) ?: latest.name.ifBlank { latest.tagName }
            }
            UpdateChannel.NIGHTLY -> {
                fetchNightlyJson().getOrThrow().versionName
            }
        }
    }

    suspend fun getLatestReleaseNotes(): Result<String?> = runCatching {
        when (getCurrentUpdateChannel()) {
            UpdateChannel.STABLE -> getLatestReleaseInfo().getOrThrow().body
            UpdateChannel.NIGHTLY -> fetchNightlyJson().getOrThrow().changelog
        }
    }

    suspend fun getLatestReleaseInfo(): Result<ReleaseInfo> = runCatching {
        when (getCurrentUpdateChannel()) {
            UpdateChannel.STABLE -> {
                val latest = fetchStableJson().getOrThrow()
                lastCheckTime = System.currentTimeMillis()
                latest
            }
            UpdateChannel.NIGHTLY -> {
                val nightly = fetchNightlyJson().getOrThrow()
                cachedNightlyInfo = nightly
                ReleaseInfo(
                    tagName = nightly.versionName,
                    name = nightly.versionName,
                    body = nightly.changelog,
                    publishedAt = nightly.publishedAt,
                    htmlUrl = nightly.apkUrl,
                    downloadUrl = nightly.apkUrl,
                )
            }
        }
    }

    // ─── Comprobación de actualización ─────────────────────────────────────────

    /**
     * Comprueba si hay una versión más reciente que [currentVersionName].
     *
     * - Detecta el canal activo automáticamente.
     * - STABLE: Consulta GitHub Releases y usa dezzy.space como respaldo.
     * - NIGHTLY: Consulta GitHub Releases y usa dezzy.space como respaldo.
     * - Devuelve `null` dentro del [Result] cuando ya se tiene la versión más
     *   reciente instalada.
     */
    suspend fun checkForUpdate(currentVersionName: String): Result<UpdateInfo?> =
        runCatching {
            when (getCurrentUpdateChannel()) {
                UpdateChannel.STABLE -> checkForUpdateStable(currentVersionName)
                UpdateChannel.NIGHTLY -> checkForUpdateNightly(currentVersionName)
            }
        }

    private suspend fun checkForUpdateStable(currentVersionName: String): UpdateInfo? {
        val latest = getLatestReleaseInfo().getOrThrow()
        val latestVersionName =
            preferredReleaseVersionNameOrNull(latest)
                ?: latest.name.ifBlank { latest.tagName }

        if (!isNewerVersion(latestVersionName, currentVersionName)) return null

        val downloadUrl = latest.downloadUrl.ifBlank { latest.htmlUrl }
        val releasePageUrl = latest.htmlUrl.ifBlank {
            "https://github.com/dezzy-music/Dezzy/releases/tag/${latest.tagName}"
        }

        return UpdateInfo(
            tagName        = latest.tagName,
            versionName    = latestVersionName,
            downloadUrl    = downloadUrl,
            releasePageUrl = releasePageUrl,
            releaseNotes   = latest.body,
            publishedAt    = latest.publishedAt,
        )
    }

    private suspend fun checkForUpdateNightly(currentVersionName: String): UpdateInfo? {
        val nightly = fetchNightlyJson().getOrThrow()
        return if (!isNewerVersion(nightly.versionName, currentVersionName)) {
            null
        } else {
            cachedNightlyInfo = nightly
            UpdateInfo(
                tagName        = nightly.versionName,
                versionName    = nightly.versionName,
                downloadUrl    = nightly.apkUrl,
                releasePageUrl = nightly.apkUrl,
                releaseNotes   = nightly.changelog,
                publishedAt    = nightly.publishedAt,
            )
        }
    }

    /**
     * Devuelve la URL de descarga de fallback para la etiqueta dada.
     */
    private suspend fun resolveApkDownloadUrl(tagName: String): String {
        return cachedStableDownloadUrl
    }

    // ─────────────────────────────────────────────────────────────────────────

    suspend fun getCommitHistory(count: Int = 20, branch: String = "dev"): Result<List<GitCommit>> =
        runCatching {
            val response: HttpResponse = client.get("https://api.github.com/repos/dezzy-music/Dezzy/commits?sha=$branch&per_page=$count") {
                headers {
                    append("Accept", "application/vnd.github+json")
                    append("User-Agent", "Dezzy")
                    if (lastCommitsEtag != null) {
                        append("If-None-Match", lastCommitsEtag!!)
                    }
                }
            }
            if (response.status == HttpStatusCode.NotModified && lastCommitsCache != null) {
                return@runCatching lastCommitsCache!!
            }
            if (response.status.value !in 200..299) {
                throw java.io.IOException("GitHub commits HTTP ${response.status.value}")
            }
            val jsonBody = response.bodyAsText()
            val commits = parseCommitsJson(jsonBody)
            lastCommitsEtag = response.headers["ETag"]
            lastCommitsCache = commits
            commits
        }

    fun getLatestDownloadUrl(): String {
        val channel = runBlocking {
            kotlin.runCatching { getCurrentUpdateChannel() }.getOrDefault(UpdateChannel.STABLE)
        }
        return when (channel) {
            UpdateChannel.STABLE -> cachedStableDownloadUrl
            UpdateChannel.NIGHTLY -> cachedNightlyDownloadUrl
        }
    }

    suspend fun getAllReleases(
        perPage: Int = 30,
        forceRefresh: Boolean = false,
    ): Result<List<ReleaseInfo>> =
        runCatching {
            if (getCurrentUpdateChannel() == UpdateChannel.NIGHTLY) {
                return@runCatching emptyList()
            }
            try {
                val response = fetchReleasesNetwork(perPage, if (forceRefresh) null else lastReleasesEtag)
                if (response.status == HttpStatusCode.NotModified && lastReleasesCache != null) {
                    return@runCatching lastReleasesCache!!
                }
                if (response.body != null) {
                    val releases = parseReleasesJson(response.body)
                    lastReleasesEtag = response.etag
                    lastReleasesCache = releases
                    lastCheckTime = System.currentTimeMillis()
                    return@runCatching releases
                }
            } catch (e: Exception) {
                // Silently fallback to fetchStableJson
            }

            val stableRelease = fetchStableJson().getOrThrow()
            lastCheckTime = System.currentTimeMillis()
            listOf(stableRelease)
        }
}