package br.com.itzreal.folego.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import br.com.itzreal.folego.data.OptimizationStore

data class ArtTarget(
    val packageName: String,
    val label: String,
    val lastUpdateTime: Long,
    val isFavorite: Boolean
)

data class ArtOptimizationResult(
    val speedCompiled: List<String>,
    val profileCompiled: List<String>,
    val failedCount: Int,
    val remainingOutdatedCount: Int,
    val usedTurbo: Boolean
)

/**
 * Otimizador ART seletivo e incremental.
 * - Favoritos: `cmd package compile -m speed -f <pkg>`.
 * - Demais apps atualizados: `cmd package compile -m speed-profile -f <pkg>` (leve e equilibrado).
 * Recompila versões novas e favoritos ainda sem compilação completa.
 */
class ArtOptimizer(
    private val context: Context,
    private val store: OptimizationStore
) {

    fun getOutdatedTargets(): List<ArtTarget> {
        val pm = context.packageManager
        val favorites = store.getFavoritePackages()
        val compiledTimes = store.getArtCompiledTimes()
        val speedPackages = store.getSpeedCompiledPackages()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = pm.queryIntentActivities(launcherIntent, 0)
            .map { it.activityInfo.packageName }
            .toSet()

        val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        return apps.mapNotNull { info ->
            val pkg = info.packageName
            val isUser = (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (!isUser || pkg !in launchable || ProtectedApps.isHardBlocked(pkg)) return@mapNotNull null

            val pkgInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
            val lastUpdated = pkgInfo.lastUpdateTime
            val lastCompiled = compiledTimes[pkg] ?: 0L
            val needsSpeed = pkg in favorites && pkg !in speedPackages
            if (lastUpdated == lastCompiled && !needsSpeed) return@mapNotNull null

            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg)
            ArtTarget(
                packageName = pkg,
                label = label,
                lastUpdateTime = lastUpdated,
                isFavorite = pkg in favorites
            )
        }.sortedWith(compareByDescending<ArtTarget> { it.isFavorite }.thenBy { it.label.lowercase() })
    }

    fun getPendingPackageSet(): Set<String> {
        return getOutdatedTargets().map { it.packageName }.toSet()
    }

    fun runSmartCompile(
        favoritesOnly: Boolean = false,
        maxProfileBatch: Int = MAX_PROFILE_BATCH,
        onProgress: (String) -> Unit = {}
    ): ArtOptimizationResult = synchronized(compileLock) {
        val service = ShizukuBridge.awaitService(context, timeoutMs = 1800L)
            ?: return ArtOptimizationResult(emptyList(), emptyList(), 0, getOutdatedTargets().size, usedTurbo = false)

        val allOutdated = getOutdatedTargets()
        val favorites = allOutdated.filter { it.isFavorite }.take(MAX_FAVORITES)
        val others = if (favoritesOnly) emptyList() else allOutdated.filter { !it.isFavorite }
            .take(maxProfileBatch.coerceIn(0, MAX_PROFILE_BATCH))

        val speedCompiled = mutableListOf<String>()
        val profileCompiled = mutableListOf<String>()
        var failed = 0

        val batch = favorites + others
        for ((index, target) in batch.withIndex()) {
            if (Thread.currentThread().isInterrupted) break
            val action = if (target.isFavorite) "Compilando favorito" else "Otimizando"
            onProgress("$action (${index + 1}/${batch.size}): ${target.label}...")
            val ok = runCatching {
                if (target.isFavorite) service.compilePackageSpeed(target.packageName)
                else service.compilePackageSpeedProfile(target.packageName)
            }.getOrDefault(false)
            if (ok) {
                store.saveArtCompiledTime(target.packageName, target.lastUpdateTime, target.isFavorite)
                if (target.isFavorite) speedCompiled.add(target.label) else profileCompiled.add(target.label)
            } else {
                failed++
                if (!service.asBinder().isBinderAlive) break
            }
        }

        return ArtOptimizationResult(
            speedCompiled = speedCompiled,
            profileCompiled = profileCompiled,
            failedCount = failed,
            remainingOutdatedCount = allOutdated.size - speedCompiled.size - profileCompiled.size,
            usedTurbo = true
        )
    }

    companion object {
        private val compileLock = Any()
        const val MAX_FAVORITES = 5
        const val MAX_PROFILE_BATCH = 20
    }
}
