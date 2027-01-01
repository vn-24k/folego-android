package br.com.itzreal.folego.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FolegoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val snapshot = DeviceTelemetry.captureSnapshot(context)
        val time = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(snapshot.timestampMs))
        val temperature = if (snapshot.batteryTempC > 0) DeviceTelemetry.formatTemp(snapshot.batteryTempC) else "temperatura indisponível"
        val battery = snapshot.batteryLevel.takeIf { it >= 0 }?.let { "$it%" } ?: "bateria indisponível"
        ids.forEach { id ->
            val update = Intent(context, FolegoWidget::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id))
            }
            val refresh = PendingIntent.getBroadcast(context, id, update, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val views = RemoteViews(context.packageName, R.layout.widget_folego).apply {
                setTextViewText(R.id.widgetReading, "$temperature • $battery\nRAM livre ${DeviceTelemetry.formatBytesCompact(snapshot.ramAvailableBytes)} • $time")
                setOnClickPendingIntent(R.id.widgetRefresh, refresh)
                setOnClickPendingIntent(R.id.widgetReading, open)
            }
            manager.updateAppWidget(id, views)
        }
    }
}
