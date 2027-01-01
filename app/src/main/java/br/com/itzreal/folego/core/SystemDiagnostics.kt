package br.com.itzreal.folego.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import br.com.itzreal.folego.data.ProcessMetric
import br.com.itzreal.folego.data.TempSample
import br.com.itzreal.folego.data.ThermalDiagnostics
import br.com.itzreal.folego.data.ThermalZoneReading
import java.io.File
import java.util.Locale

data class MemoryPressureInfo(
    val swapTotalMb: Long = 0L,
    val swapUsedMb: Long = 0L,
    val psiSomeAvg10: Float? = null
)

object SystemDiagnostics {

    private val THERMAL_STATUS_REGEX = Regex("Thermal Status:\\s*(\\d+)")
    private val TEMP_ENTRY_REGEX = Regex(
        "Temperature\\{mValue=([\\-0-9.]+),\\s*mType=(\\d+),\\s*mName=([^,]+),\\s*mStatus=(\\d+)\\}"
    )
    private val PSI_AVG10_REGEX = Regex("some\\s+avg10=([0-9.]+)")
    private val WAKELOCK_COUNT_REGEX = Regex("Wake Locks:\\s*size=(\\d+)", RegexOption.IGNORE_CASE)
    private val WAKELOCK_LINE_REGEX = Regex("PARTIAL_WAKE_LOCK\\s+'([^']+)'")

    /**
     * Lê Swap/ZRAM e PSI diretamente de /proc quando acessível (funciona mesmo sem Shizuku).
     */
    fun readLocalMemoryPressure(): MemoryPressureInfo {
        var swapTotalKb = 0L
        var swapFreeKb = 0L
        runCatching {
            val file = File("/proc/meminfo")
            if (file.canRead()) {
                file.useLines { lines ->
                    lines.forEach { line ->
                        when {
                            line.startsWith("SwapTotal:") -> swapTotalKb = extractKb(line)
                            line.startsWith("SwapFree:") -> swapFreeKb = extractKb(line)
                        }
                    }
                }
            }
        }

        val psiSome = runCatching {
            val psiFile = File("/proc/pressure/memory")
            if (psiFile.canRead()) {
                val content = psiFile.readText()
                PSI_AVG10_REGEX.find(content)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            } else null
        }.getOrNull()

        val swapTotalMb = (swapTotalKb / 1024L).coerceAtLeast(0L)
        val swapUsedMb = ((swapTotalKb - swapFreeKb) / 1024L).coerceAtLeast(0L)
        return MemoryPressureInfo(swapTotalMb = swapTotalMb, swapUsedMb = swapUsedMb, psiSomeAvg10 = psiSome)
    }

    fun parseMemoryPressureRaw(raw: String): MemoryPressureInfo {
        if (raw.isBlank()) return readLocalMemoryPressure()
        var swapTotalKb = 0L
        var swapFreeKb = 0L
        var psiSome: Float? = null
        raw.lineSequence().forEach { line ->
            when {
                line.startsWith("SwapTotal:") -> swapTotalKb = extractKb(line)
                line.startsWith("SwapFree:") -> swapFreeKb = extractKb(line)
                line.startsWith("some ") -> {
                    psiSome = PSI_AVG10_REGEX.find(line)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                }
            }
        }
        return MemoryPressureInfo(
            swapTotalMb = (swapTotalKb / 1024L).coerceAtLeast(0L),
            swapUsedMb = ((swapTotalKb - swapFreeKb) / 1024L).coerceAtLeast(0L),
            psiSomeAvg10 = psiSome
        )
    }

