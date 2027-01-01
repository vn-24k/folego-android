package br.com.itzreal.folego.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import br.com.itzreal.folego.FolegoApp
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import br.com.itzreal.folego.core.ShizukuBridge
import br.com.itzreal.folego.core.SystemDiagnostics
import br.com.itzreal.folego.core.ThermalEngine
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.TempSample
import br.com.itzreal.folego.data.ThermalActionLevel
import br.com.itzreal.folego.ui.MainActivity
import java.util.concurrent.Executors

class ThermalMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()
    private lateinit var store: OptimizationStore
    private lateinit var thermalEngine: ThermalEngine
    @Volatile private var isScreenInteractive = true

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> isScreenInteractive = false
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    handler.removeCallbacks(tickRunnable)
                    handler.post(tickRunnable)
                }
            }
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            bgExecutor.execute { updateTelemetry() }
            val nextDelay = if (isScreenInteractive) INTERVAL_ACTIVE_MS else INTERVAL_IDLE_MS
            handler.postDelayed(this, nextDelay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = OptimizationStore(this)
        thermalEngine = ThermalEngine(this, store)
        ShizukuBridge.init(this)

        val pm = getSystemService(PowerManager::class.java)
        isScreenInteractive = pm?.isInteractive ?: true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        runCatching { registerReceiver(screenReceiver, filter) }

        startForegroundWithSnapshot()
        handler.post(tickRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                store.setMonitorEnabled(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTORE_THERMAL -> {
                bgExecutor.execute {
                    thermalEngine.restoreThermalAdjustments()
                    updateTelemetry()
                }
                return START_STICKY
            }
        }
        store.setMonitorEnabled(true)
        bgExecutor.execute { updateTelemetry() }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        runCatching { unregisterReceiver(screenReceiver) }
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithSnapshot() {
        val notification = buildMonitorNotification(0f, 0, 0, ThermalActionLevel.COOL)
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
        val slope = SystemDiagnostics.computeTempSlopeCPerMin(store.getTempSamples())

        val eval = thermalEngine.evaluate(snap, slope ?: 0f)

        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(
            NOTIFICATION_ID,
            buildMonitorNotification(snap.batteryTempC, snap.ramUsedPercent, snap.swapUsedPercent, eval.level)
        )

        if (!eval.actionTaken.isNullOrBlank() && eval.level != ThermalActionLevel.COOL) {
            sendThermalActionAlert(snap.batteryTempC, eval.level, eval.actionTaken, manager)
        } else if (eval.restored) {
            sendThermalRestoredNotice(manager)
        }

        val threshold = store.getThermalAlertThresholdC()
        val now = System.currentTimeMillis()
        if (threshold > 0f && snap.batteryTempC >= threshold &&
            now - store.getLastAlertTimestamp() > ALERT_COOLDOWN_MS
        ) {
            store.setLastAlertTimestamp(now)
            sendOverheatAlert(snap.batteryTempC, manager)
        }
    }

    private fun buildMonitorNotification(
        tempC: Float,
        ramPercent: Int,
        swapPercent: Int,
        level: ThermalActionLevel
    ) = NotificationCompat.Builder(this, FolegoApp.CHANNEL_MONITOR)
        .setSmallIcon(R.drawable.ic_tile_folego)
        .setContentTitle(
            if (tempC > 0f) {
                buildString {
                    append("Fôlego • ${DeviceTelemetry.formatTemp(tempC)}")
                    if (level != ThermalActionLevel.COOL) append(" • ${level.label}")
                }
            } else {
                "Fôlego • Monitoramento ativo"
            }
        )
        .setContentText(
            if (ramPercent > 0) {
                val swapText = if (swapPercent > 0) " • Swap $swapPercent%" else ""
                "RAM $ramPercent%$swapText • ${DeviceTelemetry.thermalLabel(tempC)}"
            } else {
                "Toque para abrir e acompanhar o aparelho"
            }
        )
        .setOngoing(true)
        .setSilent(true)
        .setContentIntent(openAppPendingIntent())
        .apply {
            if (store.getThermalRollback() != null) {
                addAction(
                    0,
                    "Restaurar",
                    PendingIntent.getService(
                        this@ThermalMonitorService,
                        202,
                        Intent(this@ThermalMonitorService, ThermalMonitorService::class.java)
                            .setAction(ACTION_RESTORE_THERMAL),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }
        }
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

    private fun sendThermalActionAlert(
        tempC: Float,
        level: ThermalActionLevel,
        details: String,
        manager: NotificationManager
    ) {
        val notification = NotificationCompat.Builder(this, FolegoApp.CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_tile_folego)
            .setContentTitle("${level.label} (${DeviceTelemetry.formatTemp(tempC)})")
            .setContentText(details)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()
        manager.notify(ALERT_NOTIFICATION_ID, notification)
    }

    private fun sendThermalRestoredNotice(manager: NotificationManager) {
        val notification = NotificationCompat.Builder(this, FolegoApp.CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_tile_folego)
            .setContentTitle("Aparelho resfriado")
            .setContentText("Brilho, energia e taxa de atualização foram restaurados automaticamente.")
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(openAppPendingIntent())
            .build()
        manager.notify(RESTORE_NOTIFICATION_ID, notification)
    }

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
        const val ACTION_RESTORE_THERMAL = "br.com.itzreal.folego.action.RESTORE_THERMAL"
        private const val NOTIFICATION_ID = 4101
        private const val ALERT_NOTIFICATION_ID = 4102
        private const val RESTORE_NOTIFICATION_ID = 4103
        private const val INTERVAL_ACTIVE_MS = 20_000L
        private const val INTERVAL_IDLE_MS = 60_000L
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
