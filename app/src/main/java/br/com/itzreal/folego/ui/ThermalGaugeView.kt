package br.com.itzreal.folego.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import java.util.Locale

class ThermalGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var tempC: Float = 0f
    private var statusText: String = "Medindo..."
    private var progress: Float = 0.25f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.bg_border)
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.accent_cool)
    }

    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.accent_cool_soft)
    }

    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.text_primary)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.text_secondary)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.accent_cool)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private val arcBounds = RectF()

    fun setTemperature(tempCelsius: Float) {
        tempC = tempCelsius
        statusText = DeviceTelemetry.thermalLabel(tempCelsius)
        // Escala visual honesta entre 22 °C e 48 °C
        progress = ((tempCelsius - 22f) / 26f).coerceIn(0f, 1f)
        contentDescription = if (tempCelsius > 0f) {
            "Bateria, ${DeviceTelemetry.formatTemp(tempCelsius)}, $statusText"
        } else "Temperatura da bateria indisponível"
        val colorRes = when {
            tempCelsius >= 40f -> R.color.accent_hot
            tempCelsius >= 36f -> R.color.accent_warm
            else -> R.color.accent_cool
        }
        val glowRes = when {
            tempCelsius >= 40f -> R.color.accent_hot_soft
            tempCelsius >= 36f -> R.color.accent_warm_soft
            else -> R.color.accent_cool_soft
        }
        arcPaint.color = ContextCompat.getColor(context, colorRes)
        labelPaint.color = ContextCompat.getColor(context, colorRes)
        innerGlowPaint.color = ContextCompat.getColor(context, glowRes)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val stroke = size * 0.048f
        val pad = stroke * 0.9f
        val cx = width / 2f
        val cy = height / 2f
        val radius = (size / 2f) - pad

        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke

        canvas.drawCircle(cx, cy, radius * 0.83f, innerGlowPaint)
        trackPaint.strokeWidth = size * 0.009f
        canvas.save()
        canvas.rotate(135f, cx, cy)
        for (tick in 0..26) {
            val length = if (tick % 5 == 0) 0.085f else 0.045f
            canvas.drawLine(cx + radius * 0.91f, cy, cx + radius * (0.91f - length), cy, trackPaint)
            canvas.rotate(270f / 26f, cx, cy)
        }
        canvas.restore()
        trackPaint.strokeWidth = stroke

        arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(arcBounds, 135f, 270f, false, trackPaint)
        canvas.drawArc(arcBounds, 135f, 270f * progress, false, arcPaint)

        valuePaint.textSize = size * 0.21f
        unitPaint.textSize = size * 0.09f
        labelPaint.textSize = size * 0.088f

        val tempStr = if (tempC > 0f) {
            String.format(Locale("pt", "BR"), "%.1f°", tempC)
        } else {
            "--"
        }
        canvas.drawText(tempStr, cx, cy + valuePaint.textSize * 0.14f, valuePaint)
        canvas.drawText("Bateria · °C", cx, cy - valuePaint.textSize * 0.86f, unitPaint)
        canvas.drawText(statusText.uppercase(Locale("pt", "BR")), cx, cy + valuePaint.textSize * 0.68f, labelPaint)
    }
}
