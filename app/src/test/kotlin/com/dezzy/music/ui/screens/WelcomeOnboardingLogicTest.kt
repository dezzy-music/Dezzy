package com.dezzy.music.ui.screens

import com.dezzy.music.security.SessionCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WelcomeOnboardingLogicTest {

    @Test
    fun `first-time user sees all 6 platforms even after connecting one mid-onboarding`() {
        val initial = resolveWelcomeDisplayState(
            hasShownWelcomeLogin = false,
            hasShownPlatformExpansion = false,
            connectedPlatforms = emptySet(),
            baselineBeforeSession = emptySet(),
        )
        assertEquals(WelcomeDisplayMode.FIRST_TIME, initial.mode)
        assertTrue(initial.shouldShow)
        assertEquals(6, initial.cardsToShow.size)
        assertTrue(initial.detectedBeforeSession.isEmpty())

        // User connects Deezer mid-onboarding: Mode 1 keeps all cards visible with Deezer linked.
        val afterConnect = resolveWelcomeDisplayState(
            hasShownWelcomeLogin = false,
            hasShownPlatformExpansion = false,
            connectedPlatforms = setOf(WelcomePlatform.DEEZER),
            baselineBeforeSession = emptySet(),
        )
        assertEquals(WelcomeDisplayMode.FIRST_TIME, afterConnect.mode)
        assertEquals(6, afterConnect.cardsToShow.size)
        assertTrue(WelcomePlatform.DEEZER in afterConnect.connectedNow)
    }

    @Test
    fun `updating user detects existing services and shows only missing platforms`() {
        val baseline = setOf(WelcomePlatform.YOUTUBE_MUSIC, WelcomePlatform.SPOTIFY)
        val state = resolveWelcomeDisplayState(
            hasShownWelcomeLogin = true,
            hasShownPlatformExpansion = false,
            connectedPlatforms = baseline,
            baselineBeforeSession = baseline,
        )
        assertEquals(WelcomeDisplayMode.UPDATE_SMART, state.mode)
        assertTrue(state.shouldShow)
        assertEquals(
            listOf(WelcomePlatform.YOUTUBE_MUSIC, WelcomePlatform.SPOTIFY),
            state.detectedBeforeSession,
        )
        assertEquals(
            listOf(
                WelcomePlatform.DEEZER,
                WelcomePlatform.SOUNDCLOUD,
                WelcomePlatform.APPLE_MUSIC,
                WelcomePlatform.TIDAL,
            ),
            state.cardsToShow,
        )

        // Connects Deezer during update prompt -> card flips to connected cleanly without vanishing.
        val afterNewLink = resolveWelcomeDisplayState(
            hasShownWelcomeLogin = true,
            hasShownPlatformExpansion = false,
            connectedPlatforms = baseline + WelcomePlatform.DEEZER,
            baselineBeforeSession = baseline,
        )
        assertEquals(1, afterNewLink.newlyConnectedCount)
        assertTrue(WelcomePlatform.DEEZER in afterNewLink.cardsToShow)
        assertTrue(WelcomePlatform.DEEZER in afterNewLink.connectedNow)
    }

    @Test
    fun `welcome hides when all platforms already connected or expansion dismissed`() {
        val allConnected = resolveWelcomeDisplayState(
            hasShownWelcomeLogin = true,
            hasShownPlatformExpansion = false,
            connectedPlatforms = WelcomePlatform.entries.toSet(),
            baselineBeforeSession = WelcomePlatform.entries.toSet(),
        )
        assertEquals(WelcomeDisplayMode.HIDDEN, allConnected.mode)
        assertFalse(allConnected.shouldShow)

        val dismissed = resolveWelcomeDisplayState(
            hasShownWelcomeLogin = true,
            hasShownPlatformExpansion = true,
            connectedPlatforms = setOf(WelcomePlatform.SPOTIFY),
            baselineBeforeSession = setOf(WelcomePlatform.SPOTIFY),
        )
        assertEquals(WelcomeDisplayMode.HIDDEN, dismissed.mode)
        assertFalse(dismissed.shouldShow)
    }

    @Test
    fun `detectConnectedWelcomePlatforms decodes encrypted innertube spotify and external json`() {
        val encryptedYtm = SessionCrypto.encrypt("SID=111; SAPISID=abc_secret; HSID=222")
        val externalJson = """{"deezer":"enc:v1:abc","tidal":"enc:v1:def"}"""

        val detected = detectConnectedWelcomePlatforms(
            spotifySpDc = "enc:v1:spdc",
            innerTubeCookie = encryptedYtm,
            externalTokensJson = externalJson,
        )

        assertEquals(
            setOf(
                WelcomePlatform.YOUTUBE_MUSIC,
                WelcomePlatform.SPOTIFY,
                WelcomePlatform.DEEZER,
                WelcomePlatform.TIDAL,
            ),
            detected,
        )
    }
}
