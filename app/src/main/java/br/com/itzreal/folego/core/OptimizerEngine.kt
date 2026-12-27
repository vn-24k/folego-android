package br.com.itzreal.folego.core

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import br.com.itzreal.folego.data.OptimizationRecord
import br.com.itzreal.folego.data.OptimizationReport
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.ProcessMetric
import br.com.itzreal.folego.data.ThermalDiagnostics

class OptimizerEngine(
    private val context: Context,
    private val store: OptimizationStore
) {
    val containment = ContainmentManager(context, store)
    val thermal = ThermalEngine(context, store)

    fun runFullBoost(onProgress: (String) -> Unit = {}): OptimizationReport {
        val before = DeviceTelemetry.captureSnapshot(context)
        val steps = mutableListOf<String>()
        val stoppedLabels = mutableListOf<String>()
        val containedLabels = mutableListOf<String>()
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1800L)
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        var appliedAnim: Float? = null

        onProgress("Analisando vilões de CPU, RAM e Swap...")
        val pressureRaw = if (service != null) {
            runCatching { service.getMemoryPressureRaw() }.getOrDefault("")
        } else ""
        val pressure = SystemDiagnostics.parseMemoryPressureRaw(pressureRaw)
        val swapHigh = pressure.swapTotalMb > 0L &&
            (pressure.swapUsedMb * 100L / pressure.swapTotalMb) >= 70L

        onProgress("Limpando cache temporário...")
        val ownCacheCleared = clearOwnCache()
        if (service != null) {
            val trimmed = runCatching { service.trimCaches() }.getOrDefault(false)
            if (trimmed) {
                steps.add("Cache global do sistema limpo sem apagar dados pessoais.")
            } else if (ownCacheCleared) {
                steps.add("Cache local liberado (o Android bloqueou a limpeza global neste aparelho).")
            }
        } else if (ownCacheCleared) {
            steps.add("Cache local limpo (ative o Modo Turbo para limpar o cache de todos os apps).")
        }

        onProgress("Contendo vilões reais em segundo plano...")
        if (service != null) {
            val pm = context.packageManager
            val containedSet = containment.getContainedPackageNames()
            val metricsRaw = runCatching { service.getProcessMetricsCsv() }.getOrDefault("")
            val metrics = SystemDiagnostics.parseProcessMetrics(context, metricsRaw, protectedSet, containedSet)

            val villains = metrics.filter { !it.isProtected }
            val heavyThresholdCpu = if (swapHigh || before.batteryTempC >= 39.0f) 0.5f else 1.5f
            val heavyThresholdRam = if (swapHigh || before.batteryTempC >= 39.0f) 90f else 130f

            val targetsToContain = villains.take(5)
            for (item in targetsToContain) {
                if (containment.containPackage(item.packageName, suspendAlso = false, reason = "Otimização inteligente")) {
                    containedLabels.add(item.label)
                }
                val isHeavy = item.cpuPercent >= heavyThresholdCpu || item.rssMb >= heavyThresholdRam
                if (isHeavy && runCatching { service.forceStopPackage(item.packageName) }.getOrDefault(false)) {
                    stoppedLabels.add(item.label)
                }
            }

            if (containedLabels.isNotEmpty()) {
                steps.add("${containedLabels.size} vilão(ões) contido(s) no Android (bucket restricted + fundo bloqueado).")
            }
            if (stoppedLabels.isNotEmpty()) {
                steps.add("${stoppedLabels.size} app(s) com alto consumo encerrado(s) agora.")
            }
            if (containedLabels.isEmpty() && stoppedLabels.isEmpty()) {
                steps.add("Nenhum vilão fora da proteção precisou ser encerrado — aparelho já está equilibrado.")
            }
            if (swapHigh) {
                val pct = pressure.swapUsedMb * 100L / pressure.swapTotalMb
                steps.add("Atenção: Swap/ZRAM estava em $pct% (${DeviceTelemetry.formatMb(pressure.swapUsedMb)} em uso).")
            }
        } else {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val recent = collectRecentPackages(protectedSet)
            recent.forEach { pkg -> runCatching { am?.killBackgroundProcesses(pkg) } }
            steps.add("Sinal padrão enviado aos processos ociosos (ative o Modo Turbo para conter vilões reais).")
        }

        val targetScale = store.getPreferredAnimationScale()
        if (service != null) {
            onProgress("Ajustando fluidez do sistema...")
            val currentScale = runCatching { service.getAnimationScale() }.getOrDefault(1.0f)
            if (kotlin.math.abs(currentScale - targetScale) > 0.05f) {
                val ok = runCatching { service.setAnimationScale(targetScale) }.getOrDefault(false)
                if (ok) {
                    appliedAnim = targetScale
                    steps.add("Animações ajustadas para ${formatScale(targetScale)} para resposta mais rápida.")
                }
            } else {
                appliedAnim = currentScale
                steps.add("Fluidez já está configurada em ${formatScale(currentScale)}.")
            }
        }

        if (before.batteryTempC >= 39.0f && service != null) {
            onProgress("Temperatura elevada — acionando motor térmico...")
            val slope = SystemDiagnostics.computeTempSlopeCPerMin(store.getTempSamples())
            val eval = thermal.evaluate(before, slope)
            if (!eval.actionTaken.isNullOrBlank()) {
                steps.add("Térmico (${eval.level.label}): ${eval.actionTaken}")
            }
        }

        System.gc()
        runCatching { Thread.sleep(650) }
        val after = DeviceTelemetry.captureSnapshot(context)

        val freedRamMb = ((after.ramAvailableBytes - before.ramAvailableBytes) / (1024L * 1024L))
            .coerceAtLeast(0L)
        val freedStorageMb = ((after.storageFreeBytes - before.storageFreeBytes) / (1024L * 1024L))
            .coerceAtLeast(0L)

        val report = OptimizationReport(
            title = if (service != null) "Otimização Inteligente" else "Otimização Padrão",
            usedTurbo = service != null,
            steps = steps,
            stoppedApps = stoppedLabels,
            freedRamMb = freedRamMb,
            freedStorageMb = freedStorageMb,
            tempBeforeC = before.batteryTempC,
            tempAfterC = after.batteryTempC,
            animationScaleApplied = appliedAnim,
            containedApps = containedLabels
        )
        persistReport(report)
        return report
    }

    fun runCacheOnly(): OptimizationReport {
        val before = DeviceTelemetry.captureSnapshot(context)
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1500L)
        val steps = mutableListOf<String>()
        clearOwnCache()

        if (service != null) {
            val ok = runCatching { service.trimCaches() }.getOrDefault(false)
            if (ok) {
                steps.add("Limpeza global de caches solicitada ao Android.")
            } else {
                steps.add("O sistema não reportou limpeza adicional de cache agora.")
            }
        } else {
            steps.add("Ative o Modo Turbo (Shizuku) para limpar o cache dos demais aplicativos com 1 toque.")
        }

        runCatching { Thread.sleep(650) }
        val after = DeviceTelemetry.captureSnapshot(context)
        val freedStorageMb = ((after.storageFreeBytes - before.storageFreeBytes) / (1024L * 1024L))
            .coerceAtLeast(0L)

        val report = OptimizationReport(
            title = "Limpeza de cache",
            usedTurbo = service != null,
            steps = steps,
            stoppedApps = emptyList(),
            freedRamMb = 0L,
            freedStorageMb = freedStorageMb,
            tempBeforeC = before.batteryTempC,
            tempAfterC = after.batteryTempC,
            animationScaleApplied = null
        )
        persistReport(report)
        return report
    }

    fun runThermalRelief(): OptimizationReport {
        val before = DeviceTelemetry.captureSnapshot(context)
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1500L)
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        val stoppedLabels = mutableListOf<String>()
        val containedLabels = mutableListOf<String>()
        val steps = mutableListOf<String>()

        if (service != null) {
            val containedSet = containment.getContainedPackageNames()
            val metricsRaw = runCatching { service.getProcessMetricsCsv() }.getOrDefault("")
            val villains = SystemDiagnostics.parseProcessMetrics(context, metricsRaw, protectedSet, containedSet)
                .filter { !it.isProtected && (it.cpuPercent >= 0.5f || it.rssMb >= 90f) }
                .take(8)

            for (item in villains) {
                if (containment.containPackage(item.packageName, suspendAlso = false, reason = "Alívio térmico manual")) {
                    containedLabels.add(item.label)
                }
                if (runCatching { service.forceStopPackage(item.packageName) }.getOrDefault(false)) {
                    stoppedLabels.add(item.label)
                }
            }
            if (containedLabels.isNotEmpty()) {
                steps.add("${containedLabels.size} vilão(ões) contido(s) em segundo plano.")
            }
            if (stoppedLabels.isNotEmpty()) {
                steps.add("${stoppedLabels.size} app(s) pesados pausados para aliviar o processador.")
            }
            if (runCatching { service.setLowPowerMode(true) }.getOrDefault(false)) {
                steps.add("Economia de energia ativada para reduzir o calor gerado.")
            }
            if (runCatching { service.setScreenBrightness(75) }.getOrDefault(false)) {
                steps.add("Brilho reduzido para 30% (a tela é uma das maiores fontes de calor).")
            }
            val rr = runCatching { service.getPeakRefreshRate() }.getOrDefault(-1f)
            if (rr <= 0f || rr > 60.5f) {
                if (runCatching { service.setPeakRefreshRate(60f) }.getOrDefault(false)) {
                    steps.add("Taxa de atualização limitada a 60 Hz para poupar GPU e calor.")
                }
            }
        } else if (Settings.System.canWrite(context)) {
            runCatching {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    75
                )
                steps.add("Brilho reduzido para 30% para ajudar no resfriamento.")
            }
        } else {
            steps.add("Ative o Modo Turbo ou a permissão de brilho para automatizar o resfriamento.")
        }

        steps.add("Deixe o aparelho em repouso por 2 a 3 minutos longe do sol e sem carregar.")
        runCatching { Thread.sleep(500) }
        val after = DeviceTelemetry.captureSnapshot(context)
        val freedRamMb = ((after.ramAvailableBytes - before.ramAvailableBytes) / (1024L * 1024L))
            .coerceAtLeast(0L)

        val report = OptimizationReport(
            title = "Alívio térmico",
            usedTurbo = service != null,
            steps = steps,
            stoppedApps = stoppedLabels,
            freedRamMb = freedRamMb,
            freedStorageMb = 0L,
            tempBeforeC = before.batteryTempC,
            tempAfterC = after.batteryTempC,
            animationScaleApplied = null,
            containedApps = containedLabels
        )
        persistReport(report)
        return report
    }

    fun applyAnimationScale(scale: Float): Boolean {
        store.setPreferredAnimationScale(scale)
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1500L) ?: return false
        return runCatching { service.setAnimationScale(scale) }.getOrDefault(false)
    }

    fun runDexoptOptimization(): OptimizationReport {
        val before = DeviceTelemetry.captureSnapshot(context)
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1800L)
        val steps = mutableListOf<String>()

        if (service != null) {
            val result = runCatching { service.runBgDexopt() }.getOrDefault("Falha ao iniciar.")
            steps.add("Otimização nativa do Android (ART) concluída: $result")
        } else {
            steps.add("Otimização ART exige o Modo Turbo (Shizuku) ativo.")
        }

        val after = DeviceTelemetry.captureSnapshot(context)
        val report = OptimizationReport(
            title = "Otimização de apps (ART)",
            usedTurbo = service != null,
            steps = steps,
            stoppedApps = emptyList(),
            freedRamMb = 0L,
            freedStorageMb = 0L,
            tempBeforeC = before.batteryTempC,
            tempAfterC = after.batteryTempC,
            animationScaleApplied = null
        )
        persistReport(report)
        return report
    }

    fun forceStopSingleApp(packageName: String): Boolean {
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        if (ProtectedApps.isProtected(packageName, protectedSet)) return false
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1500L) ?: return false
        return runCatching { service.forceStopPackage(packageName) }.getOrDefault(false)
    }

    fun containSingleApp(packageName: String, suspendAlso: Boolean = false): Boolean {
        return containment.containPackage(
            packageName = packageName,
            suspendAlso = suspendAlso,
            reason = "Contenção manual"
        )
    }

    fun restoreSingleApp(packageName: String): Boolean {
        return containment.restorePackage(packageName)
    }

    fun restoreAllAppsAndThermal(): Pair<Int, Boolean> {
        val restoredApps = containment.restoreAll()
        val restoredThermal = thermal.restoreThermalAdjustments()
        return restoredApps to restoredThermal
    }

    fun fetchProcessMetrics(): List<ProcessMetric> {
        val service = ShizukuBridge.getService(context) ?: return emptyList()
        val raw = runCatching { service.getProcessMetricsCsv() }.getOrDefault("")
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        val containedSet = containment.getContainedPackageNames()
        return SystemDiagnostics.parseProcessMetrics(context, raw, protectedSet, containedSet)
    }

    fun fetchThermalDiagnostics(): ThermalDiagnostics? {
        val service = ShizukuBridge.getService(context) ?: return null
        val thermalRaw = runCatching { service.getThermalSummary() }.getOrDefault("")
        val wakelocksRaw = runCatching { service.getWakelocksSummary() }.getOrDefault("")
        if (thermalRaw.isBlank() && wakelocksRaw.isBlank()) return null
        return SystemDiagnostics.parseThermalDiagnostics(thermalRaw, wakelocksRaw)
    }

    fun fetchSuspendedPackages(): Set<String> {
        val service = ShizukuBridge.getService(context) ?: return emptySet()
        val raw = runCatching { service.getSuspendedPackages() }.getOrDefault("")
        if (raw.isBlank()) return emptySet()
        return raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun getRunningUserPackages(): Set<String> {
        val service = ShizukuBridge.getService(context) ?: return emptySet()
        val raw = runCatching { service.getRunningUserPackages() }.getOrDefault("")
        if (raw.isBlank()) return emptySet()
        val pm = context.packageManager
        return raw.lineSequence()
            .map { it.trim() }
            .filter { pkg ->
                pkg.isNotEmpty() && isUserInstalled(pm, pkg) && !ProtectedApps.isHardBlocked(pkg)
            }
            .toSet()
    }

    private fun collectRecentPackages(protectedSet: Set<String>): List<String> {
        val pm = context.packageManager
        val recent = DeviceTelemetry.getRecentUsageMinutesMap(context, lookbackHours = 4).keys
        return recent.filter { pkg ->
            !ProtectedApps.isProtected(pkg, protectedSet) && isUserInstalled(pm, pkg)
        }
    }

    private fun isUserInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrDefault(false)
    }

    private fun clearOwnCache(): Boolean {
        return runCatching {
            context.cacheDir?.deleteRecursively() ?: false
        }.getOrDefault(false)
    }

    private fun persistReport(report: OptimizationReport) {
        val summaryParts = mutableListOf<String>()
        if (report.containedApps.isNotEmpty()) summaryParts.add("${report.containedApps.size} contido(s)")
        if (report.stoppedApps.isNotEmpty()) summaryParts.add("${report.stoppedApps.size} pausado(s)")
        if (report.freedRamMb > 0L) summaryParts.add("+${report.freedRamMb} MB RAM")
        if (report.freedStorageMb > 0L) summaryParts.add("+${report.freedStorageMb} MB livres")
        if (report.animationScaleApplied != null) {
            summaryParts.add("fluidez ${formatScale(report.animationScaleApplied)}")
        }
        val summary = if (summaryParts.isNotEmpty()) {
            summaryParts.joinToString(" • ")
        } else {
            report.steps.firstOrNull().orEmpty().ifBlank { "Ciclo concluído." }
        }

        store.addRecord(
            OptimizationRecord(
                id = System.currentTimeMillis(),
                timestampMs = System.currentTimeMillis(),
                title = report.title,
                usedTurbo = report.usedTurbo,
                summary = summary,
                freedRamMb = report.freedRamMb,
                freedStorageMb = report.freedStorageMb,
                stoppedAppsCount = report.stoppedApps.size,
                tempBeforeC = report.tempBeforeC,
                tempAfterC = report.tempAfterC,
                animationScaleApplied = report.animationScaleApplied
            )
        )
    }

    companion object {
        fun formatScale(scale: Float): String = when {
            scale <= 0.05f -> "0x"
            kotlin.math.abs(scale - 0.5f) < 0.05f -> "0.5x"
            else -> String.format(java.util.Locale("pt", "BR"), "%.1fx", scale)
        }
    }
}
