package br.com.itzreal.folego.core

import br.com.itzreal.folego.data.TempSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThermalForecastTest {
    @Test fun extrapolatesOnlyWithSufficientRecentRisingSamples() {
        val samples = listOf(TempSample(60_000, 37f), TempSample(90_000, 37.5f), TempSample(120_000, 38f))
        assertEquals(3, ThermalForecast.minutesToThreshold(samples, 41f, 120_000))
        assertNull(ThermalForecast.minutesToThreshold(samples.take(2), 41f, 120_000))
        assertNull(ThermalForecast.minutesToThreshold(samples, 41f, 300_001))
        assertNull(ThermalForecast.minutesToThreshold(samples, 38f, 120_000))
    }
    @Test fun avoidsPredictionsForStableOrFallingReadings() {
        val samples = listOf(TempSample(60_000, 38f), TempSample(90_000, 37.9f), TempSample(120_000, 37.8f))
        assertNull(ThermalForecast.minutesToThreshold(samples, 41f, 120_000))
    }
}
