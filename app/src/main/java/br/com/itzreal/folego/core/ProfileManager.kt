package br.com.itzreal.folego.core

import android.content.Context
import br.com.itzreal.folego.data.AppProfile
import br.com.itzreal.folego.data.OptimizationRecord
import br.com.itzreal.folego.data.OptimizationReport
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.ProfileRollbackSnapshot

import br.com.itzreal.folego.shizuku.IShellService

internal object DeviceAdjustmentLock

internal fun IShellService.restoreSettings(br: Int, mode: Int, power: Boolean, rate: Float): Boolean {
    val brightnessOk = runCatching { restoreScreenBrightness(mode, br) }.getOrDefault(false)
    val powerOk = runCatching { setLowPowerMode(power) }.getOrDefault(false)
    val rateOk = runCatching { setPeakRefreshRate(rate) }.getOrDefault(false)
    return brightnessOk && powerOk && rateOk
}

class ProfileManager(
    private val context: Context,
    private val store: OptimizationStore
) {
    private val containment = ContainmentManager(context, store)
    private val profileReasons = setOf("Modo Jogo", "Modo Frio/Carga")

    fun activateProfile(
        target: AppProfile,
        onProgress: (String) -> Unit = {}
    ): OptimizationReport = synchronized(DeviceAdjustmentLock) {
        val before = DeviceTelemetry.captureSnapshot(context)
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1800L)
        fun blocked(message: String) = OptimizationReport(
            "Perfil não aplicado", service != null, listOf(message), emptyList(), 0L, 0L,
            before.batteryTempC, before.batteryTempC, null
        )
        if (service == null) return blocked("Conecte o Shizuku e tente novamente. Os ajustes salvos foram preservados.")
        val steps = mutableListOf<String>()
        val containedLabels = mutableListOf<String>()
        val stoppedLabels = mutableListOf<String>()
        var scale: Float? = null
        if (target != AppProfile.RESCUE) {
            if (store.getThermalRollback() != null) {
                return blocked("Proteção térmica ativa. Aguarde o resfriamento ou restaure os ajustes térmicos.")
            }
            if (target == AppProfile.GAME && before.batteryTempC >= ThermalEngine.TEMP_LEVEL_2) {
                return blocked("A bateria está quente. Aguarde o resfriamento antes de ativar o perfil.")
            }
            if (store.getProfileRollback() != null) {
                onProgress("Restaurando o perfil anterior…")
                if (!restoreProfileRollback(service)) {
                    return blocked("Restauração incompleta. Reconecte o Shizuku e tente novamente.")
                }
                steps.add("Ajustes do perfil anterior restaurados.")
            }
        }

        when (target) {
            AppProfile.DAILY -> {
                val preferred = store.getPreferredAnimationScale()
                if (runCatching { service.setAnimationScale(preferred) }.getOrDefault(false)) {
                    scale = preferred
                    steps.add("Fluidez ajustada para ${OptimizerEngine.formatScale(preferred)}.")
                } else steps.add("Não foi possível ajustar as animações.")
                store.setActiveProfile(target)
            }
            AppProfile.GAME, AppProfile.COOL_CHARGE -> {
                onProgress("Salvando ajustes atuais…")
                val snap = runCatching {
                    ProfileRollbackSnapshot(target.id, service.getScreenBrightness(),
                        service.getScreenBrightnessMode(), service.isLowPowerMode(),
                        service.getPeakRefreshRate(), System.currentTimeMillis())
                }.getOrNull() ?: return blocked("Não foi possível ler os ajustes do aparelho.")
                if (snap.savedBrightness !in 0..255 || snap.savedBrightnessMode !in 0..1 ||
                    !snap.savedRefreshRate.isFinite() || snap.savedRefreshRate < 0f) {
                    return blocked("O Android não informou todos os ajustes necessários para restaurar a tela.")
                }
                store.saveProfileRollback(snap)
                val cool = target == AppProfile.COOL_CHARGE
                val hz = if (cool) 60f else store.getPreferredGameRefreshRate()
                val applied = runCatching {
                    service.setPeakRefreshRate(hz) &&
                        (!cool || snap.savedBrightness <= 64 || service.setScreenBrightness(64))
                }.getOrDefault(false)
                if (!applied) {
                    return blocked(if (restoreProfileRollback(service)) "O Android recusou um ajuste. Configuração anterior restaurada."
                        else "Restauração pendente. Reconecte o Shizuku e volte ao Dia a Dia.")
                }
                store.setActiveProfile(target)
                steps.add(if (hz == 0f) "Taxa automática solicitada." else "Limite solicitado de ${hz.toInt()} Hz.")
                if (cool && snap.savedBrightness > 64) steps.add("Brilho reduzido para 25%.")
                if (!runCatching { service.setLowPowerMode(cool) }.getOrDefault(false)) {
                    steps.add("O Android não confirmou a mudança na economia de energia.")
                } else steps.add(if (cool) "Economia de energia ativa." else "Economia de energia desativada.")
            }
            AppProfile.RESCUE -> Unit // Intervenção pontual, mantém o perfil atual.
        }

        if (target != AppProfile.DAILY) {
            onProgress("Analisando consumo em segundo plano…")
            val protectedSet = ProtectedApps.getOrInitProtected(context, store) + store.getFavoritePackages()
            val raw = runCatching { service.getProcessMetricsCsv() }.getOrDefault("")
            val candidates = SystemDiagnostics.parseProcessMetrics(
                context, raw, protectedSet, containment.getContainedPackageNames()
            ).filter { !it.isProtected && !it.isContained && it.packageName !in protectedSet &&
                (it.rssMb >= 80f || it.cpuPercent >= 0.5f) }
                .distinctBy { it.packageName }
                .take(when (target) {
                    AppProfile.GAME -> 8
                    AppProfile.COOL_CHARGE -> 6
                    else -> 10
                })
            for (m in candidates) {
                if (target == AppProfile.RESCUE) {
                    if (runCatching { service.forceStopPackage(m.packageName) }.getOrDefault(false)) {
                        stoppedLabels.add(m.label)
                    }
                } else {
                    val reason = if (target == AppProfile.GAME) "Modo Jogo" else "Modo Frio/Carga"
                    if (containment.containPackage(m.packageName, reason = reason)) containedLabels.add(m.label)
                }
            }
            if (raw.isBlank()) steps.add("Leitura de processos indisponível.")
            else if (candidates.isEmpty()) steps.add("Nenhum app elegível com consumo alto.")
            if (target == AppProfile.RESCUE) steps.add("${stoppedLabels.size} app(s) encerrado(s).")
            else steps.add("${containedLabels.size} app(s) com atividade em segundo plano limitada.")
        }
        val after = DeviceTelemetry.captureSnapshot(context)
        val freedRamMb = ((after.ramAvailableBytes - before.ramAvailableBytes) / (1024L * 1024L)).coerceAtLeast(0L)
        if (target == AppProfile.RESCUE) {
            steps.add("RAM disponível: ${before.ramAvailableBytes / 1048576} → ${after.ramAvailableBytes / 1048576} MB.")
            if (before.swapTotalMb > 0L && after.swapTotalMb > 0L) {
                steps.add("Swap em uso: ${before.swapUsedMb} → ${after.swapUsedMb} MB.")
            }
        }
        val report = OptimizationReport("Modo ${target.label}", true, steps, stoppedLabels,
            freedRamMb, 0L, before.batteryTempC, after.batteryTempC, scale, containedLabels)
        persist(report)
        report
    }

    fun restoreProfileRollback(service: IShellService?): Boolean = synchronized(DeviceAdjustmentLock) {
        val snap = store.getProfileRollback() ?: return false
        if (service == null || store.getThermalRollback() != null) return false
        val settingsOk = service.restoreSettings(snap.savedBrightness, snap.savedBrightnessMode,
            snap.savedLowPower, snap.savedRefreshRate)
        val appsOk = store.getContainmentStates().values.filter { it.reason in profileReasons }
            .map { containment.restorePackage(it.packageName) }.all { it }
        if (!settingsOk || !appsOk) return false
        store.setActiveProfile(AppProfile.DAILY)
        store.saveProfileRollback(null)
        true
    }

    private fun persist(report: OptimizationReport) {
        val parts = mutableListOf<String>()
        if (report.containedApps.isNotEmpty()) parts.add("${report.containedApps.size} contido(s)")
        if (report.stoppedApps.isNotEmpty()) parts.add("${report.stoppedApps.size} pausado(s)")
        if (report.freedRamMb > 0L) parts.add("+${report.freedRamMb} MB RAM")
        if (report.freedStorageMb > 0L) parts.add("+${report.freedStorageMb} MB livres")
        val summary = if (parts.isNotEmpty()) parts.joinToString(" • ") else report.steps.firstOrNull().orEmpty()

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
}
