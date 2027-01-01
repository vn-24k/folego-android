package br.com.itzreal.folego.core

data class CpuCounters(val total: Long, val idle: Long)

object CpuSampler {
    fun parse(line: String): CpuCounters? {
        val fields = line.trim().split(Regex("\\s+"))
        if (fields.firstOrNull() != "cpu" || fields.size < 5) return null
        // guest and guest_nice are already included in user and nice.
        val values = fields.drop(1).take(8).map { it.toLongOrNull() ?: return null }
        if (values.any { it < 0 }) return null
        return CpuCounters(values.sum(), values[3] + (values.getOrNull(4) ?: 0))
    }
    fun usage(previous: CpuCounters, current: CpuCounters): Double? {
        val total = current.total - previous.total
        val idle = current.idle - previous.idle
        if (total <= 0 || idle < 0 || idle > total) return null
        return 100.0 * (total - idle) / total
    }
}
