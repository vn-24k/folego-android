package br.com.itzreal.folego.service

import android.app.NotificationManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import br.com.itzreal.folego.FolegoApp
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.OptimizerEngine
import br.com.itzreal.folego.core.ShizukuBridge
import br.com.itzreal.folego.data.AppProfile
import br.com.itzreal.folego.data.OptimizationStore
import java.util.concurrent.Executors

/**
 * Atalho rápido na barra de notificações para alternar entre Modo Frio / Carga e Dia a Dia.
 */
class CoolModeTileService : TileService() {

    private var busy = false
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartListening() {
        super.onStartListening()
        ShizukuBridge.init(this)
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        if (busy) return
        busy = true
        val store = OptimizationStore(applicationContext)
        val currentlyCool = store.getActiveProfile() == AppProfile.COOL_CHARGE
        val target = if (currentlyCool) AppProfile.DAILY else AppProfile.COOL_CHARGE

        qsTile?.apply {
            state = Tile.STATE_UNAVAILABLE
            label = if (currentlyCool) "Restaurando..." else "Esfriando..."
            updateTile()
        }

        executor.execute {
            try {
                val report = runCatching {
                    OptimizerEngine(applicationContext, store).profiles.activateProfile(target)
                }.getOrNull()
                val message = report?.steps?.firstOrNull() ?: "Verifique o Shizuku e tente novamente."
                runCatching {
                    getSystemService(NotificationManager::class.java)?.notify(
                        4202,
                        NotificationCompat.Builder(applicationContext, FolegoApp.CHANNEL_BOOST)
                            .setSmallIcon(R.drawable.ic_tile_folego)
                            .setContentTitle(report?.title ?: "Falha ao trocar o perfil")
                            .setContentText(message)
                            .setAutoCancel(true)
                            .build()
                    )
                }
            } finally {
                android.os.Handler(mainLooper).post {
                    busy = false
                    updateTileState()
                }
            }
        }
    }

    private fun updateTileState() {
        val store = OptimizationStore(applicationContext)
        val active = store.getActiveProfile() == AppProfile.COOL_CHARGE
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (active) "Modo Frio ON" else "Modo Frio"
            updateTile()
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
