/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure-JVM image container validation and atomic file-replacement helpers.
 * Kept free of Android framework dependencies so corruption detection and
 * concurrent write safety can be verified directly in unit tests.
 */
object ImagePayloadValidator {
    const val MIN_IMAGE_BYTES = 128
    const val GRAY_PLACEHOLDER_MAX_WIDTH = 121
    const val GRAY_PLACEHOLDER_MAX_HEIGHT = 91

    private const val HEADER_READ_BYTES = 16
    private const val TAIL_READ_BYTES = 256

    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val PNG_IEND = byteArrayOf(
        0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte(),
    )

    fun isGrayPlaceholder(width: Int, height: Int): Boolean =
        width <= GRAY_PLACEHOLDER_MAX_WIDTH || height <= GRAY_PLACEHOLDER_MAX_HEIGHT

    fun detectImageMimeType(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        return detectMimeFromHeader(bytes, bytes.size)
    }

    fun hasValidEncodedStructure(bytes: ByteArray): Boolean {
        if (bytes.size < MIN_IMAGE_BYTES) return false
        val tailStart = (bytes.size - TAIL_READ_BYTES).coerceAtLeast(0)
        val tail = bytes.copyOfRange(tailStart, bytes.size)
        return validateContainer(bytes, bytes.size, tail, bytes.size.toLong())
    }

    fun hasValidEncodedStructure(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        val totalLength = file.length()
        if (totalLength < MIN_IMAGE_BYTES) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(HEADER_READ_BYTES)
                val headerRead = raf.read(header)
                if (headerRead < 12) return@use false

                val tailSize = minOf(totalLength, TAIL_READ_BYTES.toLong()).toInt()
                val tail = ByteArray(tailSize)
                raf.seek(totalLength - tailSize)
                raf.readFully(tail)

                validateContainer(header, headerRead, tail, totalLength)
            }
        }.getOrDefault(false)
    }

    private fun detectMimeFromHeader(header: ByteArray, length: Int): String? {
        if (length >= 3 &&
            header[0] == 0xFF.toByte() &&
            header[1] == 0xD8.toByte() &&
            header[2] == 0xFF.toByte()
        ) {
            return "image/jpeg"
        }
        if (length >= PNG_MAGIC.size && startsWith(header, PNG_MAGIC)) {
            return "image/png"
        }
        if (length >= 12 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        if (length >= 6 &&
            header[0] == 'G'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == '8'.code.toByte() &&
            (header[4] == '7'.code.toByte() || header[4] == '9'.code.toByte()) &&
            header[5] == 'a'.code.toByte()
        ) {
            return "image/gif"
        }
        return null
    }

    private fun validateContainer(
        header: ByteArray,
        headerRead: Int,
        tail: ByteArray,
        totalLength: Long,
    ): Boolean {
        return when (detectMimeFromHeader(header, headerRead)) {
            "image/jpeg" -> containsSequence(tail, byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
            "image/png" -> containsSequence(tail, PNG_IEND)
            "image/webp" -> {
                val riffPayloadSize =
                    (header[4].toLong() and 0xFFL) or
                        ((header[5].toLong() and 0xFFL) shl 8) or
                        ((header[6].toLong() and 0xFFL) shl 16) or
                        ((header[7].toLong() and 0xFFL) shl 24)
                riffPayloadSize > 12L && totalLength >= riffPayloadSize + 8L
            }
            "image/gif" -> tail.any { it == 0x3B.toByte() }
            else -> false
        }
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) {
            if (data[i] != prefix[i]) return false
        }
        return true
    }

    private fun containsSequence(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }
}

/**
 * Thread-safe, atomic disk cache for `filesDir/artwork/<hash>.jpg`.
 *
 * Prevents concurrent writes from [OfflineArtworkInterceptor] and
 * [com.dezzy.music.playback.DownloadExporter] from corrupting JPEGs, safely
 * copies hardware bitmaps to software `ARGB_8888` before compressing, and
 * validates/evicts corrupted or placeholder images before serving them.
 */
object OfflineArtworkCache {
    private const val CACHE_VERSION_MARKER = ".cache_v2"

    private val initialized = AtomicBoolean(false)
    private val hashLocks = ConcurrentHashMap<String, Any>()
    private val savedSizes = ConcurrentHashMap<String, Int>()

    private fun lockFor(hash: String): Any = hashLocks.computeIfAbsent(hash) { Any() }

