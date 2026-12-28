package br.com.itzreal.folego.core

enum class DeviceAdvice { UNKNOWN, NORMAL, WARM, HOT, MEMORY, PRESSURE }

// PSI avg10 is the percentage of time tasks stalled for memory over ten seconds.
// Use it as a prompt to investigate, never as authority to stop an app.
fun advise(temp: Float, threshold: Float, lowMemory: Boolean, psi: Float?): DeviceAdvice = when {
    temp >= threshold -> DeviceAdvice.HOT
    lowMemory -> DeviceAdvice.MEMORY
    temp >= threshold - 2f -> DeviceAdvice.WARM
    psi != null && psi in 10f..100f -> DeviceAdvice.PRESSURE
    !temp.isFinite() || temp <= 0f -> DeviceAdvice.UNKNOWN
    else -> DeviceAdvice.NORMAL
}
