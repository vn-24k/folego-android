package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryUseParserTest {
    @Test fun parsesOnlyUidEstimatesInPowerSection() {
        val raw = "Uid u0a3: 999\nEstimated power use (mAh):\n  Capacity: 4000\n  Uid u0a23: 4.2\n  Uid 10024: 8.0\n"
        assertEquals("10024|8.0\n10023|4.2", BatteryUseParser.parse(raw))
    }
    @Test fun ignoresEntriesInFollowingSections() {
        val raw = "Estimated power use (mAh):\n  Uid u0a23: 4.2\n\nAnother section:\n  Uid u0a24: 55\n"
        assertEquals("10023|4.2", BatteryUseParser.parse(raw))
    }
    @Test fun missingSectionIsUnavailable() = assertEquals("", BatteryUseParser.parse("Uid u0a3: 2"))
}