    fun <T> withHashLock(hash: String, block: () -> T): T =
        synchronized(lockFor(hash)) { block() }

    fun artworkDir(context: Context): File {
        val dir = File(context.filesDir, "artwork")
        if (!dir.exists()) dir.mkdirs()
        ensureInitialized(dir)
        return dir
    }

    private fun ensureInitialized(dir: File) {
        if (!initialized.compareAndSet(false, true)) return
        runCatching {
            val marker = File(dir, CACHE_VERSION_MARKER)
            val isUpgradeToV2 = !marker.exists()
            dir.listFiles()?.forEach { file ->
                val name = file.name
                when {
                    name.endsWith(".tmp") -> file.delete()
                    isUpgradeToV2 && name.endsWith(".jpg") -> file.delete()
                }
            }
            if (isUpgradeToV2) {
                marker.createNewFile()
            }
        }
    }

    fun fileForHash(context: Context, hash: String): File =
        File(artworkDir(context), "$hash.jpg")

    fun cachedSizePx(file: File): Int {
        savedSizes[file.path]?.let { if (it > 0) return it }
        val px = decodeDimensions(file)?.let { (w, h) -> maxOf(w, h) } ?: 0
        if (px > 0) savedSizes[file.path] = px
        return px
    }

    fun isValidCachedFile(file: File): Boolean {
        if (!ImagePayloadValidator.hasValidEncodedStructure(file)) return false
        val dims = decodeDimensions(file) ?: return false
        return !ImagePayloadValidator.isGrayPlaceholder(dims.first, dims.second)
    }

    fun getValidFile(context: Context, hash: String, minPx: Int): File? {
        val dir = artworkDir(context)
        val file = File(dir, "$hash.jpg")
        return withHashLock(hash) {
            if (!file.exists()) {
                savedSizes.remove(file.path)
                return@withHashLock null
            }
            if (!isValidCachedFile(file)) {
                file.delete()
                savedSizes.remove(file.path)
                return@withHashLock null
            }
            val diskPx = cachedSizePx(file)
            if (diskPx < minPx) return@withHashLock null
            file
        }
    }

