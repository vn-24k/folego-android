package br.com.itzreal.folego.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import br.com.itzreal.folego.R
import br.com.itzreal.folego.data.AppEntry
import com.google.android.material.button.MaterialButton

class AppsAdapter(
    private val onToggleProtect: (AppEntry) -> Unit,
    private val onStopApp: (AppEntry) -> Unit
) : RecyclerView.Adapter<AppsAdapter.ViewHolder>() {

    private var items: List<AppEntry> = emptyList()

    fun submitList(newItems: List<AppEntry>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val icon: ImageView = itemView.findViewById(R.id.imgAppIcon)
        private val name: TextView = itemView.findViewById(R.id.txtAppName)
        private val meta: TextView = itemView.findViewById(R.id.txtAppMeta)
        private val btnProtect: MaterialButton = itemView.findViewById(R.id.btnToggleProtect)
        private val btnStop: MaterialButton = itemView.findViewById(R.id.btnStopApp)

        fun bind(entry: AppEntry) {
            val ctx = itemView.context
            name.text = entry.label
            val drawable = runCatching {
                ctx.packageManager.getApplicationIcon(entry.packageName)
            }.getOrNull()
            if (drawable != null) {
                icon.setImageDrawable(drawable)
            } else {
                icon.setImageResource(R.drawable.ic_tile_folego)
            }

            val statusParts = mutableListOf<String>()
            if (entry.isRunning) statusParts.add("Ativo")
            if (entry.recentForegroundMinutes > 0L) {
                statusParts.add("${entry.recentForegroundMinutes} min recentes")
            }
            if (statusParts.isEmpty()) statusParts.add(entry.packageName)
            meta.text = statusParts.joinToString(" • ")

            btnProtect.text = if (entry.isProtected) "Protegido" else "Proteger"
            btnProtect.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (entry.isProtected) R.color.accent_cool else R.color.text_secondary
                )
            )
            btnProtect.strokeColor = ContextCompat.getColorStateList(
                ctx,
                if (entry.isProtected) R.color.accent_cool else R.color.bg_border
            )
            btnProtect.setOnClickListener { onToggleProtect(entry) }

            btnStop.isEnabled = !entry.isProtected
            btnStop.alpha = if (entry.isProtected) 0.4f else 1.0f
            btnStop.setOnClickListener { onStopApp(entry) }
        }
    }
}
