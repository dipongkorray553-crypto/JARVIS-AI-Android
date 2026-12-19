package com.jarvisai.assistant

import com.jarvisai.assistant.ui.components.DisplayRefreshRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayRefreshRateTest {

    @Test
    fun refreshRatesSnapToSupportedBuckets() {
        assertEquals(60, DisplayRefreshRate.bucket(59.94f))
        assertEquals(60, DisplayRefreshRate.bucket(60f))
        assertEquals(90, DisplayRefreshRate.bucket(89.9f))
        assertEquals(120, DisplayRefreshRate.bucket(120f))
        assertEquals(144, DisplayRefreshRate.bucket(143.9f))
        assertEquals(60, DisplayRefreshRate.bucket(0f))
    }

    @Test
    fun frameIntervalFollowsBucket() {
        assertEquals(16L, DisplayRefreshRate.frameIntervalMillis(60))
        assertEquals(11L, DisplayRefreshRate.frameIntervalMillis(90))
        assertEquals(8L, DisplayRefreshRate.frameIntervalMillis(120))
        assertEquals(6L, DisplayRefreshRate.frameIntervalMillis(144))
        // Invalid input falls back to the 60 Hz bucket, never below 6 ms.
        assertEquals(16L, DisplayRefreshRate.frameIntervalMillis(0))
        assertTrue(DisplayRefreshRate.frameIntervalMillis(-5) >= 6L)
    }

    @Test
    fun rotationStepKeepsConstantSpeed() {
        val at60 = DisplayRefreshRate.rotationStep(1000L, 16L)
        val at144 = DisplayRefreshRate.rotationStep(1000L, 6L)
        assertEquals(5.76f, at60, 0.01f)
        assertEquals(2.16f, at144, 0.01f)
        assertEquals(0f, DisplayRefreshRate.rotationStep(0L, 16L), 0f)
    }

    @Test
    fun budgetsScaleWithRefreshRateAndLowPower() {
        assertEquals(8, DisplayRefreshRate.particleBudget(60, lowPower = false))
        assertEquals(14, DisplayRefreshRate.particleBudget(144, lowPower = false))
        assertEquals(4, DisplayRefreshRate.particleBudget(144, lowPower = true))
        assertEquals(1, DisplayRefreshRate.ringBudget(60, lowPower = false))
        assertEquals(2, DisplayRefreshRate.ringBudget(120, lowPower = false))
        assertEquals(1, DisplayRefreshRate.ringBudget(144, lowPower = true))
    }

    @Test
    fun supportedModesAreDescendingAndIncludeAllFallbacks() {
        assertEquals(listOf(144, 120, 90, 60), DisplayRefreshRate.SUPPORTED_HZ)
        assertTrue(DisplayRefreshRate.SUPPORTED_HZ.zipWithNext().all { (a, b) -> a > b })
    }
}
