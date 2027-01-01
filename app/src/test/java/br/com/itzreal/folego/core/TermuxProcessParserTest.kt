package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TermuxProcessParserTest {
    @Test fun filtersOtherUidsAndCommandArguments() {
        val raw = "USER PID %CPU RES NAME\nu0_a123 42 5.5 128M /bin/bash secret\nu0_a124 43 99 9M other"
        val result = TermuxProcessParser.parse(raw, 10123)
        assertEquals("bash • PID 42 • CPU 5.5% • RAM 128M", result)
        assertFalse(result.contains("secret"))
    }
    @Test fun rejectsNonAppUid() = assertEquals("", TermuxProcessParser.parse("shell 1 1 1M sh", 2000))
}
