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
    val storageFreeBytes: Long
) {
    val ramUsedBytes: Long
        get() = (ramTotalBytes - ramAvailableBytes).coerceAtLeast(0L)

    val ramUsedPercent: Int
        get() = if (ramTotalBytes > 0L) {
            ((ramUsedBytes * 100L) / ramTotalBytes).toInt().coerceIn(0, 100)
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
    val animationScaleApplied: Float?
)

data class AppEntry(
    val packageName: String,
    val label: String,
    val isProtected: Boolean,
    val isRunning: Boolean,
    val recentForegroundMinutes: Long
)

enum class TurboStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_NEEDED,
    CONNECTING,
    READY
}
