package br.com.itzreal.folego.service

import android.app.NotificationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import java.util.concurrent.atomic.AtomicBoolean

class QuickBoostTileService : TileService() {

    private val busy = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartListening() {
        super.onStartListening()
        ShizukuBridge.init(this)
        if (!busy.get()) updateTileIdle()
    }

    override fun onClick() {
        super.onClick()
        if (!busy.compareAndSet(false, true)) return
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Otimizando..."
            updateTile()
        }

        executor.execute {
            try {
                performBoost()
            } catch (_: Exception) {
                main.post {
                    if (!executor.isShutdown) android.widget.Toast.makeText(
                        applicationContext, "Otimização interrompida. Confira o Fôlego.", android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                busy.set(false)
                main.post { if (!executor.isShutdown && !busy.get()) updateTileIdle() }
            }
        }
    }

    private fun performBoost() {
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
        if (nm?.areNotificationsEnabled() != true) return
        nm.notify(
            4201,
            NotificationCompat.Builder(applicationContext, FolegoApp.CHANNEL_BOOST)
                .setSmallIcon(R.drawable.ic_tile_folego)
                .setContentTitle("${report.title} concluída")
                .setContentText(summary)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun updateTileIdle() {
        val snap = DeviceTelemetry.captureSnapshot(applicationContext)
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            val mode = OptimizationStore(applicationContext).getActiveProfile().label
            val temperature = DeviceTelemetry.formatTemp(snap.batteryTempC)
            label = if (Build.VERSION.SDK_INT >= 29) "Fôlego" else "Fôlego $temperature • $mode"
            if (Build.VERSION.SDK_INT >= 29) subtitle = "$temperature • $mode"
            contentDescription = "Fôlego, $mode, $temperature. Otimizar agora."
            updateTile()
        }
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }
}
