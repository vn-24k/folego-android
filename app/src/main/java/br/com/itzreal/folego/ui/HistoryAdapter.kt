package br.com.itzreal.folego.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import br.com.itzreal.folego.data.OptimizationRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryAdapter : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    private var items: List<OptimizationRecord> = emptyList()
    private val formatter = SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR"))

    fun submitList(newItems: List<OptimizationRecord>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.txtHistoryTitle)
        private val badge: TextView = itemView.findViewById(R.id.txtHistoryBadge)
        private val summary: TextView = itemView.findViewById(R.id.txtHistorySummary)
        private val meta: TextView = itemView.findViewById(R.id.txtHistoryMeta)

        fun bind(record: OptimizationRecord) {
            val ctx = itemView.context
            title.text = record.title
            badge.text = if (record.usedTurbo) "TURBO" else "PADRÃO"
            badge.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (record.usedTurbo) R.color.accent_cool else R.color.text_secondary
                )
            )
            summary.text = record.summary
            val dateStr = formatter.format(Date(record.timestampMs))
            val tempStr = "${DeviceTelemetry.formatTemp(record.tempBeforeC)} → ${DeviceTelemetry.formatTemp(record.tempAfterC)}"
            meta.text = "$dateStr • $tempStr"
        }
    }
}
