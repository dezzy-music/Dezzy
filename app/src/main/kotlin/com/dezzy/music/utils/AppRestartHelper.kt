/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.utils

import android.content.Context
import android.content.Intent
import android.os.Process
import com.dezzy.music.MainActivity
import com.dezzy.music.playback.MusicService
import kotlin.system.exitProcess

/**
 * Persists recent logs, stops playback service cleanly, and cold-restarts the app process.
 */
object AppRestartHelper {
    fun restartApplication(context: Context) {
        val appContext = context.applicationContext
        GlobalLog.log(
            category = LogCategory.SYSTEM,
            level = GlobalLog.LEVEL_INFO,
            tag = "AppRestart",
            message = "Reinicio manual solicitado por el usuario",
        )
        GlobalLog.flushBlocking()

        runCatching {
            appContext.stopService(Intent(appContext, MusicService::class.java))
        }

        val launchIntent =
            appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
                ?: Intent(appContext, MainActivity::class.java)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        appContext.startActivity(launchIntent)

        Process.killProcess(Process.myPid())
        exitProcess(0)
    }
}
