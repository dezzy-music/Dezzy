/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassFrameSyncTest {

    @Test
    fun frameIntervalNanosForStandardAndHighRefreshRates() {
        assertEquals(16_666_666L, frameIntervalNanosFor(60f))
        assertEquals(11_111_111L, frameIntervalNanosFor(90f))
        assertEquals(8_333_333L, frameIntervalNanosFor(120f))
        assertEquals(6_944_444L, frameIntervalNanosFor(144f))
    }

    @Test
    fun frameIntervalNanosFallsBackSafelyOnInvalidRates() {
        val defaultInterval = frameIntervalNanosFor(60f)
        assertEquals(defaultInterval, frameIntervalNanosFor(0f))
        assertEquals(defaultInterval, frameIntervalNanosFor(-120f))
        assertEquals(defaultInterval, frameIntervalNanosFor(Float.NaN))
        assertEquals(defaultInterval, frameIntervalNanosFor(Float.POSITIVE_INFINITY))
    }

    @Test
    fun selectOptimalDisplayModePicksFastestMatchingResolution() {
        val modes = listOf(
            DisplayModeCandidate(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 60f),
            DisplayModeCandidate(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 120f),
            DisplayModeCandidate(modeId = 3, physicalWidth = 1440, physicalHeight = 3200, refreshRateHz = 144f),
        )

        val chosen = selectOptimalDisplayMode(
            currentWidth = 1080,
            currentHeight = 2400,
            modes = modes,
        )

        assertNotNull(chosen)
        assertEquals(2, chosen!!.modeId)
        assertEquals(120f, chosen.refreshRateHz, 0.01f)
    }

    @Test
    fun selectOptimalDisplayModeReturnsNullWhenNoModeMatchesResolution() {
        val modes = listOf(
            DisplayModeCandidate(modeId = 3, physicalWidth = 1440, physicalHeight = 3200, refreshRateHz = 144f),
        )

        val chosen = selectOptimalDisplayMode(
            currentWidth = 1080,
            currentHeight = 2400,
            modes = modes,
        )

        assertNull(chosen)
    }

    @Test
    fun choreographerStepQuantizesSingleAndMultiVsyncIntervals() {
        val interval120Hz = frameIntervalNanosFor(120f) // 8_333_333 ns

        // First frame (no previous timestamp) emits zero delta.
        val first = computeChoreographerStep(
            frameTimeNanos = 1_000_000_000L,
            previousFrameTimeNanos = 0L,
            frameIntervalNanos = interval120Hz,
        )
        assertEquals(0, first.vsyncSteps)
        assertEquals(0f, first.deltaSeconds, 0f)

        // Slight VSync jitter around 1 frame at 120 Hz locks cleanly to 1 step.
        val steady120 = computeChoreographerStep(
            frameTimeNanos = 1_008_600_000L,
            previousFrameTimeNanos = 1_000_000_000L,
            frameIntervalNanos = interval120Hz,
        )
        assertEquals(1, steady120.vsyncSteps)
        assertEquals(interval120Hz / 1_000_000_000f, steady120.deltaSeconds, 1e-4f)

        // Two dropped frames at 120 Hz advance by 2 integer VSync intervals.
        val skipped = computeChoreographerStep(
            frameTimeNanos = 1_016_700_000L,
            previousFrameTimeNanos = 1_000_000_000L,
            frameIntervalNanos = interval120Hz,
        )
        assertEquals(2, skipped.vsyncSteps)
        assertEquals((2 * interval120Hz) / 1_000_000_000f, skipped.deltaSeconds, 1e-4f)
    }

    @Test
    fun choreographerStepMaintainsInvariantAngularVelocityAcrossRefreshRates() {
        val clock60 = LiquidGlassVsyncClock()
        val clock120 = LiquidGlassVsyncClock()
        val interval60 = frameIntervalNanosFor(60f)
        val interval120 = frameIntervalNanosFor(120f)

        repeat(60) { i ->
            val t0 = (i + 1) * interval60
            val step = computeChoreographerStep(t0 + interval60, t0, interval60)
            clock60.advance(step.deltaSeconds)
        }
        repeat(120) { i ->
            val t0 = (i + 1) * interval120
            val step = computeChoreographerStep(t0 + interval120, t0, interval120)
            clock120.advance(step.deltaSeconds)
        }

        // After 1 second at either 60 Hz or 120 Hz, optical phase must match closely.
        assertTrue(kotlin.math.abs(clock60.phaseRadians - clock120.phaseRadians) < 0.002f)
    }
}
