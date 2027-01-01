package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ThermalDiagnosticsTest {
    @Test fun unavailableReadingsAreNotReportedAsNormal() {
        val d = SystemDiagnostics.parseThermalDiagnostics("Permission denied", "Suspend Blockers: size=3")
        assertEquals(-1, d.throttlingLevel)
        assertEquals("Indisponível", d.throttlingLabel)
        assertEquals(-1, d.activeWakelocksCount)
    }
    @Test fun parsesExplicitValues() {
        val d = SystemDiagnostics.parseThermalDiagnostics("Thermal Status: 0", "Wake Locks: size=2")
        assertEquals(0, d.throttlingLevel)
        assertEquals("Sem limitação", d.throttlingLabel)
        assertEquals(2, d.activeWakelocksCount)
    }
}
