package br.com.itzreal.folego.core

import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkObservationTest {
    @Test fun countsValidationAndConnectionChanges() {
        val result = NetworkObservation.describe(listOf(NetworkSample("a", true), NetworkSample("a", false), NetworkSample("b", true)))
        assertTrue(result.contains("2 de 3"))
        assertTrue(result.contains("validação: 2"))
    }
    @Test fun noSamplesAreUnavailable() = assertTrue(NetworkObservation.describe(emptyList()).contains("Nenhuma"))
}
