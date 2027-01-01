package br.com.itzreal.folego.core

/** A failed or unrecognized query must never be treated as a restorable default. */
object AppOpReadParser {
    private val operation = Regex("(?im)^\\s*RUN_ANY_IN_BACKGROUND:\\s*(allow|ignore|deny|default|foreground)\\b")
    fun parse(exitCode: Int, output: String): String {
        if (exitCode != 0) return ""
        val text = output.trim()
        if (text.matches(Regex("(?is)^No operations\\.(?:\\s+Default mode:\\s*(?:allow|ignore|deny|default|foreground))?\\s*$"))) return "default"
        return operation.find(text)?.groupValues?.get(1)?.lowercase().orEmpty()
    }
}
