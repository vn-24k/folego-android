package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StandbyBucketTest {
    @Test fun parsesAndroidNumericAndNamedStates() {
        assertEquals("active", StandbyBucket.parse("10\n"))
        assertEquals("working_set", StandbyBucket.parse("WORKING_SET"))
        assertEquals("restricted", StandbyBucket.parse("45"))
    }
    @Test fun rejectsErrorsAndUnrecognizedStates() {
        assertNull(StandbyBucket.parse("Security exception"))
        assertNull(StandbyBucket.parse("50"))
        assertNull(StandbyBucket.parse(""))
    }
}
