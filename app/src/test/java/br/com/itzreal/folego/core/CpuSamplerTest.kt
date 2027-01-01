package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CpuSamplerTest {
    @Test fun measuresChangeAcrossSamples() {
        val start = CpuSampler.parse("cpu 100 10 30 800 20 3 4 1 20 1")!!
        val end = CpuSampler.parse("cpu 120 10 40 860 30 3 4 1 25 1")!!
        assertEquals(30.0, CpuSampler.usage(start, end)!!, 0.001)
    }
    @Test fun rejectsReversedOrMalformedCounters() {
        assertNull(CpuSampler.parse("cpu broken"))
        assertNull(CpuSampler.usage(CpuCounters(100, 80), CpuCounters(90, 70)))
    }
}
