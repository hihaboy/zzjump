package com.jumptool.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionMetricsTest {

    @Test
    fun estimateCalories_handlesZeroNegativeAndTypicalSessions() {
        assertEquals(0, estimateCalories(durationMs = 0L, weightKg = 60f))
        assertEquals(0, estimateCalories(durationMs = -5_000L, weightKg = 60f))
        // MET=12 × (1/60 h) × 60 kg = 12 kcal
        assertEquals(12, estimateCalories(durationMs = 60_000L, weightKg = 60f))
        // MET=12 × 0.5 h × 70 kg = 420 kcal
        assertEquals(420, estimateCalories(durationMs = 1_800_000L, weightKg = 70f))
    }

    @Test
    fun estimateAvgSpeed_handlesBoundaryAndTypicalRates() {
        assertEquals(0, estimateAvgSpeed(jumpCount = 100, durationMs = 0L))
        assertEquals(0, estimateAvgSpeed(jumpCount = 100, durationMs = -1000L))
        assertEquals(0, estimateAvgSpeed(jumpCount = -5, durationMs = 60_000L))
        assertEquals(180, estimateAvgSpeed(jumpCount = 180, durationMs = 60_000L))
        assertEquals(180, estimateAvgSpeed(jumpCount = 90, durationMs = 30_000L))
    }
}
