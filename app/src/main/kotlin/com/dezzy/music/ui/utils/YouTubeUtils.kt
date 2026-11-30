/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */




package com.dezzy.music.ui.utils

private const val PlayerArtworkHighResPx = 1080

fun String.resize(
    width: Int? = null,
    height: Int? = null,
): String {
    if (width == null && height == null) return this

    // Support for various Google CDN domains (lh3-6, yt3, etc.)
    val isGoogleCdn = contains("googleusercontent.com") || contains("ggpht.com")
    val isYtimg = contains("i.ytimg.com")

    if (isGoogleCdn) {
        val w = width ?: height!!
        val h = height ?: width!!

        // Handle wNNN-hNNN pattern often used in path segments
        if (contains(Regex("w\\d+-h\\d+"))) {
            return replace(Regex("w\\d+-h\\d+"), "w$w-h$h")
        }

        // Handle =wNNN-hNNN query-param style
        "=w(\\d+)-h(\\d+)".toRegex().find(this)?.let {
            return "${split("=w")[0]}=w$w-h$h-p-l90-rj"
        }

        // Handle =sNNN (square) style used by yt3.ggpht.com / googleusercontent.com (s=0 means original)
        "=s(\\d+)".toRegex().find(this)?.let { match ->
            val currentSize = match.groupValues[1].toIntOrNull()
            if (currentSize == 0) return this
            val targetSize = maxOf(w, h)
            return substring(0, match.range.first) + "=s$targetSize" + substring(match.range.last + 1)
        }

        // If it doesn't have a known parameter but is a googleusercontent link, append standard square suffix
        if (!contains("=")) {
            return "$this=w$w-h$h-l90-rj"
        }

        return this
    }

    if (isYtimg) {
        // Replace any known resolution token with maxresdefault for best quality
        val resTokens = listOf(
            "maxresdefault", "sddefault", "hqdefault", "mqdefault", "default",
            "sd1", "sd2", "sd3", "hq1", "hq2", "hq3", "mq1", "mq2", "mq3",
        )
        for (token in resTokens) {
            if (contains("$token.jpg")) {
                return replace("$token.jpg", "maxresdefault.jpg")
            }
        }
        return this
    }

    return this
}

/**
 * Returns a high-resolution (1080 px) version of the cover-art URL.
 * Falls back to the original URL unchanged for formats that don't support
 * the Google/YouTube resize parameter scheme.
 */
fun String.highRes(): String = resize(PlayerArtworkHighResPx, PlayerArtworkHighResPx)

/**
 * Builds an ordered, deduplicated list of candidate artwork URLs from best quality to safest fallback.
 * Covers Google CDN (`yt3`/`lh3.googleusercontent.com`, `ggpht.com`) quirks (portrait `-p` crop errors,
 * `1080px` 404s, `yt3` vs `lh3` host variance, `=s0` original) and `i.ytimg.com` gray placeholders.
 */
fun googleArtworkCandidates(
    original: String,
    fallbackSizePx: Int = 544,
): List<String> = buildList {
    add(original)
    val high = original.highRes()
    if (high != original) add(high)

    if (original.contains("googleusercontent.com") || original.contains("ggpht.com")) {
        val withoutPortraitCrop = original.replace("-p-", "-")
        if (withoutPortraitCrop != original) add(withoutPortraitCrop)

        val base = original.substringBefore("=")
        if (base.isNotBlank()) {
            add("$base=w$fallbackSizePx-h$fallbackSizePx-l90-rj")
            if (base.contains("://yt3.googleusercontent.com/")) {
                val lh3Base = base.replace("://yt3.googleusercontent.com/", "://lh3.googleusercontent.com/")
                add("$lh3Base=w$fallbackSizePx-h$fallbackSizePx-l90-rj")
            }
            add("$base=s0")
            add("$base=s$fallbackSizePx")
            if (base != original) add(base)
        }
    }

    if (original.contains("i.ytimg.com")) {
        val hq = Regex("/[a-z0-9]+\\.jpg").replace(original, "/hqdefault.jpg")
        if (hq != original) add(hq)
    }
}.distinct()