package br.com.itzreal.folego.core

import br.com.itzreal.folego.data.TempSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TemperatureTrendTest {
    @Test fun needsTwoRecentValidSamples() {
        assertNull(SystemDiagnostics.computeTempSlopeCPerMin(emptyList(), 200_000))
        assertNull(SystemDiagnostics.computeTempSlopeCPerMin(listOf(TempSample(20_000, 37f)), 200_000))
        assertNull(SystemDiagnostics.computeTempSlopeCPerMin(listOf(TempSample(10_000, 37f), TempSample(40_000, 38f)), 200_000))
        assertEquals("Aguardando leituras", SystemDiagnostics.formatSlope(null))
    }
    @Test fun computesSortedRecentReadings() {
        val samples = listOf(TempSample(120_000, 39f), TempSample(60_000, 38f), TempSample(100_000, 0f))
        assertEquals(1f, SystemDiagnostics.computeTempSlopeCPerMin(samples, 120_000)!!, 0.001f)
    }
}
