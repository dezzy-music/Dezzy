package com.dezzy.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class OfflineArtworkCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakeJpeg(size: Int, fillByte: Byte, terminated: Boolean = true): ByteArray {
        require(size >= 16)
        val bytes = ByteArray(size) { fillByte }
        bytes[0] = 0xFF.toByte()
        bytes[1] = 0xD8.toByte()
        bytes[2] = 0xFF.toByte()
        bytes[3] = 0xE0.toByte()
        if (terminated) {
            bytes[size - 2] = 0xFF.toByte()
            bytes[size - 1] = 0xD9.toByte()
        }
        return bytes
    }

    private fun fakePng(size: Int, terminated: Boolean = true): ByteArray {
        require(size >= 32)
        val bytes = ByteArray(size) { 0x11 }
        val magic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        System.arraycopy(magic, 0, bytes, 0, magic.size)
        if (terminated) {
            val iend = byteArrayOf(0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
            System.arraycopy(iend, 0, bytes, size - iend.size, iend.size)
        }
        return bytes
    }

    private fun fakeWebp(declaredRiffPayloadSize: Int, actualTotalSize: Int): ByteArray {
        val bytes = ByteArray(actualTotalSize) { 0x22 }
        bytes[0] = 'R'.code.toByte()
        bytes[1] = 'I'.code.toByte()
        bytes[2] = 'F'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = (declaredRiffPayloadSize and 0xFF).toByte()
        bytes[5] = ((declaredRiffPayloadSize ushr 8) and 0xFF).toByte()
        bytes[6] = ((declaredRiffPayloadSize ushr 16) and 0xFF).toByte()
        bytes[7] = ((declaredRiffPayloadSize ushr 24) and 0xFF).toByte()
        bytes[8] = 'W'.code.toByte()
        bytes[9] = 'E'.code.toByte()
        bytes[10] = 'B'.code.toByte()
        bytes[11] = 'P'.code.toByte()
        return bytes
    }

    @Test
    fun `validates complete jpeg png webp and rejects truncated or html payloads`() {
        val validJpeg = fakeJpeg(512, 0x42, terminated = true)
        val truncatedJpeg = fakeJpeg(512, 0x42, terminated = false)
        val validPng = fakePng(512, terminated = true)
        val truncatedPng = fakePng(512, terminated = false)
        val validWebp = fakeWebp(declaredRiffPayloadSize = 504, actualTotalSize = 512)
        val truncatedWebp = fakeWebp(declaredRiffPayloadSize = 1024, actualTotalSize = 512)
        val htmlError = ("<!DOCTYPE html><html><body>404 Not Found" + " ".repeat(200) + "</body></html>").toByteArray()

        assertTrue(ImagePayloadValidator.hasValidEncodedStructure(validJpeg))
        assertFalse(ImagePayloadValidator.hasValidEncodedStructure(truncatedJpeg))
        assertTrue(ImagePayloadValidator.hasValidEncodedStructure(validPng))
        assertFalse(ImagePayloadValidator.hasValidEncodedStructure(truncatedPng))
        assertTrue(ImagePayloadValidator.hasValidEncodedStructure(validWebp))
        assertFalse(ImagePayloadValidator.hasValidEncodedStructure(truncatedWebp))
        assertFalse(ImagePayloadValidator.hasValidEncodedStructure(htmlError))
        assertFalse(ImagePayloadValidator.hasValidEncodedStructure(ByteArray(32)))

        assertEquals("image/jpeg", ImagePayloadValidator.detectImageMimeType(validJpeg))
        assertEquals("image/png", ImagePayloadValidator.detectImageMimeType(validPng))
        assertEquals("image/webp", ImagePayloadValidator.detectImageMimeType(validWebp))
        assertNull(ImagePayloadValidator.detectImageMimeType(htmlError))
    }

    @Test
    fun `file validator matches byte validator and rejects missing or truncated files`() {
        val dir = tempFolder.newFolder("artwork")
        val okFile = File(dir, "ok.jpg").apply { writeBytes(fakeJpeg(1024, 0x55, terminated = true)) }
        val badFile = File(dir, "bad.jpg").apply { writeBytes(fakeJpeg(1024, 0x55, terminated = false)) }

        assertTrue(ImagePayloadValidator.hasValidEncodedStructure(okFile))
        assertFalse(ImagePayloadValidator.hasValidEncodedStructure(badFile))
        assertFalse(ImagePayloadValidator.hasValidEncodedStructure(File(dir, "missing.jpg")))
    }

    @Test
    fun `gray placeholder dimension threshold catches youtube 120x90 placeholders`() {
        assertTrue(ImagePayloadValidator.isGrayPlaceholder(120, 90))
        assertTrue(ImagePayloadValidator.isGrayPlaceholder(0, 0))
        assertFalse(ImagePayloadValidator.isGrayPlaceholder(480, 360))
        assertFalse(ImagePayloadValidator.isGrayPlaceholder(1080, 1080))
    }

    @Test
    fun `writeAtomically preserves existing valid file when new payload is corrupt`() {
        val dir = tempFolder.newFolder("artwork_preserve")
        val target = File(dir, "deadbeef.jpg")
        val original = fakeJpeg(512, 0x33, terminated = true)

        assertTrue(
            OfflineArtworkCache.withHashLock("deadbeef") {
                OfflineArtworkCache.writeAtomically(target, "deadbeef") { tmp ->
                    tmp.writeBytes(original)
                    true
                }
            }
        )

        val corruptedWriteCommitted = OfflineArtworkCache.withHashLock("deadbeef") {
            OfflineArtworkCache.writeAtomically(target, "deadbeef") { tmp ->
                tmp.writeBytes(fakeJpeg(512, 0x77, terminated = false))
                true
            }
        }

        assertFalse(corruptedWriteCommitted)
        assertTrue(target.readBytes().contentEquals(original))
    }

    @Test
    fun `concurrent atomic writes for same hash never interleave or leave temp files`() {
        val dir = tempFolder.newFolder("artwork_race")
        val hash = "0123456789abcdef0123456789abcdef"
        val target = File(dir, "$hash.jpg")
        val payloadA = fakeJpeg(4096, 0x2A, terminated = true)
        val payloadB = fakeJpeg(4096, 0x5B, terminated = true)

        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val done = CountDownLatch(8)
        val sawCorruption = AtomicBoolean(false)

        repeat(8) { threadIdx ->
            pool.execute {
                try {
                    start.await()
                    val payload = if (threadIdx % 2 == 0) payloadA else payloadB
                    repeat(25) {
                        OfflineArtworkCache.withHashLock(hash) {
                            OfflineArtworkCache.writeAtomically(target, hash) { tmp ->
                                FileOutputStream(tmp).use { out ->
                                    out.write(payload, 0, payload.size / 2)
                                    Thread.yield()
                                    out.write(payload, payload.size / 2, payload.size - payload.size / 2)
                                }
                                true
                            }
                            val current = target.readBytes()
                            if (!current.contentEquals(payloadA) && !current.contentEquals(payloadB)) {
                                sawCorruption.set(true)
                            }
                        }
                    }
                } finally {
                    done.countDown()
                }
            }
        }

        start.countDown()
        assertTrue(done.await(20, TimeUnit.SECONDS))
        pool.shutdown()

        assertFalse("Detected interleaved or partial write under concurrency", sawCorruption.get())
        assertTrue(ImagePayloadValidator.hasValidEncodedStructure(target))
        val leftoverTemps = dir.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
        assertTrue("Leftover temp files: $leftoverTemps", leftoverTemps.isEmpty())
    }
}
