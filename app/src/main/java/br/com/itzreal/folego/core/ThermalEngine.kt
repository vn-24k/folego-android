package br.com.itzreal.folego.core

import android.content.Context
import br.com.itzreal.folego.data.DeviceSnapshot
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.ThermalActionLevel
import br.com.itzreal.folego.data.ThermalRollbackSnapshot

data class ThermalEvaluationResult(
    val level: ThermalActionLevel,
    val actionTaken: String?,
    val restored: Boolean = false
)

/**
 * Motor térmico escalonado em 3 níveis com histerese e auto-reversão.
 * Garante que alterações de brilho, economia e taxa de atualização sejam restauradas ao esfriar.
 */
class ThermalEngine(
    private val context: Context,
    private val store: OptimizationStore
) {
    private val containment = ContainmentManager(context, store)

    fun evaluate(snapshot: DeviceSnapshot, slopeCPerMin: Float): ThermalEvaluationResult {
        if (!store.isAutoThermalEnabled()) {
            return ThermalEvaluationResult(ThermalActionLevel.COOL, null)
        }

        val now = System.currentTimeMillis()
        val temp = snapshot.batteryTempC
        val currentLevelCode = store.getActiveThermalLevel()

        val targetLevel = when {
            temp >= TEMP_LEVEL_3 -> ThermalActionLevel.LEVEL_3_EMERGENCY
            temp >= TEMP_LEVEL_2 -> ThermalActionLevel.LEVEL_2_REDUCE
            temp >= TEMP_LEVEL_1 || (temp >= 36.0f && slopeCPerMin >= FAST_RISE_SLOPE) ->
                ThermalActionLevel.LEVEL_1_CONTENTION
            temp < TEMP_RESTORE -> ThermalActionLevel.COOL
            else -> levelFromCode(currentLevelCode)
        }

        // Histerese de retorno ao normal
        if (targetLevel == ThermalActionLevel.COOL) {
            if (currentLevelCode == 0 && store.getThermalRollback() == null) {
                store.setCoolSinceTimestamp(0L)
                return ThermalEvaluationResult(ThermalActionLevel.COOL, null)
            }
            val coolSince = store.getCoolSinceTimestamp()
            if (coolSince == 0L) {
                store.setCoolSinceTimestamp(now)
                return ThermalEvaluationResult(levelFromCode(currentLevelCode), null)
            }
            if (now - coolSince >= COOL_HYSTERESIS_MS) {
                val restored = restoreThermalAdjustments()
                return ThermalEvaluationResult(
                    ThermalActionLevel.COOL,
                    if (restored) "Temperatura normalizada — ajustes restaurados." else null,
                    restored = restored
                )
            }
            return ThermalEvaluationResult(levelFromCode(currentLevelCode), null)
        } else {
            store.setCoolSinceTimestamp(0L)
        }

        // Evita repetir a mesma intervenção em ciclos seguidos
        if (targetLevel.code <= currentLevelCode) {
            return ThermalEvaluationResult(targetLevel, null)
        }

        val service = ShizukuBridge.getService(context) ?: return ThermalEvaluationResult(targetLevel, null)
        val actionNotes = mutableListOf<String>()

        when (targetLevel) {
            ThermalActionLevel.LEVEL_1_CONTENTION -> {
                val contained = containTopVillains(service, limit = 3, stopHeavy = false, reason = "Térmico Nível 1")
                if (contained > 0) {
                    actionNotes.add("$contained app(s) comilões contidos em 2º plano.")
                }
            }
            ThermalActionLevel.LEVEL_2_REDUCE -> {
                ensureRollbackSnapshotSaved(service, targetLevel.code)
                val contained = containTopVillains(service, limit = 5, stopHeavy = true, reason = "Térmico Nível 2")
                if (contained > 0) actionNotes.add("$contained vilão(ões) contido(s)/pausado(s).")
                if (runCatching { service.setLowPowerMode(true) }.getOrDefault(false)) {
                    actionNotes.add("economia de energia ativada.")
                }
                val currentBr = runCatching { service.getScreenBrightness() }.getOrDefault(-1)
                if (currentBr > BRIGHTNESS_LEVEL_2) {
                    if (runCatching { service.setScreenBrightness(BRIGHTNESS_LEVEL_2) }.getOrDefault(false)) {
                        actionNotes.add("brilho reduzido para 35%.")
                    }
                }
            }
            ThermalActionLevel.LEVEL_3_EMERGENCY -> {
                ensureRollbackSnapshotSaved(service, targetLevel.code)
                val contained = containTopVillains(service, limit = 8, stopHeavy = true, reason = "Térmico Crítico")
                if (contained > 0) actionNotes.add("$contained app(s) pausados.")
                runCatching { service.setLowPowerMode(true) }
                runCatching { service.setScreenBrightness(BRIGHTNESS_LEVEL_3) }
                val rr = runCatching { service.getPeakRefreshRate() }.getOrDefault(-1f)
                if (rr <= 0f || rr > 60.5f) {
                    if (runCatching { service.setPeakRefreshRate(60f) }.getOrDefault(false)) {
                        actionNotes.add("tela limitada a 60 Hz.")
                    }
                }
            }
            ThermalActionLevel.COOL -> Unit
        }

        store.setActiveThermalLevel(targetLevel.code)
        val existingSnap = store.getThermalRollback()
        if (existingSnap != null) {
            store.saveThermalRollback(existingSnap.copy(activeLevel = targetLevel.code))
        }

        return ThermalEvaluationResult(
            level = targetLevel,
            actionTaken = if (actionNotes.isNotEmpty()) actionNotes.joinToString(" ") else null
        )
    }

    fun restoreThermalAdjustments(): Boolean {
        val snap = store.getThermalRollback()
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1500L)
        var changed = false

        if (snap != null && service != null) {
            if (snap.savedBrightness > 0 || snap.savedBrightnessMode in 0..1) {
                if (runCatching {
                        service.restoreScreenBrightness(snap.savedBrightnessMode, snap.savedBrightness)
                    }.getOrDefault(false)
                ) {
                    changed = true
                }
            }
            if (runCatching { service.setLowPowerMode(snap.savedLowPower) }.getOrDefault(false)) {
                changed = true
            }
            if (snap.savedRefreshRate >= 0f) {
                if (runCatching { service.setPeakRefreshRate(snap.savedRefreshRate) }.getOrDefault(false)) {
                    changed = true
                }
            }
        }

        store.saveThermalRollback(null)
        store.setActiveThermalLevel(0)
        store.setCoolSinceTimestamp(0L)
        return changed || snap != null
    }

    private fun ensureRollbackSnapshotSaved(
        service: br.com.itzreal.folego.shizuku.IShellService,
        level: Int
    ) {
        if (store.getThermalRollback() != null) return
        val br = runCatching { service.getScreenBrightness() }.getOrDefault(-1)
        val brm = runCatching { service.getScreenBrightnessMode() }.getOrDefault(-1)
        val lp = runCatching { service.isLowPowerMode() }.getOrDefault(false)
        val rr = runCatching { service.getPeakRefreshRate() }.getOrDefault(-1f)
        store.saveThermalRollback(
            ThermalRollbackSnapshot(
                activeLevel = level,
                savedBrightness = br,
                savedBrightnessMode = brm,
                savedLowPower = lp,
                savedRefreshRate = rr,
                savedAtMs = System.currentTimeMillis()
            )
        )
    }

    private fun containTopVillains(
        service: br.com.itzreal.folego.shizuku.IShellService,
        limit: Int,
        stopHeavy: Boolean,
        reason: String
    ): Int {
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        val containedSet = containment.getContainedPackageNames()
        val raw = runCatching { service.getProcessMetricsCsv() }.getOrDefault("")
        val metrics = SystemDiagnostics.parseProcessMetrics(context, raw, protectedSet, containedSet)
        val targets = metrics
            .filter { !it.isProtected && (it.cpuPercent >= 0.8f || it.rssMb >= 100f) }
            .take(limit)

        var affected = 0
        for (item in targets) {
            val ok = containment.containPackage(item.packageName, suspendAlso = false, reason = reason)
            val stopped = if (stopHeavy) {
                runCatching { service.forceStopPackage(item.packageName) }.getOrDefault(false)
            } else false
            if (ok || stopped) affected++
        }
        return affected
    }

    companion object {
        const val TEMP_LEVEL_1 = 38.0f
        const val TEMP_LEVEL_2 = 40.0f
        const val TEMP_LEVEL_3 = 42.0f
        const val TEMP_RESTORE = 37.0f
        private const val FAST_RISE_SLOPE = 1.2f
        private const val COOL_HYSTERESIS_MS = 2L * 60L * 1000L
        private const val BRIGHTNESS_LEVEL_2 = 90
        private const val BRIGHTNESS_LEVEL_3 = 64

        fun levelFromCode(code: Int): ThermalActionLevel =
            ThermalActionLevel.values().firstOrNull { it.code == code } ?: ThermalActionLevel.COOL
    }
}
