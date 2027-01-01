package br.com.itzreal.folego.core

data class NetworkSample(val identity: String?, val validated: Boolean)

object NetworkObservation {
    fun describe(samples: List<NetworkSample>): String {
        if (samples.isEmpty()) return "Nenhuma observação disponível."
        val validated = samples.count { it.validated }
        val changes = samples.zipWithNext().count { (a, b) -> a.identity != b.identity || a.validated != b.validated }
        return "Internet validada pelo Android em $validated de ${samples.size} verificações. Mudanças de rede ou validação: $changes. O período observado é curto e não mede latência ou velocidade."
    }
}
