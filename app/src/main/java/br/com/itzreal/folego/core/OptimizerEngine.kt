package br.com.itzreal.folego.core

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import br.com.itzreal.folego.data.OptimizationRecord
import br.com.itzreal.folego.data.OptimizationReport
import br.com.itzreal.folego.data.OptimizationStore

class OptimizerEngine(
    private val context: Context,
    private val store: OptimizationStore
) {

    fun runFullBoost(onProgress: (String) -> Unit = {}): OptimizationReport {
        val before = DeviceTelemetry.captureSnapshot(context)
        val steps = mutableListOf<String>()
        val stoppedLabels = mutableListOf<String>()
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1800L)
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        var appliedAnim: Float? = null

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

        onProgress("Encerrando apps pesados fora da proteção...")
        val candidatePackages = collectStoppablePackages(service, protectedSet)
        if (service != null && candidatePackages.isNotEmpty()) {
            val pm = context.packageManager
            for (pkg in candidatePackages) {
                val ok = runCatching { service.forceStopPackage(pkg) }.getOrDefault(false)
                if (ok) {
                    stoppedLabels.add(appLabel(pm, pkg))
                }
            }
            if (stoppedLabels.isNotEmpty()) {
                steps.add("${stoppedLabels.size} app(s) em segundo plano encerrados com segurança.")
            } else {
                steps.add("Nenhum app pesado fora da lista protegida precisou ser encerrado.")
            }
        } else {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            candidatePackages.forEach { pkg ->
                runCatching { am?.killBackgroundProcesses(pkg) }
            }
            steps.add("Sinal padrão de alívio enviado aos processos ociosos (sem Modo Turbo o Android limita o corte real).")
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
            onProgress("Temperatura alta detectada — ativando alívio...")
            val savedPower = runCatching { service.setLowPowerMode(true) }.getOrDefault(false)
            if (savedPower) {
                steps.add("Economia de energia ativada para reduzir aquecimento.")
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
            title = if (service != null) "Otimização Turbo" else "Otimização Padrão",
            usedTurbo = service != null,
            steps = steps,
            stoppedApps = stoppedLabels,
            freedRamMb = freedRamMb,
            freedStorageMb = freedStorageMb,
            tempBeforeC = before.batteryTempC,
            tempAfterC = after.batteryTempC,
            animationScaleApplied = appliedAnim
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
        val steps = mutableListOf<String>()

        val candidates = collectStoppablePackages(service, protectedSet)
        if (service != null) {
            val pm = context.packageManager
            for (pkg in candidates) {
                if (runCatching { service.forceStopPackage(pkg) }.getOrDefault(false)) {
                    stoppedLabels.add(appLabel(pm, pkg))
                }
            }
            if (stoppedLabels.isNotEmpty()) {
                steps.add("${stoppedLabels.size} app(s) pausados para aliviar o processador.")
            }
            if (runCatching { service.setLowPowerMode(true) }.getOrDefault(false)) {
                steps.add("Economia de energia ativada para reduzir o calor gerado.")
            }
            if (runCatching { service.setScreenBrightness(75) }.getOrDefault(false)) {
                steps.add("Brilho reduzido para 30% (a tela é uma das maiores fontes de calor).")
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
            animationScaleApplied = null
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

    private fun collectStoppablePackages(
        service: br.com.itzreal.folego.shizuku.IShellService?,
        protectedSet: Set<String>
    ): List<String> {
        val pm = context.packageManager
        val running = if (service != null) {
            runCatching { service.getRunningUserPackages() }
                .getOrDefault("")
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        } else emptySet()

        if (running.isNotEmpty()) {
            return running.filter { pkg ->
                !ProtectedApps.isProtected(pkg, protectedSet) && isUserInstalled(pm, pkg)
            }
        }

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

    private fun appLabel(pm: PackageManager, pkg: String): String {
        return runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    private fun clearOwnCache(): Boolean {
        return runCatching {
            context.cacheDir?.deleteRecursively() ?: false
        }.getOrDefault(false)
    }

    private fun persistReport(report: OptimizationReport) {
        val summaryParts = mutableListOf<String>()
        if (report.stoppedApps.isNotEmpty()) summaryParts.add("${report.stoppedApps.size} app(s) pausados")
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