    fun parseThermalDiagnostics(thermalRaw: String, wakelocksRaw: String): ThermalDiagnostics {
        val statusCode = THERMAL_STATUS_REGEX.find(thermalRaw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
        val throttlingLabel = when (statusCode) {
            0 -> "Sem limitação"
            1 -> "Leve"
            2 -> "Moderada"
            3 -> "Severa"
            4 -> "Crítica"
            5 -> "Emergência"
            6 -> "Desligamento"
            else -> "Indisponível"
        }

        val zones = mutableListOf<ThermalZoneReading>()
        val seen = mutableSetOf<String>()
        TEMP_ENTRY_REGEX.findAll(thermalRaw).forEach { match ->
            val value = match.groupValues[1].toFloatOrNull() ?: return@forEach
            val typeInt = match.groupValues[2].toIntOrNull() ?: -1
            val name = match.groupValues[3].trim()
            if (value <= 0f || value > 130f) return@forEach
            val typeLabel = thermalTypeLabel(typeInt)
            val key = "$typeLabel:$name"
            if (seen.add(key)) {
                zones.add(ThermalZoneReading(type = typeLabel, name = name, tempC = value))
            }
        }

        val sortedZones = zones.sortedByDescending { it.tempC }.take(6)

        val countMatch = WAKELOCK_COUNT_REGEX.find(wakelocksRaw)
        val count = countMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
        val highlights = WAKELOCK_LINE_REGEX.findAll(wakelocksRaw)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(4)
            .toList()

        return ThermalDiagnostics(
            throttlingLevel = statusCode,
            throttlingLabel = throttlingLabel,
            zones = sortedZones,
            activeWakelocksCount = count,
            wakelockHighlights = highlights
        )
    }

    fun parseProcessMetrics(
        context: Context,
        rawCsv: String,
        protectedSet: Set<String>,
        containedSet: Set<String>
    ): List<ProcessMetric> {
        if (rawCsv.isBlank()) return emptyList()
        val pm = context.packageManager
        val list = mutableListOf<ProcessMetric>()
        rawCsv.lineSequence().forEach { line ->
            val parts = line.trim().split('|')
            if (parts.size < 3) return@forEach
            val pkg = parts[0].trim()
            if (pkg.isBlank() || ProtectedApps.isHardBlocked(pkg)) return@forEach
            if (!isUserInstalled(pm, pkg)) return@forEach
            val cpu = parts[1].replace(',', '.').toFloatOrNull() ?: 0f
            val rss = parts[2].replace(',', '.').toFloatOrNull() ?: 0f
            val label = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
            list.add(
                ProcessMetric(
                    packageName = pkg,
                    label = label,
                    cpuPercent = cpu,
                    rssMb = rss,
                    isProtected = ProtectedApps.isProtected(pkg, protectedSet),
                    isContained = pkg in containedSet
                )
            )
        }
        return list.sortedByDescending { it.impactScore }
    }

    /**
     * Calcula variação de temperatura em °C/min usando amostras recentes (últimos ~5 min).
     */
    fun computeTempSlopeCPerMin(samples: List<TempSample>, nowMs: Long = System.currentTimeMillis()): Float? {
        val valid = samples.filter { it.tempC.isFinite() && it.tempC > 0f && it.timestampMs in 1..nowMs }
        val latest = valid.maxByOrNull { it.timestampMs } ?: return null
        if (nowMs - latest.timestampMs > 120_000L) return null
        val cutoff = latest.timestampMs - 5L * 60L * 1000L
        val older = valid.filter { it.timestampMs >= cutoff && latest.timestampMs - it.timestampMs >= 20_000L }
            .minByOrNull { it.timestampMs } ?: return null
        val dtMin = (latest.timestampMs - older.timestampMs) / 60_000f
        return (latest.tempC - older.tempC) / dtMin
    }

    fun formatSlope(slopeCPerMin: Float?): String {
        if (slopeCPerMin == null || !slopeCPerMin.isFinite()) return "Aguardando leituras"
        val abs = kotlin.math.abs(slopeCPerMin)
        if (abs < 0.08f) return "Estável"
        val sign = if (slopeCPerMin > 0f) "+" else ""
        return String.format(Locale("pt", "BR"), "%s%.1f °C/min", sign, slopeCPerMin)
    }

    private fun isUserInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrDefault(false)
    }

    private fun extractKb(line: String): Long {
        return line.substringAfter(':').trim().substringBefore(' ').toLongOrNull() ?: 0L
    }

    private fun thermalTypeLabel(type: Int): String = when (type) {
        0 -> "CPU"
        1 -> "GPU"
        2 -> "Bateria"
        3 -> "Pele"
        4 -> "USB"
        5 -> "PA"
        9 -> "NPU"
        else -> "Sensor"
    }
}
