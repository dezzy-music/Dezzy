package com.dezzy.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

class GlobalLogCategoryTest {

    @Before
    fun setUp() {
        GlobalLog.clear()
    }

    @Test
    fun `classifies playback artwork notification and system tags`() {
        assertEquals(LogCategory.PLAYBACK, GlobalLog.classify("MusicService", "State -> READY"))
        assertEquals(LogCategory.PLAYBACK, GlobalLog.classify("AudioTrack", "re-prepared"))
        assertEquals(LogCategory.ARTWORK, GlobalLog.classify("ArtworkLoader", "Disk cache hit"))
        assertEquals(LogCategory.ARTWORK, GlobalLog.classify("Coil", "Gray placeholder detected"))
        assertEquals(LogCategory.NOTIFICATION_ARTWORK, GlobalLog.classify("NotifArtwork", "Loaded notification bitmap"))
        assertEquals(LogCategory.NOTIFICATION_ARTWORK, GlobalLog.classify("RepairArtwork", "Replaced notification artwork"))
        assertEquals(LogCategory.SYSTEM, GlobalLog.classify("App", "Sesión iniciada"))
    }

    @Test
    fun `redacts bearer tokens cookies and signed url query parameters`() {
        val raw = "GET https://example.com/videoplayback?sig=SECRET_SIG&ip=1.2.3.4&token=ABC123 Authorization: Bearer my_secret_jwt Cookie: sp_dc=supersecret"
        val redacted = GlobalLog.redactSensitive(raw)

        assertFalse(redacted.contains("SECRET_SIG"))
        assertFalse(redacted.contains("1.2.3.4"))
        assertFalse(redacted.contains("ABC123"))
        assertFalse(redacted.contains("my_secret_jwt"))
        assertFalse(redacted.contains("supersecret"))
        assertTrue(redacted.contains("<redacted>"))
    }

    @Test
    fun `summarizeUrl strips query secrets while preserving artwork path`() {
        val summary = GlobalLog.summarizeUrl("https://i.ytimg.com/vi/abc123XYZ/hqdefault.jpg?sqp=secret&rs=token")
        assertEquals("i.ytimg.com/vi/abc123XYZ/hqdefault.jpg", summary)
        assertEquals("<none>", GlobalLog.summarizeUrl(null))
        assertEquals("<none>", GlobalLog.summarizeUrl("   "))
    }

    @Test
    fun `selective clear removes only chosen category`() {
        GlobalLog.playback(GlobalLog.LEVEL_INFO, "MusicService", "Track -> id=1")
        GlobalLog.artwork(GlobalLog.LEVEL_WARN, "ArtworkLoader", "Gray placeholder detected")
        GlobalLog.notificationArtwork(GlobalLog.LEVEL_ERROR, "NotifArtwork", "Notification failed")

        GlobalLog.clear(LogCategory.ARTWORK)
        val remaining = GlobalLog.logs.value

        assertEquals(2, remaining.size)
        assertTrue(remaining.none { it.category == LogCategory.ARTWORK })
        assertTrue(remaining.any { it.category == LogCategory.PLAYBACK })
        assertTrue(remaining.any { it.category == LogCategory.NOTIFICATION_ARTWORK })
    }

    @Test
    fun `persists multiline entries to disk and restores across init`() {
        val tempDir = Files.createTempDirectory("dezzy_log_test").toFile()
        try {
            GlobalLog.initDirectory(tempDir)
            GlobalLog.playback(GlobalLog.LEVEL_ERROR, "MusicService", "PlayerError line1\nline2\twithTab\\slash")
            GlobalLog.notificationArtwork(GlobalLog.LEVEL_INFO, "NotifArtwork", "Repaired bitmap")
            GlobalLog.flushBlocking()

            // Clear in-memory state cleanly only via re-creating a reload into tempDir? Wait: clear() also writes snapshot!
            // Verify snapshot file exists and reload on same directory merges cleanly without losing lines.
            val file = tempDir.resolve("recent_logs.v1.log")
            assertTrue(file.exists())
            val content = file.readText()
            assertTrue(content.contains("PlayerError line1\\nline2\\twithTab\\\\slash"))

            // Wipe memory via internal clear on another dir, then point back to tempDir to verify real disk reload!
            val otherDir = Files.createTempDirectory("dezzy_log_empty").toFile()
            try {
                GlobalLog.initDirectory(otherDir)
                GlobalLog.clear()
                assertEquals(0, GlobalLog.logs.value.size)

                GlobalLog.initDirectory(tempDir)
                val restored = GlobalLog.logs.value
                assertEquals(2, restored.size)
                assertEquals(LogCategory.PLAYBACK, restored[0].category)
                assertEquals("PlayerError line1\nline2\twithTab\\slash", restored[0].message)
                assertEquals(LogCategory.NOTIFICATION_ARTWORK, restored[1].category)
            } finally {
                otherDir.deleteRecursively()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `formats log entry with category badge and level`() {
        val entry = LogEntry(
            time = 1_700_000_000_000L,
            level = GlobalLog.LEVEL_ERROR,
            tag = "MusicService",
            message = "AudioTrack init failed",
            category = LogCategory.PLAYBACK,
        )
        val formatted = GlobalLog.format(entry)
        assertTrue(formatted.contains("[PLAYBACK]"))
        assertTrue(formatted.contains("E/MusicService: AudioTrack init failed"))
    }
}
