package br.com.itzreal.folego.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import br.com.itzreal.folego.FolegoApp
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.TempSample
import br.com.itzreal.folego.ui.MainActivity

class ThermalMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: OptimizationStore

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateTelemetry()
            handler.postDelayed(this, INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = OptimizationStore(this)
        startForegroundWithSnapshot()
        handler.post(tickRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            store.setMonitorEnabled(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        store.setMonitorEnabled(true)
        updateTelemetry()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithSnapshot() {
        val notification = buildMonitorNotification(0f, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateTelemetry() {
        val snap = DeviceTelemetry.captureSnapshot(this)
        store.appendTempSample(TempSample(snap.timestampMs, snap.batteryTempC))

        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(
            NOTIFICATION_ID,
            buildMonitorNotification(snap.batteryTempC, snap.ramUsedPercent)
        )

        val threshold = store.getThermalAlertThresholdC()
        val now = System.currentTimeMillis()
        if (threshold > 0f && snap.batteryTempC >= threshold &&
            now - store.getLastAlertTimestamp() > ALERT_COOLDOWN_MS
        ) {
            store.setLastAlertTimestamp(now)
            sendOverheatAlert(snap.batteryTempC, manager)
        }
    }

    private fun buildMonitorNotification(tempC: Float, ramPercent: Int) =
        NotificationCompat.Builder(this, FolegoApp.CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_tile_folego)
            .setContentTitle(
                if (tempC > 0f) {
                    "Fôlego • ${DeviceTelemetry.formatTemp(tempC)}"
                } else {
                    "Fôlego • Monitoramento ativo"
                }
            )
            .setContentText(
                if (ramPercent > 0) {
                    "Memória em uso: $ramPercent% • ${DeviceTelemetry.thermalLabel(tempC)}"
                } else {
                    "Toque para abrir e aliviar o aparelho"
                }
            )
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppPendingIntent())
            .addAction(
                0,
                "Parar",
                PendingIntent.getService(
                    this,
                    201,
                    Intent(this, ThermalMonitorService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    private fun sendOverheatAlert(tempC: Float, manager: NotificationManager) {
        val notification = NotificationCompat.Builder(this, FolegoApp.CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_tile_folego)
            .setContentTitle("Aparelho quente (${DeviceTelemetry.formatTemp(tempC)})")
            .setContentText("Toque para abrir o Fôlego e ativar o Alívio Térmico.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()
        manager.notify(ALERT_NOTIFICATION_ID, notification)
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_STOP = "br.com.itzreal.folego.action.STOP_MONITOR"
        private const val NOTIFICATION_ID = 4101
        private const val ALERT_NOTIFICATION_ID = 4102
        private const val INTERVAL_MS = 20_000L
        private const val ALERT_COOLDOWN_MS = 10L * 60L * 1000L

        fun start(context: Context) {
            val intent = Intent(context, ThermalMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ThermalMonitorService::class.java))
        }
    }
}
