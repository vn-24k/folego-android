package br.com.itzreal.folego.core

object BatteryUseParser {
    private val entry = Regex("^\\s*Uid\\s+(?:u(\\d+)a(\\d+)|(\\d+)):\\s*([0-9]+(?:\\.[0-9]+)?)", RegexOption.IGNORE_CASE)
    fun parse(raw: String): String {
        val section = raw.substringAfter("Estimated power use (mAh):", "")
        if (section.isEmpty()) return ""
        var foundEntry = false
        return section.lineSequence().take(500).takeWhile { line ->
            if (line.isBlank() && foundEntry) false
            else if (line.isNotEmpty() && !line.first().isWhitespace()) false
            else {
                if (entry.containsMatchIn(line)) foundEntry = true
                true
            }
        }.mapNotNull { line ->
            val m = entry.find(line) ?: return@mapNotNull null
            val user = m.groupValues[1].toIntOrNull()
            val app = m.groupValues[2].toIntOrNull()
            val uid = if (user != null && app != null && user <= 100 && app < 10000) user * 100000 + 10000 + app else m.groupValues[3].toIntOrNull()
            val value = m.groupValues[4].toDoubleOrNull()
            if (uid == null || uid < 10000 || value == null || !value.isFinite() || value < 0) null else uid to value
        }.sortedByDescending { it.second }.take(30).joinToString("\n") { "${it.first}|${it.second}" }
    }
}
