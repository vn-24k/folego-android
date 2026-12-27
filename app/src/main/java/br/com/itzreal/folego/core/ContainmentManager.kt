package br.com.itzreal.folego.core

import android.content.Context
import br.com.itzreal.folego.data.ContainmentState
import br.com.itzreal.folego.data.OptimizationStore

/**
 * Contenção persistente e reversível de apps em segundo plano via Shizuku.
 * Salva o estado original antes de aplicar restrições para permitir rollback exato.
 */
class ContainmentManager(
    private val context: Context,
    private val store: OptimizationStore
) {

    fun containPackage(
        packageName: String,
        suspendAlso: Boolean = false,
        reason: String = "Contenção manual"
    ): Boolean {
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        if (ProtectedApps.isProtected(packageName, protectedSet)) return false

        val service = ShizukuBridge.awaitService(context, timeoutMs = 1600L) ?: return false

        val existing = store.getContainmentStates()[packageName]
        val prevBucket = existing?.previousBucket ?: runCatching {
            normalizeBucket(service.getStandbyBucket(packageName))
        }.getOrDefault("active")
        val prevBgOp = existing?.previousBgOp ?: runCatching {
            val raw = service.getRunAnyInBackground(packageName)
            if (raw.isBlank() || raw == "default") "allow" else raw
        }.getOrDefault("allow")
        val wasSuspended = existing?.wasSuspended ?: false

        val bucketOk = runCatching { service.setStandbyBucket(packageName, "restricted") }.getOrDefault(false)
        val bgOk = runCatching { service.setRunAnyInBackground(packageName, "ignore") }.getOrDefault(false)
        val suspendOk = if (suspendAlso) {
            runCatching { service.setPackageSuspended(packageName, true) }.getOrDefault(false)
        } else {
            existing?.isSuspendedNow ?: false
        }

        if (bucketOk || bgOk || suspendOk) {
            store.saveContainmentState(
                ContainmentState(
                    packageName = packageName,
                    previousBucket = prevBucket,
                    previousBgOp = prevBgOp,
                    wasSuspended = wasSuspended,
                    isSuspendedNow = suspendOk,
                    appliedAtMs = System.currentTimeMillis(),
                    reason = reason
                )
            )
            return true
        }
        return false
    }

    fun restorePackage(packageName: String): Boolean {
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1600L) ?: return false
        val saved = store.getContainmentStates()[packageName]

        val targetBucket = saved?.previousBucket ?: "active"
        val targetBgOp = saved?.previousBgOp ?: "allow"
        val shouldUnsuspend = saved?.let { it.isSuspendedNow && !it.wasSuspended } ?: true

        val bOk = runCatching { service.setStandbyBucket(packageName, targetBucket) }.getOrDefault(false)
        val bgOk = runCatching { service.setRunAnyInBackground(packageName, targetBgOp) }.getOrDefault(false)
        val uOk = if (shouldUnsuspend) {
            runCatching { service.setPackageSuspended(packageName, false) }.getOrDefault(false)
        } else true

        if (bOk || bgOk || uOk) {
            store.removeContainmentState(packageName)
            return true
        }
        return false
    }

    fun restoreAll(): Int {
        val saved = store.getContainmentStates().values.toList()
        if (saved.isEmpty()) return 0
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1800L) ?: return 0
        var restored = 0
        for (st in saved) {
            val bOk = runCatching { service.setStandbyBucket(st.packageName, st.previousBucket) }.getOrDefault(false)
            val bgOk = runCatching { service.setRunAnyInBackground(st.packageName, st.previousBgOp) }.getOrDefault(false)
            val uOk = if (st.isSuspendedNow && !st.wasSuspended) {
                runCatching { service.setPackageSuspended(st.packageName, false) }.getOrDefault(false)
            } else true
            if (bOk || bgOk || uOk) {
                store.removeContainmentState(st.packageName)
                restored++
            }
        }
        return restored
    }

    fun getContainedPackageNames(): Set<String> = store.getContainmentStates().keys

    private fun normalizeBucket(raw: String): String {
        val trimmed = raw.trim().lowercase()
        return when (trimmed) {
            "10", "active" -> "active"
            "20", "working_set" -> "working_set"
            "30", "frequent" -> "frequent"
            "40", "rare" -> "rare"
            "45", "restricted" -> "restricted"
            else -> "active"
        }
    }
}
