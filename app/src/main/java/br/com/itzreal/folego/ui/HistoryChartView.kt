package br.com.itzreal.folego.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class ReadingPoint(val time: Long, val temp: Float?, val battery: Int?, val ram: Long, val storage: Long)

/** Série local por tempo, com seleção por toque. */
internal class HistoryChartView(context: Context) : View(context) {
    var mode = 0
        set(value) { field = value % 4; selected = -1; updateDescription(); invalidate() }
    var readings: List<ReadingPoint> = emptyList()
        set(value) { field = value.sortedBy { it.time }; selected = -1; updateDescription(); invalidate() }
    var onSelection: ((String) -> Unit)? = null
    private var selected = -1
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.accent_cool); strokeWidth = 5f; style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.accent_cool) }
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.bg_border); strokeWidth = 2f }
    val modeName: String get() = listOf("Temperatura", "Bateria", "RAM livre", "Espaço livre")[mode]
    private fun value(p: ReadingPoint): Double? = when (mode) { 0 -> p.temp?.toDouble(); 1 -> p.battery?.toDouble(); 2 -> p.ram.toDouble(); else -> p.storage.toDouble() }
    private fun points() = readings.mapNotNull { p -> value(p)?.let { p to it } }
    private fun updateDescription() { contentDescription = "Gráfico de $modeName com ${points().size} medições. Toque para selecionar um ponto." }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val points = points()
        val padding = 24f * resources.displayMetrics.density
        val w = (width - 2 * padding).coerceAtLeast(1f)
        val h = (height - 2 * padding).coerceAtLeast(1f)
        canvas.drawLine(padding, height - padding, width - padding, height - padding, guide)
        if (points.isEmpty()) return
        val low = points.minOf { it.second }
        val high = points.maxOf { it.second }
        val range = (high - low).coerceAtLeast(1.0)
        val start = points.first().first.time
        val span = (points.last().first.time - start).coerceAtLeast(1L)
        var lastX = 0f
        var lastY = 0f
        points.forEachIndexed { index, point ->
            val x = padding + w * ((point.first.time - start).toDouble() / span).toFloat()
            val y = padding + h * (1.0 - (point.second - low) / range).toFloat()
            if (index > 0) canvas.drawLine(lastX, lastY, x, y, line)
            canvas.drawCircle(x, y, if (index == selected) 9f else 5f, dot)
            lastX = x; lastY = y
        }
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true
        val points = points()
        if (points.isEmpty()) return performClick()
        val padding = 24f * resources.displayMetrics.density
        val fraction = ((event.x - padding) / (width - 2 * padding).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val start = points.first().first.time
        val end = points.last().first.time
        val target = start + ((end - start) * fraction).toLong()
        selected = points.indices.minByOrNull { kotlin.math.abs(points[it].first.time - target) } ?: 0
        val (point, value) = points[selected]
        val formatted = when (mode) {
            0 -> String.format(Locale("pt", "BR"), "%.1f °C", value)
            1 -> "${value.toInt()}%"
            else -> DeviceTelemetry.formatBytesCompact(value.toLong())
        }
        val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(point.time))
        onSelection?.invoke("$date • $modeName: $formatted")
        invalidate()
        return performClick()
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
