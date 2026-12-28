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

    private companion object { val lock = Any() }

    fun containPackage(
        packageName: String,
        suspendAlso: Boolean = false,
        reason: String = "Contenção manual"
    ): Boolean = synchronized(lock) {
        val protectedSet = ProtectedApps.getOrInitProtected(context, store)
        if (ProtectedApps.isProtected(packageName, protectedSet)) return false

        val service = ShizukuBridge.awaitService(context, timeoutMs = 1600L) ?: return false

        val existing = store.getContainmentStates()[packageName]
        if (existing != null && (!suspendAlso || existing.isSuspendedNow)) return false
        val prevBucket = existing?.previousBucket ?: runCatching {
            normalizeBucket(service.getStandbyBucket(packageName))
        }.getOrNull() ?: return false
        val prevBgOp = existing?.previousBgOp ?: runCatching {
            service.getRunAnyInBackground(packageName)
        }.getOrNull()?.takeIf { it in setOf("default", "allow", "ignore") } ?: return false
        val wasSuspended = existing?.wasSuspended ?: if (suspendAlso) {
            runCatching { context.packageManager.isPackageSuspended(packageName) }.getOrNull() ?: return false
        } else false
        if (wasSuspended) return false
        val original = ContainmentState(packageName, prevBucket, prevBgOp, wasSuspended,
            false, System.currentTimeMillis(), existing?.reason ?: reason)
        store.saveContainmentState(original)

        val bucketOk = runCatching { service.setStandbyBucket(packageName, "restricted") }.getOrDefault(false)
        val bgOk = runCatching { service.setRunAnyInBackground(packageName, "ignore") }.getOrDefault(false)
        val suspendOk = if (suspendAlso) {
            runCatching { service.setPackageSuspended(packageName, true) }.getOrDefault(false)
        } else {
            existing?.isSuspendedNow ?: false
        }

        if (bucketOk || bgOk || suspendOk) {
            val suspensionApplied = suspendAlso && suspendOk
            store.saveContainmentState(original.copy(isSuspendedNow = suspensionApplied))
            return true
        }
        // A lost Binder reply can leave a change applied. Keep the original for retry.
        return false
    }

    fun restorePackage(packageName: String): Boolean = synchronized(lock) {
        val saved = store.getContainmentStates()[packageName] ?: return false
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1600L) ?: return false
        val bucket = runCatching { service.setStandbyBucket(packageName, saved.previousBucket) }.getOrDefault(false)
        val background = runCatching { service.setRunAnyInBackground(packageName, saved.previousBgOp) }.getOrDefault(false)
        val suspension = !saved.isSuspendedNow || saved.wasSuspended ||
            runCatching { service.setPackageSuspended(packageName, false) }.getOrDefault(false)
        val restored = bucket && background && suspension
        if (restored) store.removeContainmentState(packageName)
        restored
    }

    fun restoreAll(): Int = synchronized(lock) {
        getContainedPackageNames().count { restorePackage(it) }
    }

    fun getContainedPackageNames(): Set<String> = store.getContainmentStates().keys

    private fun normalizeBucket(raw: String): String? {
        val trimmed = raw.trim().lowercase()
        return when (trimmed) {
            "10", "active" -> "active"
            "20", "working_set" -> "working_set"
            "30", "frequent" -> "frequent"
            "40", "rare" -> "rare"
            "45", "restricted" -> "restricted"
            else -> null
        }
    }
}
