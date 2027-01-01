package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AppOpReadParserTest {
    @Test fun acceptsExplicitModesAndNoOperations() {
        assertEquals("allow", AppOpReadParser.parse(0, "RUN_ANY_IN_BACKGROUND: allow; time=+1s"))
        assertEquals("ignore", AppOpReadParser.parse(0, "  RUN_ANY_IN_BACKGROUND: ignore"))
        assertEquals("deny", AppOpReadParser.parse(0, "RUN_ANY_IN_BACKGROUND: deny"))
        assertEquals("default", AppOpReadParser.parse(0, "No operations."))
        assertEquals("default", AppOpReadParser.parse(0, "No operations.\nDefault mode: allow"))
    }
    @Test fun rejectsErrorsAndUnrelatedOutput() {
        assertEquals("", AppOpReadParser.parse(1, "No operations."))
        assertEquals("", AppOpReadParser.parse(0, "No operations.\nPermission denied"))
        assertEquals("", AppOpReadParser.parse(0, "Permission denied"))
        assertEquals("", AppOpReadParser.parse(0, "OTHER: allow"))
        assertEquals("", AppOpReadParser.parse(0, ""))
    }
}
