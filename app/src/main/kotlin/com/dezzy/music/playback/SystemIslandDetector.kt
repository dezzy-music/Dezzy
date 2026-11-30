/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.playback

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.dezzy.music.constants.BubbleIslandMode

/**
 * Detects whether the host device already provides a native Dynamic Island / Live Alert pill
 * (Android 16 Promoted Live Updates, Xiaomi HyperOS HyperIsland, OPPO/OnePlus/Realme Fluid Cloud,
 * Samsung One UI 7+ Now Bar, Honor Magic Capsule, Vivo Atomic Island) so our overlay pill never
 * collides with the system's own island when [BubbleIslandMode.AUTO] is active.
 */
object SystemIslandDetector {

    fun shouldShowFloatingIsland(context: Context, mode: BubbleIslandMode): Boolean =
        shouldShowForMode(mode = mode, hasNativeIsland = hasNativeDynamicIsland(context))

    internal fun shouldShowForMode(mode: BubbleIslandMode, hasNativeIsland: Boolean): Boolean =
        when (mode) {
            BubbleIslandMode.SYSTEM_ONLY -> false
            BubbleIslandMode.ALWAYS_ISLAND -> true
            BubbleIslandMode.AUTO -> !hasNativeIsland
        }

    fun isAppInForeground(): Boolean =
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }.getOrDefault(false)

    fun hasNativeDynamicIsland(context: Context): Boolean {
        if (hasAndroid16LiveUpdates(context)) return true
        return hasOemNativeIsland(
            sdkInt = Build.VERSION.SDK_INT,
            miOsVersion = getSystemProp("ro.mi.os.version.name"),
            miuiVersionCode = getSystemProp("ro.miui.ui.version.code"),
            oplusVersion = getSystemProp("ro.build.version.oplusrom"),
            realmeVersion = getSystemProp("ro.build.version.realmeui"),
            samsungSemInt = readSamsungSemPlatformInt(),
            honorMagicVersion = getSystemProp("ro.build.version.magic"),
            vivoDisplayId = getSystemProp("ro.vivo.os.build.display.id"),
            vivoOsVersion = getSystemProp("ro.vivo.os.version"),
        )
    }

    internal fun hasOemNativeIsland(
        sdkInt: Int,
        miOsVersion: String,
        miuiVersionCode: String,
        oplusVersion: String,
        realmeVersion: String,
        samsungSemInt: Int,
        honorMagicVersion: String,
        vivoDisplayId: String,
        vivoOsVersion: String,
    ): Boolean {
        if (sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val isHyperOs = miOsVersion.startsWith("OS2", ignoreCase = true) ||
            miOsVersion.startsWith("OS3", ignoreCase = true) ||
            miOsVersion.startsWith("OS4", ignoreCase = true) ||
            (miuiVersionCode.toIntOrNull() ?: 0) >= 816
        if (isHyperOs) return true
        if (oplusVersion.isNotBlank() || realmeVersion.isNotBlank()) return true
        // One UI 7.0+ (Android 15+) corresponds to SEM_PLATFORM_INT >= 160000
        if (sdkInt >= Build.VERSION_CODES.VANILLA_ICE_CREAM && samsungSemInt >= 160000) return true
        if ((honorMagicVersion.substringBefore('.').toIntOrNull() ?: 0) >= 8) return true
        val vivoMajor = vivoOsVersion.substringBefore('.').toIntOrNull() ?: 0
        return vivoDisplayId.isNotBlank() && vivoMajor >= 14
    }

    private fun readSamsungSemPlatformInt(): Int =
        runCatching {
            Build.VERSION::class.java.getDeclaredField("SEM_PLATFORM_INT").getInt(null)
        }.getOrDefault(0)

    private fun hasAndroid16LiveUpdates(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        val nm = context.getSystemService(NotificationManager::class.java) ?: return true
        return runCatching {
            val method = NotificationManager::class.java.getMethod("canPostPromotedNotifications")
            (method.invoke(nm) as? Boolean) ?: true
        }.getOrDefault(true)
    }

    @SuppressLint("PrivateApi")
    private fun getSystemProp(key: String): String =
        runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String).orEmpty()
        }.getOrDefault("")
}
