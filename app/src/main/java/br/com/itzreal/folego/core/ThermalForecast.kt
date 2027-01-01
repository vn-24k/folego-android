package br.com.itzreal.folego.core

import br.com.itzreal.folego.data.TempSample
import kotlin.math.ceil

/** Extrapolação curta, calculada sob demanda a partir de medições recentes. */
object ThermalForecast {
    fun minutesToThreshold(samples: List<TempSample>, threshold: Float, nowMs: Long): Int? {
        if (!threshold.isFinite() || threshold <= 0f) return null
        val recent = samples.filter { it.tempC.isFinite() && it.tempC > 0 && it.timestampMs in (nowMs - 300_000L)..nowMs }
            .sortedBy { it.timestampMs }
        if (recent.size < 3) return null
        val latest = recent.last()
        if (nowMs - latest.timestampMs > 120_000L || latest.tempC >= threshold) return null
        val first = recent.first()
        val elapsed = latest.timestampMs - first.timestampMs
        if (elapsed < 60_000L) return null
        val rate = (latest.tempC - first.tempC) / (elapsed / 60_000f)
        if (!rate.isFinite() || rate < 0.1f) return null
        val minutes = (threshold - latest.tempC) / rate
        if (!minutes.isFinite() || minutes > 60f || minutes <= 0f) return null
        return ceil(minutes.toDouble()).toInt().coerceAtLeast(1)
    }
}
