/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */



package com.dezzy.music.utils

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogCategory(val shortCode: String) {
    PLAYBACK("PLAYBACK"),
    ARTWORK("ARTWORK"),
    NOTIFICATION_ARTWORK("NOTIF_ART"),
    SYSTEM("SYSTEM"),
}

data class LogEntry(
    val time: Long,
    val level: Int,
    val tag: String?,
    val message: String,
    val category: LogCategory = GlobalLog.classify(tag, message),
)

object GlobalLog {
    const val LEVEL_VERBOSE = 2
    const val LEVEL_DEBUG = 3
    const val LEVEL_INFO = 4
    const val LEVEL_WARN = 5
    const val LEVEL_ERROR = 6

    private const val MAX_ENTRIES = 800
    private const val MAX_PERSISTED_ENTRIES = 400
    private const val LOG_FILE_NAME = "recent_logs.v1.log"
    private const val FLUSH_DEBOUNCE_MS = 1200L

    private val lock = Any()
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs = _logs.asStateFlow()

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var logFile: File? = null
    private var flushJob: Job? = null

    private val BEARER_REGEX = Regex("""(?i)(Authorization\s*:\s*Bearer\s+|Bearer\s+)[A-Za-z0-9._\-+/=]+""")
    private val HEADER_SECRET_REGEX = Regex("""(?i)\b(Cookie|Set-Cookie|X-Goog-Visitor-Id|sp_dc|SAPISID|PAPISID)\s*[:=]\s*[^\s;,\n]+""")
    private val QUERY_SECRET_REGEX = Regex("""([?&])(sig|lsig|s|ip|token|auth|key|expire|signature|potoken|pot|n|sp_dc|cookie|sid)=([^&#\s]+)""", RegexOption.IGNORE_CASE)

    fun init(context: Context) {
        initDirectory(File(context.filesDir, "logs"))
    }

