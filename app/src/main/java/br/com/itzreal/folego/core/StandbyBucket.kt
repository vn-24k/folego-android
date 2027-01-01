package br.com.itzreal.folego.core

object StandbyBucket {
    fun parse(raw: String): String? = when (raw.trim().lowercase()) {
        "10", "active" -> "active"
        "20", "working_set" -> "working_set"
        "30", "frequent" -> "frequent"
        "40", "rare" -> "rare"
        "45", "restricted" -> "restricted"
        else -> null
    }
}
