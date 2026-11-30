/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.playback

import android.os.Build
import com.dezzy.music.constants.AppInterfaceTheme
import com.dezzy.music.constants.BubbleIslandMode
import com.dezzy.music.constants.LiquidGlassIntensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemIslandDetectorTest {

    @Test
    fun `AUTO mode hides overlay when native island is present and shows when absent`() {
        assertFalse(SystemIslandDetector.shouldShowForMode(BubbleIslandMode.AUTO, hasNativeIsland = true))
        assertTrue(SystemIslandDetector.shouldShowForMode(BubbleIslandMode.AUTO, hasNativeIsland = false))
    }

    @Test
    fun `ALWAYS_ISLAND shows overlay regardless of native island and SYSTEM_ONLY always hides it`() {
        assertTrue(SystemIslandDetector.shouldShowForMode(BubbleIslandMode.ALWAYS_ISLAND, hasNativeIsland = true))
        assertTrue(SystemIslandDetector.shouldShowForMode(BubbleIslandMode.ALWAYS_ISLAND, hasNativeIsland = false))
        assertFalse(SystemIslandDetector.shouldShowForMode(BubbleIslandMode.SYSTEM_ONLY, hasNativeIsland = true))
        assertFalse(SystemIslandDetector.shouldShowForMode(BubbleIslandMode.SYSTEM_ONLY, hasNativeIsland = false))
    }

    @Test
    fun `OEM native island detection matches HyperOS, ColorOS, One UI 7, MagicOS 8, and OriginOS 14+`() {
        val base = { sdk: Int ->
            SystemIslandDetector.hasOemNativeIsland(
                sdkInt = sdk,
                miOsVersion = "",
                miuiVersionCode = "",
                oplusVersion = "",
                realmeVersion = "",
                samsungSemInt = 0,
                honorMagicVersion = "",
                vivoDisplayId = "",
                vivoOsVersion = "",
            )
        }
        assertFalse(base(Build.VERSION_CODES.VANILLA_ICE_CREAM))

        // HyperOS 2/3
        assertTrue(
            SystemIslandDetector.hasOemNativeIsland(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                miOsVersion = "OS2.0.1.0",
                miuiVersionCode = "",
                oplusVersion = "",
                realmeVersion = "",
                samsungSemInt = 0,
                honorMagicVersion = "",
                vivoDisplayId = "",
                vivoOsVersion = "",
            ),
        )

        // ColorOS / RealmeUI
        assertTrue(
            SystemIslandDetector.hasOemNativeIsland(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                miOsVersion = "",
                miuiVersionCode = "",
                oplusVersion = "V14.0.0",
                realmeVersion = "",
                samsungSemInt = 0,
                honorMagicVersion = "",
                vivoDisplayId = "",
                vivoOsVersion = "",
            ),
        )

        // Samsung One UI 7 (SEM_PLATFORM_INT >= 160000) vs One UI 6.1 (150500)
        assertTrue(
            SystemIslandDetector.hasOemNativeIsland(
                sdkInt = Build.VERSION_CODES.VANILLA_ICE_CREAM,
                miOsVersion = "",
                miuiVersionCode = "",
                oplusVersion = "",
                realmeVersion = "",
                samsungSemInt = 160000,
                honorMagicVersion = "",
                vivoDisplayId = "",
                vivoOsVersion = "",
            ),
        )
        assertFalse(
            SystemIslandDetector.hasOemNativeIsland(
                sdkInt = Build.VERSION_CODES.VANILLA_ICE_CREAM,
                miOsVersion = "",
                miuiVersionCode = "",
                oplusVersion = "",
                realmeVersion = "",
                samsungSemInt = 150500,
                honorMagicVersion = "",
                vivoDisplayId = "",
                vivoOsVersion = "",
            ),
        )

        // Honor MagicOS 8 & Vivo OS 14
        assertTrue(
            SystemIslandDetector.hasOemNativeIsland(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                miOsVersion = "",
                miuiVersionCode = "",
                oplusVersion = "",
                realmeVersion = "",
                samsungSemInt = 0,
                honorMagicVersion = "8.0.0",
                vivoDisplayId = "",
                vivoOsVersion = "",
            ),
        )
        assertTrue(
            SystemIslandDetector.hasOemNativeIsland(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                miOsVersion = "",
                miuiVersionCode = "",
                oplusVersion = "",
                realmeVersion = "",
                samsungSemInt = 0,
                honorMagicVersion = "",
                vivoDisplayId = "Funtouch OS_14",
                vivoOsVersion = "14.0",
            ),
        )
    }

    @Test
    fun `LiquidGlassIntensity presets scale monotonically from SUBTLE to INTENSE`() {
        assertTrue(LiquidGlassIntensity.SUBTLE.blurDp < LiquidGlassIntensity.PURE.blurDp)
        assertTrue(LiquidGlassIntensity.PURE.blurDp < LiquidGlassIntensity.INTENSE.blurDp)
        assertTrue(LiquidGlassIntensity.SUBTLE.surfaceAlpha < LiquidGlassIntensity.PURE.surfaceAlpha)
        assertTrue(LiquidGlassIntensity.PURE.surfaceAlpha < LiquidGlassIntensity.INTENSE.surfaceAlpha)
        assertTrue(LiquidGlassIntensity.SUBTLE.refractionDp < LiquidGlassIntensity.PURE.refractionDp)
        assertTrue(LiquidGlassIntensity.PURE.refractionDp < LiquidGlassIntensity.INTENSE.refractionDp)
        assertTrue(LiquidGlassIntensity.SUBTLE.rimAlpha < LiquidGlassIntensity.PURE.rimAlpha)
        assertTrue(LiquidGlassIntensity.PURE.rimAlpha < LiquidGlassIntensity.INTENSE.rimAlpha)
    }

    @Test
    fun `AppInterfaceTheme exposes Normal, LiquidGlass, and Nothing OS presets`() {
        val names = AppInterfaceTheme.entries.map { it.name }
        assertEquals(listOf("NORMAL", "LIQUID_GLASS", "NOTHING"), names)
        assertEquals("NOTHING", BubbleService.THEME_NOTHING)
    }

    @Test
    fun `projectToScreenEdges strictly constrains island to the 4 perimeter edges`() {
        val minX = 16
        val maxX = 800
        val minY = 24
        val maxY = 1800

        // Center point near top projects cleanly to TOP edge
        assertEquals(350 to minY, BubbleService.projectToScreenEdges(350, 120, minX, maxX, minY, maxY))
        // Near left edge projects strictly to LEFT edge
        assertEquals(minX to 900, BubbleService.projectToScreenEdges(90, 900, minX, maxX, minY, maxY))
        // Near right edge projects strictly to RIGHT edge
        assertEquals(maxX to 900, BubbleService.projectToScreenEdges(760, 900, minX, maxX, minY, maxY))
        // Near bottom edge projects strictly to BOTTOM edge
        assertEquals(420 to maxY, BubbleService.projectToScreenEdges(420, 1740, minX, maxX, minY, maxY))

        // Arbitrary center points ALWAYS land on one of the 4 outer edges (never inside middle)
        for (px in listOf(100, 300, 408, 650)) {
            for (py in listOf(200, 600, 912, 1400)) {
                val (rx, ry) = BubbleService.projectToScreenEdges(px, py, minX, maxX, minY, maxY)
                assertTrue(rx == minX || rx == maxX || ry == minY || ry == maxY)
            }
        }
    }
}
