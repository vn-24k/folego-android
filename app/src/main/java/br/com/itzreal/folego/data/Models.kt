package br.com.itzreal.folego.data

data class DeviceSnapshot(
    val timestampMs: Long,
    val batteryTempC: Float,
    val batteryLevel: Int,
    val isCharging: Boolean,
    val chargeSource: String,
    val batteryVoltageV: Float,
    val batteryHealth: String,
    val batteryTech: String,
    val currentMa: Int?,
    val ramTotalBytes: Long,
    val ramAvailableBytes: Long,
    val isLowMemory: Boolean,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
    val swapTotalMb: Long = 0L,
    val swapUsedMb: Long = 0L,
    val psiSomeAvg10: Float? = null
) {
    val ramUsedBytes: Long
        get() = (ramTotalBytes - ramAvailableBytes).coerceAtLeast(0L)

    val ramUsedPercent: Int
        get() = if (ramTotalBytes > 0L) {
            ((ramUsedBytes * 100L) / ramTotalBytes).toInt().coerceIn(0, 100)
        } else 0

    val swapUsedPercent: Int
        get() = if (swapTotalMb > 0L) {
            ((swapUsedMb * 100L) / swapTotalMb).toInt().coerceIn(0, 100)
        } else 0

    val storageUsedPercent: Int
        get() = if (storageTotalBytes > 0L) {
            (((storageTotalBytes - storageFreeBytes).coerceAtLeast(0L) * 100L) / storageTotalBytes)
                .toInt().coerceIn(0, 100)
        } else 0
}

data class TempSample(
    val timestampMs: Long,
    val tempC: Float
)

data class OptimizationRecord(
    val id: Long,
    val timestampMs: Long,
    val title: String,
    val usedTurbo: Boolean,
    val summary: String,
    val freedRamMb: Long,
    val freedStorageMb: Long,
    val stoppedAppsCount: Int,
    val tempBeforeC: Float,
    val tempAfterC: Float,
    val animationScaleApplied: Float?
)

data class OptimizationReport(
    val title: String,
    val usedTurbo: Boolean,
    val steps: List<String>,
    val stoppedApps: List<String>,
    val freedRamMb: Long,
    val freedStorageMb: Long,
    val tempBeforeC: Float,
    val tempAfterC: Float,
    val animationScaleApplied: Float?,
    val containedApps: List<String> = emptyList()
)

data class ProcessMetric(
    val packageName: String,
    val label: String,
    val cpuPercent: Float,
    val rssMb: Float,
    val isProtected: Boolean = false,
    val isContained: Boolean = false
) {
    val impactScore: Float
        get() = cpuPercent * 12f + rssMb
}

data class ThermalZoneReading(
    val type: String,
    val name: String,
    val tempC: Float
)

data class ThermalDiagnostics(
    val throttlingLevel: Int,
    val throttlingLabel: String,
    val zones: List<ThermalZoneReading>,
    val activeWakelocksCount: Int,
    val wakelockHighlights: List<String>
)

data class ContainmentState(
    val packageName: String,
    val previousBucket: String,
    val previousBgOp: String,
    val wasSuspended: Boolean,
    val isSuspendedNow: Boolean,
    val appliedAtMs: Long,
    val reason: String
)

data class ThermalRollbackSnapshot(
    val activeLevel: Int,
    val savedBrightness: Int,
    val savedBrightnessMode: Int,
    val savedLowPower: Boolean,
    val savedRefreshRate: Float,
    val savedAtMs: Long
)

data class ProfileRollbackSnapshot(
    val profileId: String,
    val savedBrightness: Int,
    val savedBrightnessMode: Int,
    val savedLowPower: Boolean,
    val savedRefreshRate: Float,
    val savedAtMs: Long
)

enum class AppProfile(val id: String, val label: String, val subtitle: String) {
    DAILY("daily", "Dia a Dia", "Equilíbrio e fluidez"),
    GAME("game", "Perfil anterior", "Configuração preservada"),
    COOL_CHARGE("cool_charge", "Frio / Carga", "Baixo calor e carga"),
    RESCUE("rescue", "Resgate RAM", "Alívio de Swap/ZRAM");

    companion object {
        fun fromId(id: String?): AppProfile =
            values().firstOrNull { it.id == id } ?: DAILY
    }
}

enum class ThermalActionLevel(val code: Int, val label: String) {
    COOL(0, "Normal"),
    LEVEL_1_CONTENTION(1, "Nível 1 • Contenção"),
    LEVEL_2_REDUCE(2, "Nível 2 • Alívio"),
    LEVEL_3_EMERGENCY(3, "Nível 3 • Crítico")
}

data class AppEntry(
    val packageName: String,
    val label: String,
    val isProtected: Boolean,
    val isRunning: Boolean,
    val recentForegroundMinutes: Long,
    val cpuPercent: Float = 0f,
    val rssMb: Float = 0f,
    val isContained: Boolean = false,
    val isSuspended: Boolean = false,
    val isFavorite: Boolean = false,
    val needsArtCompile: Boolean = false
)

enum class TurboStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_NEEDED,
    CONNECTING,
    READY
}
