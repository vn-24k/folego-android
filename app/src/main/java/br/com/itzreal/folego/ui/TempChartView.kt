package br.com.itzreal.folego.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import br.com.itzreal.folego.R
import br.com.itzreal.folego.data.TempSample
import java.util.Locale

class TempChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var samples: List<TempSample> = emptyList()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.bg_border)
        strokeWidth = 2f
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent_cool)
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent_cool)
        style = Paint.Style.FILL
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = 11f * resources.displayMetrics.scaledDensity
    }

    private val linePath = Path()
    private val fillPath = Path()

    fun setSamples(items: List<TempSample>) {
        samples = items.filter { it.tempC.isFinite() && it.tempC > 0f }.takeLast(36).sortedBy { it.timestampMs }
        contentDescription = if (samples.size < 2) "Aguardando leituras de temperatura" else {
            String.format(Locale("pt", "BR"), "Bateria de %.1f a %.1f graus. Última leitura %.1f graus.",
                samples.minOf { it.tempC }, samples.maxOf { it.tempC }, samples.last().tempC)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padLeft = labelPaint.measureText("100°C") + 16f
        val padRight = 28f
        val padTop = labelPaint.textSize
        val padBottom = labelPaint.textSize * 1.8f
        val chartW = (w - padLeft - padRight).coerceAtLeast(10f)
        val chartH = (h - padTop - padBottom).coerceAtLeast(10f)

        if (samples.size < 2) {
            labelPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(
                "Aguardando leituras…",
                w / 2f,
                h / 2f + 10f,
                labelPaint
            )
            return
        }

        val minRaw = samples.minOf { it.tempC }
        val maxRaw = samples.maxOf { it.tempC }
        val minT = (minRaw - 1.5f).coerceAtMost(32f)
        val maxT = (maxRaw + 1.5f).coerceAtLeast(minT + 6f)
        val range = (maxT - minT).coerceAtLeast(1f)

        labelPaint.textAlign = Paint.Align.LEFT
        for (i in 0..2) {
            val fraction = i / 2f
            val y = padTop + chartH * (1f - fraction)
            canvas.drawLine(padLeft, y, w - padRight, y, gridPaint)
            val tempLabel = minT + range * fraction
            canvas.drawText(
                String.format(Locale("pt", "BR"), "%.0f°C", tempLabel),
                8f,
                y + 10f,
                labelPaint
            )
        }

        linePath.reset()
        fillPath.reset()

        val lastTemp = samples.last().tempC
        val strokeColor = ContextCompat.getColor(
            context,
            when {
                lastTemp >= 40f -> R.color.accent_hot
                lastTemp >= 36f -> R.color.accent_warm
                else -> R.color.accent_cool
            }
        )
        linePaint.color = strokeColor
        dotPaint.color = strokeColor
        fillPaint.shader = LinearGradient(
            0f,
            padTop,
            0f,
            padTop + chartH,
            (strokeColor and 0x00FFFFFF) or 0x44000000,
            0x00000000,
            Shader.TileMode.CLAMP
        )

        var lastX = padLeft
        var lastY = padTop + chartH

        val start = samples.first().timestampMs
        val duration = (samples.last().timestampMs - start).coerceAtLeast(1L)
        val time = java.text.SimpleDateFormat("HH:mm:ss", Locale("pt", "BR"))
        canvas.drawText(time.format(java.util.Date(start)), padLeft, h - 4f, labelPaint)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(time.format(java.util.Date(samples.last().timestampMs)), w - padRight, h - 4f, labelPaint)
        samples.forEachIndexed { idx, sample ->
            val x = padLeft + chartW * ((sample.timestampMs - start).toFloat() / duration)
            val norm = ((sample.tempC - minT) / range).coerceIn(0f, 1f)
            val y = padTop + chartH * (1f - norm)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, padTop + chartH)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            lastX = x
            lastY = y
        }
        fillPath.lineTo(lastX, padTop + chartH)
        fillPath.close()

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)
        canvas.drawCircle(lastX, lastY, 9f, dotPaint)
    }
}
