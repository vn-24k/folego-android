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
import java.util.Locale

class AppsAdapter(
    private val onToggleFavorite: (AppEntry) -> Unit,
    private val onToggleProtect: (AppEntry) -> Unit,
    private val onToggleContain: (AppEntry) -> Unit,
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
        private val badge: TextView = itemView.findViewById(R.id.txtAppBadge)
        private val btnFav: MaterialButton = itemView.findViewById(R.id.btnToggleFavorite)
        private val btnProtect: MaterialButton = itemView.findViewById(R.id.btnToggleProtect)
        private val btnContain: MaterialButton = itemView.findViewById(R.id.btnContainApp)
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
            if (entry.cpuPercent >= 0.1f) {
                statusParts.add(String.format(Locale("pt", "BR"), "CPU %.1f%%", entry.cpuPercent))
            }
            if (entry.rssMb >= 1f) {
                statusParts.add(String.format(Locale("pt", "BR"), "%.0f MB", entry.rssMb))
            }
            if (statusParts.isEmpty() && entry.isRunning) {
                statusParts.add("Ativo")
            }
            if (entry.recentForegroundMinutes > 0L) {
                statusParts.add("${entry.recentForegroundMinutes} min")
            }
            if (entry.needsArtCompile) {
                statusParts.add("ART pendente")
            }
            if (statusParts.isEmpty()) statusParts.add(entry.packageName)
            meta.text = statusParts.joinToString(" • ")

            when {
                entry.isSuspended -> {
                    badge.visibility = View.VISIBLE
                    badge.text = "Congelado"
                    badge.setTextColor(ContextCompat.getColor(ctx, R.color.accent_hot))
                }
                entry.isContained -> {
                    badge.visibility = View.VISIBLE
                    badge.text = "Contido"
                    badge.setTextColor(ContextCompat.getColor(ctx, R.color.accent_warm))
                }
                entry.isFavorite -> {
                    badge.visibility = View.VISIBLE
                    badge.text = "Favorito"
                    badge.setTextColor(ContextCompat.getColor(ctx, R.color.accent_cool))
                }
                else -> badge.visibility = View.GONE
            }

            btnFav.text = if (entry.isFavorite) "★ Favorito" else "☆ Favoritar"
            btnFav.contentDescription = if (entry.isFavorite) "Remover ${entry.label} dos favoritos" else "Adicionar ${entry.label} aos favoritos"
            btnFav.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (entry.isFavorite) R.color.accent_cool else R.color.text_secondary
                )
            )
            btnFav.strokeColor = ContextCompat.getColorStateList(
                ctx,
                if (entry.isFavorite) R.color.accent_cool else R.color.bg_border
            )
            btnFav.setOnClickListener { onToggleFavorite(entry) }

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

            val isRestorable = entry.isContained
            btnContain.isEnabled = (!entry.isProtected && !entry.isSuspended) || isRestorable
            btnContain.alpha = if (btnContain.isEnabled) 1.0f else 0.4f
            btnContain.text = if (isRestorable) "Restaurar" else "Conter"
            btnContain.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (isRestorable) R.color.accent_warm else R.color.text_secondary
                )
            )
            btnContain.strokeColor = ContextCompat.getColorStateList(
                ctx,
                if (isRestorable) R.color.accent_warm else R.color.bg_border
            )
            btnContain.setOnClickListener { onToggleContain(entry) }

            btnStop.isEnabled = !entry.isProtected
            btnStop.alpha = if (entry.isProtected) 0.4f else 1.0f
            btnStop.setOnClickListener { onStopApp(entry) }
        }
    }
}
