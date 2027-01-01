package br.com.itzreal.folego.core

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import br.com.itzreal.folego.data.AppEntry
import br.com.itzreal.folego.data.DeviceSnapshot
import br.com.itzreal.folego.data.ProcessMetric
import java.util.Locale

object DeviceTelemetry {

    fun captureSnapshot(context: Context): DeviceSnapshot {
        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (level in 0..scale && scale > 0) (level * 100) / scale else -1

        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = rawTemp / 10f

        val rawVoltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val voltageV = rawVoltage / 1000f

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargeSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Tomada"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Sem fio"
            else -> if (batteryIntent == null) "Indisponível" else if (isCharging) "Carregando" else "Bateria"
        }

        val healthInt = batteryIntent?.getIntExtra(
            BatteryManager.EXTRA_HEALTH,
            BatteryManager.BATTERY_HEALTH_UNKNOWN
        ) ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthText = when (healthInt) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Boa"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Desgastada"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensão"
            BatteryManager.BATTERY_HEALTH_COLD -> "Fria"
            else -> "Indisponível"
        }

        val tech = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty()
            .ifBlank { "Não informada" }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = if (rawCurrent != null && rawCurrent != Int.MIN_VALUE && rawCurrent != 0) {
            rawCurrent / 1000 // Android informa esta propriedade em microampères.
        } else null

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalStorage = statFs.totalBytes
        val freeStorage = statFs.availableBytes

        val pressure = SystemDiagnostics.readLocalMemoryPressure()

        return DeviceSnapshot(
            timestampMs = System.currentTimeMillis(),
            batteryTempC = tempC,
            batteryLevel = batteryPercent,
            isCharging = isCharging,
            chargeSource = chargeSource,
            batteryVoltageV = voltageV,
            batteryHealth = healthText,
            batteryTech = tech,
            currentMa = currentMa,
            ramTotalBytes = memInfo.totalMem,
            ramAvailableBytes = memInfo.availMem,
            isLowMemory = memInfo.lowMemory,
            storageTotalBytes = totalStorage,
            storageFreeBytes = freeStorage,
            swapTotalMb = pressure.swapTotalMb,
            swapUsedMb = pressure.swapUsedMb,
            psiSomeAvg10 = pressure.psiSomeAvg10
        )
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getRecentUsageMinutesMap(context: Context, lookbackHours: Int = 6): Map<String, Long> {
        if (!hasUsageStatsPermission(context)) return emptyMap()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()
        val end = System.currentTimeMillis()
        val start = end - lookbackHours * 60L * 60L * 1000L
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
        }.getOrNull() ?: return emptyMap()

        val result = mutableMapOf<String, Long>()
        for (item in stats) {
            val mins = item.totalTimeInForeground / 60_000L
            if (mins > 0L) {
                result[item.packageName] = maxOf(result[item.packageName] ?: 0L, mins)
            }
        }
        return result
    }

    fun getInstalledUserApps(
        context: Context,
        protectedSet: Set<String>,
        runningSet: Set<String>,
        metricsMap: Map<String, ProcessMetric> = emptyMap(),
        containedSet: Set<String> = emptySet(),
        suspendedSet: Set<String> = emptySet(),
        favoritesSet: Set<String> = emptySet(),
        pendingArtSet: Set<String> = emptySet()
    ): List<AppEntry> {
        val pm = context.packageManager
        val usageMap = getRecentUsageMinutesMap(context)
        val apps = runCatching {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = pm.queryIntentActivities(launcherIntent, 0)
            .map { it.activityInfo.packageName }
            .toSet()

        return apps
            .filter { info ->
                val isUser = (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                    (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                isUser && info.packageName in launchable && !ProtectedApps.isHardBlocked(info.packageName)
            }
            .map { info ->
                val label = runCatching { pm.getApplicationLabel(info).toString() }
                    .getOrDefault(info.packageName)
                val metric = metricsMap[info.packageName]
                AppEntry(
                    packageName = info.packageName,
                    label = label,
                    isProtected = info.packageName in protectedSet,
                    isRunning = info.packageName in runningSet || metric != null,
                    recentForegroundMinutes = usageMap[info.packageName] ?: 0L,
                    cpuPercent = metric?.cpuPercent ?: 0f,
                    rssMb = metric?.rssMb ?: 0f,
                    isContained = info.packageName in containedSet,
                    isSuspended = info.packageName in suspendedSet,
                    isFavorite = info.packageName in favoritesSet,
                    needsArtCompile = info.packageName in pendingArtSet
                )
            }
            .sortedWith(
                compareByDescending<AppEntry> { it.isFavorite }
                    .thenByDescending { it.cpuPercent * 12f + it.rssMb }
                    .thenByDescending { it.isRunning }
                    .thenByDescending { it.recentForegroundMinutes }
                    .thenBy { it.label.lowercase(Locale.getDefault()) }
            )
    }

    fun readCurrentAnimationScale(context: Context): Float {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
        }.getOrDefault(1.0f)
    }

    fun formatBytesCompact(bytes: Long): String {
        val value = bytes.coerceAtLeast(0)
        return when {
            value >= 1024L * 1024 * 1024 -> String.format(Locale("pt", "BR"), "%.1f GB", value / 1073741824.0)
            value >= 1024L * 1024 -> String.format(Locale("pt", "BR"), "%.1f MB", value / 1048576.0)
            value >= 1024 -> String.format(Locale("pt", "BR"), "%.1f KB", value / 1024.0)
            else -> "$value B"
        }
    }

    fun formatMb(mb: Long): String {
        return if (mb >= 1024L) {
            String.format(Locale("pt", "BR"), "%.1f GB", mb / 1024.0)
        } else {
            "$mb MB"
        }
    }

    fun formatTemp(tempC: Float): String {
        return String.format(Locale("pt", "BR"), "%.1f °C", tempC)
    }

    fun thermalLabel(tempC: Float): String = when {
        tempC <= 0f -> "Sem dado"
        tempC >= 42.0f -> "Crítico"
        tempC >= 40.0f -> "Quente"
        tempC >= 38.0f -> "Aquecendo"
        tempC >= 36.0f -> "Morno"
        else -> "Fresco"
    }
}
