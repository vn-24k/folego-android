package br.com.itzreal.folego.service

import android.app.NotificationManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import br.com.itzreal.folego.FolegoApp
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import br.com.itzreal.folego.core.OptimizerEngine
import br.com.itzreal.folego.core.ShizukuBridge
import br.com.itzreal.folego.data.OptimizationStore
import java.util.concurrent.Executors

class QuickBoostTileService : TileService() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartListening() {
        super.onStartListening()
        ShizukuBridge.init(this)
        updateTileIdle()
    }

    override fun onClick() {
        super.onClick()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Otimizando..."
            updateTile()
        }

        executor.execute {
            val store = OptimizationStore(applicationContext)
            val engine = OptimizerEngine(applicationContext, store)
            val report = engine.runFullBoost()
            val summary = buildString {
                if (report.stoppedApps.isNotEmpty()) append("${report.stoppedApps.size} app(s) pausados • ")
                if (report.freedRamMb > 0L) append("+${report.freedRamMb} MB RAM • ")
                if (report.freedStorageMb > 0L) append("+${report.freedStorageMb} MB livres • ")
                append(DeviceTelemetry.formatTemp(report.tempAfterC))
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(
                4201,
                NotificationCompat.Builder(applicationContext, FolegoApp.CHANNEL_BOOST)
                    .setSmallIcon(R.drawable.ic_tile_folego)
                    .setContentTitle("${report.title} concluída")
                    .setContentText(summary)
                    .setAutoCancel(true)
                    .build()
            )
            updateTileIdle()
        }
    }

    private fun updateTileIdle() {
        val snap = DeviceTelemetry.captureSnapshot(applicationContext)
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Fôlego ${DeviceTelemetry.formatTemp(snap.batteryTempC)}"
            updateTile()
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
