package app.jarscan.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import app.jarscan.R
import app.jarscan.databinding.ItemLanguageBinding
import app.jarscan.ocr.OcrLanguage

/** Language list with selection checkboxes and per-pack download progress. */
class LanguageAdapter(
    private val onToggle: (OcrLanguage, Boolean) -> Unit,
    private val onDownload: (OcrLanguage) -> Unit,
    private val onDelete: (OcrLanguage) -> Unit
) : RecyclerView.Adapter<LanguageAdapter.Holder>() {

    private val languages = OcrLanguage.entries.toList()
    private var selected: Set<String> = emptySet()
    private var installed: Set<String> = emptySet()
    private val progress = mutableMapOf<String, Int>()

    fun update(selected: Set<String>, installed: Set<String>) {
        this.selected = selected
        this.installed = installed
        notifyDataSetChanged()
    }

    fun setProgress(language: OcrLanguage, percent: Int?) {
        if (percent == null) progress.remove(language.code) else progress[language.code] = percent
        val index = languages.indexOf(language)
        if (index >= 0) notifyItemChanged(index)
    }

    inner class Holder(val binding: ItemLanguageBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemLanguageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = languages.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val language = languages[position]
        val context = holder.binding.root.context
        val isInstalled = language.code in installed
        val percent = progress[language.code]

        holder.binding.tvName.text = context.getString(language.displayName)

        val statusParts = mutableListOf<String>()
        statusParts += context.getString(if (language.mlKit) R.string.mlkit_supported else R.string.tesseract_only)
        statusParts += when {
            language.bundled -> context.getString(R.string.status_bundled)
            isInstalled -> context.getString(R.string.status_installed)
            else -> context.getString(R.string.language_size, language.approxSizeMb)
        }
        holder.binding.tvStatus.text = statusParts.joinToString(" · ")

        holder.binding.cbSelected.setOnCheckedChangeListener(null)
        holder.binding.cbSelected.isChecked = language.code in selected
        holder.binding.cbSelected.isEnabled = isInstalled
        holder.binding.cbSelected.setOnCheckedChangeListener { _, checked -> onToggle(language, checked) }

        if (percent != null) {
            holder.binding.pbDownload.visibility = android.view.View.VISIBLE
            holder.binding.pbDownload.progress = percent
            holder.binding.btnAction.isEnabled = false
            holder.binding.btnAction.text = context.getString(R.string.downloading, percent)
        } else {
            holder.binding.pbDownload.visibility = android.view.View.GONE
            holder.binding.btnAction.isEnabled = true
            if (isInstalled) {
                holder.binding.btnAction.text = context.getString(R.string.delete_pack)
                holder.binding.btnAction.setIconResource(R.drawable.ic_delete)
                holder.binding.btnAction.setOnClickListener { onDelete(language) }
            } else {
                holder.binding.btnAction.text = context.getString(R.string.download)
                holder.binding.btnAction.setIconResource(R.drawable.ic_download)
                holder.binding.btnAction.setOnClickListener { onDownload(language) }
            }
        }

        // Bundled packs cannot be removed.
        if (language.bundled) {
            holder.binding.btnAction.isEnabled = false
            holder.binding.btnAction.text = context.getString(R.string.status_bundled)
            holder.binding.btnAction.icon = null
        }
    }
}
