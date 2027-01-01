package br.com.itzreal.folego.core

/** Aceita apenas métricas e nomes curtos, sem retornar argumentos de processos. */
object TermuxProcessParser {
    fun parse(output: String, uid: Int): String {
        val appId = uid % 100000
        if (appId !in 10000..19999) return ""
        val user = "u${uid / 100000}_a${appId - 10000}"
        return output.lineSequence().mapNotNull { line ->
            val fields = line.trim().split(Regex("\\s+"), limit = 6)
            if (fields.size < 5 || (fields[0] != user && fields[0] != uid.toString())) return@mapNotNull null
            val pid = fields[1].toIntOrNull() ?: return@mapNotNull null
            val cpu = fields[2].removeSuffix("%").replace(',', '.').toFloatOrNull() ?: return@mapNotNull null
            if (!cpu.isFinite() || cpu < 0) return@mapNotNull null
            val memory = fields[3].takeIf { it.matches(Regex("[0-9.]+[KMG]?[Bb]?", RegexOption.IGNORE_CASE)) } ?: return@mapNotNull null
            val name = fields[4].substringAfterLast('/').take(48).takeIf { it.matches(Regex("[A-Za-z0-9_.:-]+")) } ?: return@mapNotNull null
            "$name • PID $pid • CPU $cpu% • RAM $memory"
        }.take(15).joinToString("\n")
    }
}
