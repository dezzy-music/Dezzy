/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface InAppUpdateState {
    data object Idle : InAppUpdateState

    data class Downloading(
        val version: String,
        val bytesRead: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
    ) : InAppUpdateState {
        val progress: Float?
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }

    data class Verifying(val version: String) : InAppUpdateState

    data class ReadyToInstall(
        val version: String,
        val apkFile: File,
        val needsInstallPermission: Boolean,
    ) : InAppUpdateState

    data class Error(
        val version: String,
        val downloadUrl: String,
        val message: String,
    ) : InAppUpdateState
}

/**
 * Descarga actualizaciones APK dentro de la app usando OkHttp con progreso en vivo
 * y lanza el instalador de Android directamente mediante FileProvider.
 */
object InAppUpdateManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<InAppUpdateState>(InAppUpdateState.Idle)
    val state = _state.asStateFlow()

    @Volatile
    private var activeCall: Call? = null
    private var downloadJob: Job? = null

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
        } else {
            true
        }
    }

    fun startDownload(
        context: Context,
        version: String,
        downloadUrl: String,
    ) {
        val appContext = context.applicationContext
        val cleanUrl = downloadUrl.trim()
        if (!cleanUrl.startsWith("https://", ignoreCase = true) && !cleanUrl.startsWith("http://", ignoreCase = true)) {
            _state.value = InAppUpdateState.Error(version, cleanUrl, "URL de descarga inválida")
            return
        }

        // Reuse already verified APK if present for this version
        val targetApk = apkFileForVersion(appContext, version)
        if (targetApk.exists() && isValidApkHeader(targetApk) && targetApk.length() > 1_000_000L) {
            val needsPerm = !canInstallPackages(appContext)
            _state.value = InAppUpdateState.ReadyToInstall(version, targetApk, needsPerm)
            installApk(appContext)
            return
        }

        cancelInternal(clearState = false)

        downloadJob = scope.launch {
            _state.value = InAppUpdateState.Downloading(
                version = version,
                bytesRead = 0L,
                totalBytes = -1L,
                speedBytesPerSec = 0L,
            )

            val updatesDir = File(appContext.cacheDir, "updates").apply { if (!exists()) mkdirs() }
            val tempFile = File(updatesDir, "${targetApk.name}.tmp")
            if (tempFile.exists()) tempFile.delete()

            try {
                GlobalLog.log(
                    category = LogCategory.SYSTEM,
                    level = GlobalLog.LEVEL_INFO,
                    tag = "InAppUpdater",
                    message = "Iniciando descarga in-app de v$version (${GlobalLog.summarizeUrl(cleanUrl)})",
                )

                val request = Request.Builder()
                    .url(cleanUrl)
                    .header("User-Agent", "Dezzy-Updater")
                    .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                    .build()

                val call = client.newCall(request)
                activeCall = call

                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Respuesta vacía")
                    val totalBytes = body.contentLength()
                    val buffer = ByteArray(16 * 1024)

                    var bytesReadTotal = 0L
                    var lastEmitMs = 0L
                    var speedWindowBytes = 0L
                    var speedWindowStartMs = System.currentTimeMillis()
                    var currentSpeed = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                bytesReadTotal += read
                                speedWindowBytes += read

                                val nowMs = System.currentTimeMillis()
                                val windowElapsed = nowMs - speedWindowStartMs
                                if (windowElapsed >= 500L) {
                                    currentSpeed = (speedWindowBytes * 1000L) / windowElapsed.coerceAtLeast(1L)
                                    speedWindowBytes = 0L
                                    speedWindowStartMs = nowMs
                                }

                                if (nowMs - lastEmitMs >= 110L || (totalBytes > 0 && bytesReadTotal >= totalBytes)) {
                                    lastEmitMs = nowMs
                                    _state.value = InAppUpdateState.Downloading(
                                        version = version,
                                        bytesRead = bytesReadTotal,
                                        totalBytes = totalBytes,
                                        speedBytesPerSec = currentSpeed,
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }

                _state.value = InAppUpdateState.Verifying(version)
                if (!isValidApkHeader(tempFile) || tempFile.length() < 100_000L) {
                    tempFile.delete()
                    throw IOException("El archivo descargado no es un APK válido")
                }

                if (targetApk.exists()) targetApk.delete()
                if (!tempFile.renameTo(targetApk)) {
                    tempFile.copyTo(targetApk, overwrite = true)
                    tempFile.delete()
                }

                val needsPerm = !canInstallPackages(appContext)
                _state.value = InAppUpdateState.ReadyToInstall(
                    version = version,
                    apkFile = targetApk,
                    needsInstallPermission = needsPerm,
                )

                GlobalLog.log(
                    category = LogCategory.SYSTEM,
                    level = GlobalLog.LEVEL_INFO,
                    tag = "InAppUpdater",
                    message = "APK v$version descargado (${formatMb(targetApk.length())}); lanzando instalador",
                )

                withContext(Dispatchers.Main) {
                    installApk(appContext)
                }
            } catch (e: CancellationException) {
                runCatching { tempFile.delete() }
                if (_state.value is InAppUpdateState.Downloading || _state.value is InAppUpdateState.Verifying) {
                    _state.value = InAppUpdateState.Idle
                }
            } catch (e: Exception) {
                runCatching { tempFile.delete() }
                GlobalLog.log(
                    category = LogCategory.SYSTEM,
                    level = GlobalLog.LEVEL_ERROR,
                    tag = "InAppUpdater",
                    message = "Error descargando actualización v$version",
                    throwable = e,
                )
                _state.value = InAppUpdateState.Error(
                    version = version,
                    downloadUrl = cleanUrl,
                    message = e.message ?: "Error de descarga",
                )
            } finally {
                activeCall = null
            }
        }
    }

    fun installApk(context: Context) {
        val ready = _state.value as? InAppUpdateState.ReadyToInstall ?: return
        val appContext = context.applicationContext

        if (!canInstallPackages(appContext)) {
            _state.value = ready.copy(needsInstallPermission = true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${appContext.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(permIntent)
                }
            }
            return
        }

        _state.value = ready.copy(needsInstallPermission = false)
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.FileProvider",
                ready.apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
        }.onFailure { err ->
            GlobalLog.log(
                category = LogCategory.SYSTEM,
                level = GlobalLog.LEVEL_ERROR,
                tag = "InAppUpdater",
                message = "No se pudo abrir el instalador del sistema",
                throwable = err,
            )
            _state.value = InAppUpdateState.Error(
                version = ready.version,
                downloadUrl = Updater.getLatestDownloadUrl(),
                message = err.message ?: "No se pudo abrir el instalador",
            )
        }
    }

    fun cancelDownload() {
        cancelInternal(clearState = true)
    }

    fun dismiss() {
        cancelInternal(clearState = true)
    }

    private fun cancelInternal(clearState: Boolean) {
        runCatching { activeCall?.cancel() }
        activeCall = null
        downloadJob?.cancel()
        downloadJob = null
        if (clearState) {
            _state.value = InAppUpdateState.Idle
        }
    }

    private fun apkFileForVersion(context: Context, version: String): File {
        val safeVersion = version.replace(Regex("""[^0-9A-Za-z._-]"""), "_")
        val dir = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }
        return File(dir, "Dezzy-$safeVersion.apk")
    }

    private fun isValidApkHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val b0 = input.read()
                val b1 = input.read()
                b0 == 0x50 && b1 == 0x4B // 'PK' ZIP/APK signature
            }
        }.getOrDefault(false)
    }

    fun formatMb(bytes: Long): String {
        if (bytes < 0L) return "—"
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        return if (mbPerSec >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mbPerSec)
        } else {
            val kbPerSec = bytesPerSec / 1024.0
            String.format(Locale.US, "%.0f KB/s", kbPerSec)
        }
    }
}