    fun readValidBytes(context: Context, hash: String): ByteArray? {
        val dir = artworkDir(context)
        val file = File(dir, "$hash.jpg")
        return withHashLock(hash) {
            if (!file.exists()) {
                savedSizes.remove(file.path)
                return@withHashLock null
            }
            if (!isValidCachedFile(file)) {
                file.delete()
                savedSizes.remove(file.path)
                return@withHashLock null
            }
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes == null || !isValidImageBytes(bytes)) {
                file.delete()
                savedSizes.remove(file.path)
                return@withHashLock null
            }
            bytes
        }
    }

    fun invalidate(context: Context, hash: String) {
        val file = fileForHash(context, hash)
        withHashLock(hash) {
            if (file.exists()) file.delete()
            savedSizes.remove(file.path)
        }
    }

    fun clear(context: Context) {
        val dir = artworkDir(context)
        dir.listFiles()?.forEach { file ->
            if (file.name != CACHE_VERSION_MARKER) {
                runCatching { file.delete() }
            }
        }
        savedSizes.clear()
    }

    fun isValidImageBytes(bytes: ByteArray): Boolean {
        if (!ImagePayloadValidator.hasValidEncodedStructure(bytes)) return false
        val dims = decodeDimensions(bytes) ?: return false
        if (ImagePayloadValidator.isGrayPlaceholder(dims.first, dims.second)) return false
        return canDecodeFully(bytes)
    }

    fun saveBytes(
        context: Context,
        hash: String,
        bytes: ByteArray,
        replaceOnlyIfLarger: Boolean = true,
    ): Boolean {
        if (!ImagePayloadValidator.hasValidEncodedStructure(bytes)) return false
        val dims = decodeDimensions(bytes) ?: return false
        if (ImagePayloadValidator.isGrayPlaceholder(dims.first, dims.second)) return false
        if (!canDecodeFully(bytes)) return false

        val newPx = maxOf(dims.first, dims.second)
        val dir = artworkDir(context)
        val targetFile = File(dir, "$hash.jpg")

        return withHashLock(hash) {
            if (replaceOnlyIfLarger && targetFile.exists() && isValidCachedFile(targetFile)) {
                if (cachedSizePx(targetFile) >= newPx) return@withHashLock false
            }
            val committed = writeAtomically(targetFile, hash) { tmp ->
                FileOutputStream(tmp).use { out ->
                    out.write(bytes)
                    out.fd.sync()
                }
                true
            }
            if (committed) {
                savedSizes[targetFile.path] = newPx
            }
            committed
        }
    }

    fun saveBitmap(context: Context, hash: String, bitmap: Bitmap): Boolean {
        if (bitmap.isRecycled) return false
        val width = bitmap.width
        val height = bitmap.height
        if (ImagePayloadValidator.isGrayPlaceholder(width, height)) return false
        val newPx = maxOf(width, height)

        val dir = artworkDir(context)
        val targetFile = File(dir, "$hash.jpg")

        // Fast check before copying/compressing; re-checked under hash lock below.
        if (targetFile.exists() && isValidCachedFile(targetFile) && cachedSizePx(targetFile) >= newPx) {
            return false
        }

        val software = ensureSoftwareBitmap(bitmap) ?: return false
        val createdCopy = software !== bitmap
        val jpegBytes = try {
            if (software.isRecycled) return false
            val baos = ByteArrayOutputStream()
            val ok = software.compress(Bitmap.CompressFormat.JPEG, 90, baos)
            if (!ok) return false
            baos.toByteArray()
        } finally {
            if (createdCopy && !software.isRecycled) {
                software.recycle()
            }
        }

        if (!ImagePayloadValidator.hasValidEncodedStructure(jpegBytes)) return false

        return withHashLock(hash) {
            if (targetFile.exists() && isValidCachedFile(targetFile) && cachedSizePx(targetFile) >= newPx) {
                return@withHashLock false
            }
            val committed = writeAtomically(targetFile, hash) { tmp ->
                FileOutputStream(tmp).use { out ->
                    out.write(jpegBytes)
                    out.fd.sync()
                }
                true
            }
            if (committed) {
                savedSizes[targetFile.path] = newPx
            }
            committed
        }
    }

    /**
     * Converts non-JPEG image bytes (e.g. WebP/PNG from Google/YouTube CDNs) to
     * JPEG so exported `.jpg` sidecars and `image/jpeg` ID3 cover tags always
     * match their declared format. Valid JPEGs are returned unchanged.
     */
    fun normalizeToJpegBytes(bytes: ByteArray): ByteArray? {
        if (!isValidImageBytes(bytes)) return null
        if (ImagePayloadValidator.detectImageMimeType(bytes) == "image/jpeg") {
            return bytes
        }
        val decoded = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            ?: return null
        return try {
            if (ImagePayloadValidator.isGrayPlaceholder(decoded.width, decoded.height)) {
                null
            } else {
                val baos = ByteArrayOutputStream()
                if (decoded.compress(Bitmap.CompressFormat.JPEG, 92, baos)) {
                    baos.toByteArray().takeIf { ImagePayloadValidator.hasValidEncodedStructure(it) }
                } else {
                    null
                }
            }
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    fun ensureSoftwareBitmap(bitmap: Bitmap): Bitmap? {
        if (bitmap.isRecycled) return null
        val config = bitmap.config
        if (config != Bitmap.Config.HARDWARE && config != null) return bitmap
        return runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
    }

    fun writeAtomically(
        targetFile: File,
        hash: String,
        writer: (File) -> Boolean,
    ): Boolean {
        val parent = targetFile.parentFile ?: return false
        if (!parent.exists()) parent.mkdirs()
        val tempFile = runCatching {
            File.createTempFile("$hash.", ".tmp", parent)
        }.getOrNull() ?: return false

        return try {
            val wrote = runCatching { writer(tempFile) }.getOrDefault(false)
            if (!wrote || !ImagePayloadValidator.hasValidEncodedStructure(tempFile)) {
                return false
            }
            if (tempFile.renameTo(targetFile)) {
                true
            } else {
                if (targetFile.exists()) targetFile.delete()
                tempFile.renameTo(targetFile)
            }
        } finally {
            if (tempFile.exists()) runCatching { tempFile.delete() }
        }
    }

    private fun decodeDimensions(file: File): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.path, opts) }.onFailure { return null }
        return if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }

    private fun decodeDimensions(bytes: ByteArray): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.onFailure { return null }
        return if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }

    private fun canDecodeFully(bytes: ByteArray): Boolean {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
            ?: return false
        val valid = bmp.width > 0 && bmp.height > 0 &&
            !ImagePayloadValidator.isGrayPlaceholder(bmp.width, bmp.height)
        if (!bmp.isRecycled) bmp.recycle()
        return valid
    }
}
