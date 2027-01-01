package br.com.itzreal.folego.ui

import android.app.Activity
import android.widget.TextView
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceAdvice
import br.com.itzreal.folego.core.advise
import br.com.itzreal.folego.data.DeviceSnapshot
import br.com.itzreal.folego.data.OptimizationStore

class HomeInsight(activity: Activity) {
    private val title = activity.findViewById<TextView>(R.id.insightTitle)
    private val detail = activity.findViewById<TextView>(R.id.insightDetail)
    private val store = OptimizationStore(activity)

    fun render(snapshot: DeviceSnapshot) {
        val limit = store.getThermalAlertThresholdC()
        val state = advise(snapshot.batteryTempC, limit, snapshot.isLowMemory, snapshot.psiSomeAvg10)
        val (heading, message, color) = when (state) {
            DeviceAdvice.HOT -> Triple("Alerta térmico", "Pause tarefas pesadas. O modo Frio / Carga reduz o consumo da tela.", R.color.accent_hot)
            DeviceAdvice.WARM -> Triple("Perto do alerta", "Seu limite é de ${limit.toInt()} °C. Acompanhe a tendência antes de iniciar tarefas pesadas.", R.color.accent_warm)
            DeviceAdvice.MEMORY -> Triple("Pouca memória", "Salve o que estiver fazendo. O Resgate RAM pode encerrar aplicativos.", R.color.accent_warm)
            DeviceAdvice.PRESSURE -> Triple("Espera por memória", "Houve atrasos nos últimos 10 segundos. Confira quais apps estão usando mais RAM.", R.color.accent_warm)
            DeviceAdvice.UNKNOWN -> Triple("Sem leitura térmica", "O aparelho não informou a temperatura da bateria.", R.color.text_secondary)
            DeviceAdvice.NORMAL -> Triple("Dentro do limite", "Alerta em ${limit.toInt()} °C. Nenhuma intervenção recomendada agora.", R.color.accent_cool)
        }
        title.setTextColor(title.context.getColor(color))
        title.text = heading
        detail.text = message
    }
}
