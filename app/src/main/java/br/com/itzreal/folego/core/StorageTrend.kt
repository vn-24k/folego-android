package br.com.itzreal.folego.core

object StorageTrend {
    fun daysRemaining(olderTime: Long, olderBytes: Long, now: Long, currentBytes: Long, count: Int): Double? {
        val days = (now - olderTime) / 86_400_000.0
        val used = olderBytes - currentBytes
        if (count < 3 || days < 1.0 || used <= 0 || currentBytes <= 0) return null
        return currentBytes / (used / days)
    }
}
