package br.com.itzreal.folego

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class FolegoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            "Monitoramento térmico",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Notificação discreta com temperatura da bateria e memória livre."
            setShowBadge(false)
        }

        val alertChannel = NotificationChannel(
            CHANNEL_ALERT,
            "Alertas de aquecimento",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Avisa quando a temperatura do celular passar do limite escolhido."
        }

        val boostChannel = NotificationChannel(
            CHANNEL_BOOST,
            "Resultado de otimizações",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Mostra o resumo rápido após acionar o atalho da barra de notificações."
            setShowBadge(false)
        }

        manager.createNotificationChannel(monitorChannel)
        manager.createNotificationChannel(alertChannel)
        manager.createNotificationChannel(boostChannel)
    }

    companion object {
        const val CHANNEL_MONITOR = "folego_monitor"
        const val CHANNEL_ALERT = "folego_alert"
        const val CHANNEL_BOOST = "folego_boost"
    }
}
