/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.recognition

import com.dezzy.music.appicon.AppIcon
import com.dezzy.music.appicon.AppIconFinish
import com.dezzy.music.appicon.AppIconShape
import com.dezzy.music.appicon.AppIconStyle
import com.dezzy.music.constants.RecognitionAudioSource
import com.dezzy.music.shazamkit.models.RecognitionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicRecognitionEngineTest {

    @Test
    fun `RecognitionAudioSource exposes MICROPHONE and INTERNAL_AUDIO presets`() {
        assertEquals(
            listOf("MICROPHONE", "INTERNAL_AUDIO"),
            RecognitionAudioSource.entries.map { it.name },
        )
    }

    @Test
    fun `mapShazamResult maps 404 or no match to NoMatch and other errors to Error`() {
        val noMatch = MusicRecognitionEngine.mapShazamResult(Result.failure(Exception("No match found")))
        assertTrue(noMatch is RecognitionOutcome.NoMatch)

        val err = MusicRecognitionEngine.mapShazamResult(Result.failure(Exception("Too many requests")))
        assertTrue(err is RecognitionOutcome.Error)
        assertEquals("Too many requests", (err as RecognitionOutcome.Error).message)

        val result = RecognitionResult(
            trackId = "t1",
            title = "Song",
            artist = "Artist",
            album = null,
            coverArtUrl = null,
            coverArtHqUrl = null,
            genre = null,
            releaseDate = null,
            label = null,
            lyrics = null,
            shazamUrl = null,
            appleMusicUrl = null,
            spotifyUrl = null,
            isrc = null,
        )
        val ok = MusicRecognitionEngine.mapShazamResult(Result.success(result))
        assertEquals(RecognitionOutcome.Success(result), ok)
    }

    @Test
    fun `recognizeSamples detects empty or silent internal audio before calling network`() = runBlocking {
        assertEquals(
            RecognitionOutcome.SignatureFailed,
            MusicRecognitionEngine.recognizeSamples(ShortArray(0), isInternal = false),
        )
        assertEquals(
            RecognitionOutcome.SilentInternalAudio,
            MusicRecognitionEngine.recognizeSamples(ShortArray(1024) { 0 }, isInternal = true),
        )
    }

    @Test
    fun `maxPeakAmplitude computes maximum absolute PCM value`() {
        assertEquals(0, MusicRecognitionEngine.maxPeakAmplitude(ShortArray(10)))
        assertEquals(12345, MusicRecognitionEngine.maxPeakAmplitude(shortArrayOf(-200, 1000, -12345, 900)))
    }

    @Test
    fun `AppIcon exposes Nothing and Dark Liquid Glass variants for both d and star`() {
        assertEquals(11, AppIcon.PALETTES.size)
        assertEquals(AppIconFinish.NOTHING_DOTS, AppIcon.PALETTES[8].finish)
        assertEquals(AppIconFinish.NOTHING_DOTS, AppIcon.PALETTES[9].finish)
        assertEquals(AppIconFinish.LIQUID_GLASS_DARK, AppIcon.PALETTES[10].finish)

        val starNothing = AppIcon.styleForLauncherAlias("star_8")
        assertEquals(AppIconShape.STAR, starNothing.shape)
        assertEquals(AppIconFinish.NOTHING_DOTS, starNothing.finish)
        assertEquals("star_8", AppIcon.launcherAliasFor(starNothing))

        val dGlass = AppIcon.styleForLauncherAlias("d_10")
        assertEquals(AppIconShape.D_PLAY, dGlass.shape)
        assertEquals(AppIconFinish.LIQUID_GLASS_DARK, dGlass.finish)
        assertEquals("d_10", AppIcon.launcherAliasFor(dGlass))
    }
}
