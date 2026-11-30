package com.dezzy.music.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeUtilsTest {

    @Test
    fun `resize preserves s0 original size on Google CDN URLs`() {
        val url = "https://yt3.googleusercontent.com/abc123=s0"
        assertEquals(url, url.resize(544, 544))
        assertEquals(url, url.highRes())
    }

    @Test
    fun `resize updates square sNNN on yt3 googleusercontent without dropping suffix`() {
        val url = "https://yt3.googleusercontent.com/abc123=s226-c-k-c0x00ffffff-no-rj"
        assertEquals(
            "https://yt3.googleusercontent.com/abc123=s544-c-k-c0x00ffffff-no-rj",
            url.resize(544, 544),
        )
    }

    @Test
    fun `resize appends square suffix without portrait smart crop flag`() {
        val url = "https://lh3.googleusercontent.com/abc123"
        val resized = url.resize(544, 544)
        assertEquals("https://lh3.googleusercontent.com/abc123=w544-h544-l90-rj", resized)
        assertFalse(resized.contains("-p-"))
    }

    @Test
    fun `googleArtworkCandidates includes clean 544 lh3 mirror and s0 fallbacks for yt3`() {
        val url =
            "https://yt3.googleusercontent.com/i206QvohLNHumotwzWRuzAYHTr-fiQArcb3gOI6M6ax4IlGAVVkH-isq61-NiHtarNSC7vRkQM96YGg=w1080-h1080-p-l90-rj"
        val candidates = googleArtworkCandidates(url)

        assertEquals(url, candidates.first())
        assertTrue(candidates.contains(url.replace("-p-", "-")))
        assertTrue(
            candidates.contains(
                "https://yt3.googleusercontent.com/i206QvohLNHumotwzWRuzAYHTr-fiQArcb3gOI6M6ax4IlGAVVkH-isq61-NiHtarNSC7vRkQM96YGg=w544-h544-l90-rj",
            ),
        )
        assertTrue(
            candidates.contains(
                "https://lh3.googleusercontent.com/i206QvohLNHumotwzWRuzAYHTr-fiQArcb3gOI6M6ax4IlGAVVkH-isq61-NiHtarNSC7vRkQM96YGg=w544-h544-l90-rj",
            ),
        )
        assertTrue(
            candidates.contains(
                "https://yt3.googleusercontent.com/i206QvohLNHumotwzWRuzAYHTr-fiQArcb3gOI6M6ax4IlGAVVkH-isq61-NiHtarNSC7vRkQM96YGg=s0",
            ),
        )
        assertEquals(candidates.distinct().size, candidates.size)
    }

    @Test
    fun `googleArtworkCandidates adds hqdefault fallback for ytimg`() {
        val url = "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg"
        val candidates = googleArtworkCandidates(url)

        assertTrue(candidates.contains("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg"))
        assertTrue(candidates.contains("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
    }
}
