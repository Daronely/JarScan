package app.jarscan.ui

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import app.jarscan.databinding.ItemPageBinding
import app.jarscan.model.ScanSession
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors

/** Horizontal page strip on the review screen. */
class PageAdapter(
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<PageAdapter.Holder>() {

    private var selectedIndex = 0

    fun setSelected(index: Int) {
        val previous = selectedIndex
        selectedIndex = index
        if (previous in 0 until itemCount) notifyItemChanged(previous)
        if (index in 0 until itemCount) notifyItemChanged(index)
    }

    inner class Holder(val binding: ItemPageBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = ScanSession.pages.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val page = ScanSession.pages[position]
        // Thumbnails are 76dp, so a heavily downsampled decode is plenty.
        val options = BitmapFactory.Options().apply { inSampleSize = 8 }
        holder.binding.ivThumb.setImageBitmap(BitmapFactory.decodeFile(page.imagePath, options))
        holder.binding.tvIndex.text = (position + 1).toString()

        val attr = if (position == selectedIndex) MaterialR.attr.colorPrimary else MaterialR.attr.colorOutline
        holder.binding.cardPage.setStrokeColor(MaterialColors.getColor(holder.binding.cardPage, attr))
        holder.binding.cardPage.setOnClickListener { onClick(position) }
    }
}
