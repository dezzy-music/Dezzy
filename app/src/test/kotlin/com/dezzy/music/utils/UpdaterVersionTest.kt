package com.dezzy.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterVersionTest {

    @Test
    fun `isNewerVersion detects semantic upgrades and rejects downgrades or same version`() {
        assertTrue(Updater.isNewerVersion("3.0.10", "3.0.9"))
        assertTrue(Updater.isNewerVersion("v3.1.0", "3.0.10"))
        assertFalse(Updater.isNewerVersion("3.0.10", "3.0.10"))
        assertFalse(Updater.isNewerVersion("3.0.9", "3.0.10"))
        assertTrue(Updater.isNewerVersion("3.0.10", "3.0.10-rc1"))
        assertFalse(Updater.isNewerVersion("3.0.10-beta1", "3.0.10"))
    }

    @Test
    fun `findLatestRelease prefers highest stable semver across tags`() {
        val releases = listOf(
            ReleaseInfo(tagName = "3.0.8", name = "Dezzy 3.0.8", body = null, publishedAt = "2026-11-15T00:00:00Z", htmlUrl = ""),
            ReleaseInfo(tagName = "3.0.10", name = "Dezzy 3.0.10", body = null, publishedAt = "2026-11-29T00:00:00Z", htmlUrl = ""),
            ReleaseInfo(tagName = "3.0.9", name = "Dezzy 3.0.9", body = null, publishedAt = "2026-11-21T00:00:00Z", htmlUrl = ""),
            ReleaseInfo(tagName = "3.0.11-rc1", name = "RC", body = null, publishedAt = "2026-11-30T00:00:00Z", htmlUrl = ""),
        )
        val latest = Updater.findLatestRelease(releases)
        assertEquals("3.0.10", latest?.tagName)
    }
}
