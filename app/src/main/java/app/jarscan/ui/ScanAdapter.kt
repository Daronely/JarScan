package app.jarscan.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import app.jarscan.data.Scan
import app.jarscan.databinding.ItemScanBinding
import java.text.DateFormat
import java.util.Date

/** History list item: title, metadata and a two-line preview of the extracted text. */
class ScanAdapter(
    private val onClick: (Scan) -> Unit,
    private val onDelete: (Scan) -> Unit
) : RecyclerView.Adapter<ScanAdapter.Holder>() {

    private val items = mutableListOf<Scan>()

    fun submit(scans: List<Scan>) {
        items.clear()
        items.addAll(scans)
        notifyDataSetChanged()
    }

    inner class Holder(val binding: ItemScanBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemScanBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val scan = items[position]
        val context = holder.binding.root.context
        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(scan.createdAt))
        holder.binding.tvTitle.text = scan.title
        holder.binding.tvMeta.text = context.getString(
            app.jarscan.R.string.scan_meta,
            scan.pageCount,
            date
        )
        holder.binding.tvSnippet.text = scan.text.replace('\n', ' ').trim()
        holder.binding.cardScan.setOnClickListener { onClick(scan) }
        holder.binding.btnDelete.setOnClickListener { onDelete(scan) }
    }
}
