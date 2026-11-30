package com.dezzy.music.platforms

import com.dezzy.music.security.SessionCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPlatformModelsTest {

    @Test
    fun `platforms preserve requested integration order and lookup by id`() {
        assertEquals(
            listOf(
                ExternalPlatform.DEEZER,
                ExternalPlatform.SOUNDCLOUD,
                ExternalPlatform.APPLE_MUSIC,
                ExternalPlatform.TIDAL,
            ),
            ExternalPlatform.entries,
        )
        assertEquals(ExternalPlatform.DEEZER, ExternalPlatform.fromId("deezer"))
        assertEquals(ExternalPlatform.SOUNDCLOUD, ExternalPlatform.fromId("soundcloud"))
        assertEquals(ExternalPlatform.APPLE_MUSIC, ExternalPlatform.fromId("apple_music"))
        assertEquals(ExternalPlatform.TIDAL, ExternalPlatform.fromId("tidal"))
        assertNull(ExternalPlatform.fromId("unknown_service"))
    }

    @Test
    fun `default account state enables playlist-only liked bifurcation without losing privacy`() {
        val state = ExternalAccountState(platform = ExternalPlatform.DEEZER)
        assertFalse(state.connected)
        assertTrue(state.enabled)
        assertTrue(state.autoSync)
        assertTrue(state.syncLikes)
        assertTrue(state.likedAsPlaylistOnly)
    }

    @Test
    fun `session crypto encrypts platform token payload without leaving plaintext`() {
        val secretArl = "arl_sample_secret_token_987654321"
        val encrypted = SessionCrypto.encrypt(secretArl)
        assertTrue("Encrypted payload should use enc:v1: envelope", encrypted.startsWith("enc:v1:"))
        assertFalse("Encrypted payload must never contain plaintext token", encrypted.contains(secretArl))
        assertEquals(secretArl, SessionCrypto.decryptOrNull(encrypted))
    }
}