    internal fun initDirectory(dir: File) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, LOG_FILE_NAME)
            val loaded = if (file.exists() && file.length() > 0L) {
                parsePersistedFile(file)
            } else {
                emptyList()
            }
            synchronized(lock) {
                logFile = file
                if (loaded.isNotEmpty()) {
                    _logs.value = (loaded + _logs.value)
                        .distinctBy { "${it.time}|${it.level}|${it.category}|${it.tag}|${it.message}" }
                        .takeLast(MAX_ENTRIES)
                }
            }
        }
    }

    fun classify(tag: String?, message: String): LogCategory {
        val t = tag?.lowercase(Locale.ROOT).orEmpty()
        val m = message.lowercase(Locale.ROOT)
        return when {
            t.contains("notifartwork") ||
                t.contains("coilbitmaploader") ||
                t.contains("repairartwork") ||
                m.contains("coilbitmaploader") ||
                m.contains("repairbrokenartwork") ||
                m.contains("notification bitmap") -> LogCategory.NOTIFICATION_ARTWORK

            t.contains("artwork") ||
                t.contains("coil") ||
                t.contains("imageloader") ||
                t.contains("canvasartwork") ||
                m.contains("gray placeholder") ||
                m.contains("i.ytimg.com/vi/") -> LogCategory.ARTWORK

            t.contains("musicservice") ||
                t.contains("playback") ||
                t.contains("player") ||
                t.contains("audiotrack") ||
                t.contains("dezzydsp") ||
                t.contains("dezzyeq") ||
                t.contains("crossfade") ||
                t.contains("ytplayer") ||
                t.contains("exoplayer") ||
                t.contains("media3") ||
                m.contains("playererror") ||
                m.contains("audiotrack") ||
                m.contains("stream refresh") -> LogCategory.PLAYBACK

            else -> LogCategory.SYSTEM
        }
    }

    fun redactSensitive(text: String): String {
        if (text.isBlank()) return text
        var clean = BEARER_REGEX.replace(text) { "${it.groupValues[1]}<redacted>" }
        clean = HEADER_SECRET_REGEX.replace(clean) { "${it.groupValues[1]}=<redacted>" }
        clean = QUERY_SECRET_REGEX.replace(clean) { "${it.groupValues[1]}${it.groupValues[2]}=<redacted>" }
        return clean
    }

    /** Formats a URL cleanly without query secrets for artwork/playback diagnostics. */
    fun summarizeUrl(rawUrl: String?): String {
        val raw = rawUrl?.trim().orEmpty()
        if (raw.isEmpty()) return "<none>"
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            val withoutScheme = raw.substringAfter("://")
            val hostAndPath = withoutScheme.substringBefore('?').substringBefore('#')
            return if (hostAndPath.length > 120) {
                hostAndPath.take(117) + "..."
            } else {
                hostAndPath
            }
        }
        val scheme = raw.substringBefore(':', missingDelimiterValue = "")
        val segments = raw.substringAfter("://", raw).split('/').filter { it.isNotBlank() }
        val tail = segments.takeLast(2).joinToString("/")
        return if (scheme.isNotEmpty() && tail.isNotEmpty()) "$scheme://.../$tail" else redactSensitive(raw.take(96))
    }

    fun append(level: Int, tag: String?, message: String) {
        log(
            category = classify(tag, message),
            level = level,
            tag = tag,
            message = message,
            throwable = null,
        )
    }

    fun log(
        category: LogCategory,
        level: Int,
        tag: String?,
        message: String,
        throwable: Throwable? = null,
    ) {
        val body = buildString {
            append(redactSensitive(message))
            if (throwable != null) {
                val errLine = "${throwable::class.java.simpleName}: ${redactSensitive(throwable.message ?: "")}".trimEnd(':', ' ')
                append('\n').append(errLine)
                val stackLines = throwable.stackTraceToString().lineSequence().take(5).joinToString("\n")
                if (stackLines.isNotBlank()) {
                    append('\n').append(redactSensitive(stackLines))
                }
            }
        }
        val entry = LogEntry(
            time = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = body,
            category = category,
        )
        synchronized(lock) {
            _logs.value = (_logs.value + entry).takeLast(MAX_ENTRIES)
            scheduleFlushLocked()
        }
    }

    fun playback(level: Int, tag: String, message: String, throwable: Throwable? = null) {
        log(LogCategory.PLAYBACK, level, tag, message, throwable)
    }

    fun artwork(level: Int, tag: String, message: String, throwable: Throwable? = null) {
        log(LogCategory.ARTWORK, level, tag, message, throwable)
    }

    fun notificationArtwork(level: Int, tag: String, message: String, throwable: Throwable? = null) {
        log(LogCategory.NOTIFICATION_ARTWORK, level, tag, message, throwable)
    }

    fun clear(category: LogCategory? = null) {
        synchronized(lock) {
            _logs.value = if (category == null) {
                emptyList()
            } else {
                _logs.value.filterNot { it.category == category }
            }
            flushJob?.cancel()
            writeSnapshotLocked()
        }
    }

    /** Synchronously writes the latest logs to disk (call before restarting the process). */
    fun flushBlocking() {
        synchronized(lock) {
            flushJob?.cancel()
            writeSnapshotLocked()
        }
    }

    private fun scheduleFlushLocked() {
        if (logFile == null) return
        flushJob?.cancel()
        flushJob = ioScope.launch {
            delay(FLUSH_DEBOUNCE_MS)
            synchronized(lock) {
                writeSnapshotLocked()
            }
        }
    }

    private fun writeSnapshotLocked() {
        val target = logFile ?: return
        val snapshot = _logs.value.takeLast(MAX_PERSISTED_ENTRIES)
        runCatching {
            val tmp = File(target.parentFile, "$LOG_FILE_NAME.tmp")
            tmp.bufferedWriter(Charsets.UTF_8).use { writer ->
                snapshot.forEach { entry ->
                    writer.append(entry.time.toString()).append('\t')
                    writer.append(entry.level.toString()).append('\t')
                    writer.append(entry.category.name).append('\t')
                    writer.append(escapeField(entry.tag.orEmpty())).append('\t')
                    writer.append(escapeField(entry.message)).append('\n')
                }
            }
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
    }

    private fun parsePersistedFile(file: File): List<LogEntry> = runCatching {
        file.readLines(Charsets.UTF_8)
            .takeLast(MAX_PERSISTED_ENTRIES)
            .mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val parts = line.split('\t', limit = 5)
                if (parts.size < 5) return@mapNotNull null
                val time = parts[0].toLongOrNull() ?: return@mapNotNull null
                val level = parts[1].toIntOrNull() ?: LEVEL_INFO
                val category = runCatching { LogCategory.valueOf(parts[2]) }.getOrDefault(LogCategory.SYSTEM)
                val tag = unescapeField(parts[3]).ifEmpty { null }
                val message = unescapeField(parts[4])
                LogEntry(time = time, level = level, tag = tag, message = message, category = category)
            }
    }.getOrDefault(emptyList())

    private fun escapeField(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\t", "\\t")
            .replace("\r", "")
            .replace("\n", "\\n")

    private fun unescapeField(value: String): String {
        if (!value.contains('\\')) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> { sb.append('\\'); i += 2; continue }
                    't' -> { sb.append('\t'); i += 2; continue }
                    'n' -> { sb.append('\n'); i += 2; continue }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    fun levelChar(level: Int): String = when (level) {
        LEVEL_VERBOSE -> "V"
        LEVEL_DEBUG -> "D"
        LEVEL_INFO -> "I"
        LEVEL_WARN -> "W"
        LEVEL_ERROR -> "E"
        else -> "?"
    }

    fun format(entry: LogEntry): String {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(entry.time))
        val lvl = levelChar(entry.level)
        val tag = entry.tag ?: ""
        return "[$ts] [${entry.category.shortCode}] $lvl/$tag: ${entry.message}"
    }

    fun exportText(entries: List<LogEntry>, categoryLabel: String, versionName: String): String {
        return buildString {
            appendLine("=== Dezzy Music Logs ($categoryLabel) ===")
            appendLine("App: $versionName | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) | ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Entries: ${entries.size}")
            appendLine("==========================================")
            entries.forEach { appendLine(format(it)) }
        }
    }
}

/** Timber Tree that forwards logs to GlobalLog */
class GlobalLogTree : Timber.Tree() {
    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        try {
            GlobalLog.log(
                category = GlobalLog.classify(tag, message),
                level = priority,
                tag = tag,
                message = message,
                throwable = t,
            )
        } catch (_: Exception) {
            // swallow
        }
    }
}
