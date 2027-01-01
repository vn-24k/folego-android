package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageTrendTest {
    @Test fun estimatesFromAtLeastThreeReadingsOverOneDay() {
        assertEquals(8.0, StorageTrend.daysRemaining(0, 1000, 172800000, 800, 3)!!, 0.001)
    }
    @Test fun declinesWhenThereIsNotEnoughEvidence() {
        assertNull(StorageTrend.daysRemaining(0, 1000, 3600000, 900, 3))
        assertNull(StorageTrend.daysRemaining(0, 1000, 172800000, 1100, 3))
        assertNull(StorageTrend.daysRemaining(0, 1000, 172800000, 900, 2))
    }
}
