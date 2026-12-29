package com.app.pos.feature.category.ui

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import androidx.core.view.isVisible
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.app.pos.R
import com.app.pos.databinding.ItemCategoryBinding
import com.app.pos.feature.category.data.Category

class CategoryAdapter(
    private val edit: (Long) -> Unit,
    private val browse: ((Category) -> Unit)?
) :
    ListAdapter<Category, CategoryAdapter.Row>(Changes) {

    class Row(val b: ItemCategoryBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row =
        Row(ItemCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Row, position: Int) {
        val item = getItem(position)
        with(holder.b) {
            categoryName.text = item.name
            productCount.text = "${item.productCount} produk"
            categoryStatus.text = if (item.active) "Aktif" else "Nonaktif"
            val color = if (item.active) R.color.pos_on_mint else R.color.pos_muted
            categoryStatus.background = GradientDrawable().apply {
                cornerRadius = root.resources.displayMetrics.density * 12f
                setColor(ContextCompat.getColor(root.context,
                    if (item.active) R.color.pos_selected else R.color.pos_surface_soft))
            }
            categoryStatus.setTextColor(ContextCompat.getColor(root.context, color))
            openArrow.isVisible = browse != null
            categoryTarget.contentDescription = if (browse == null) null
            else "Lihat produk ${item.name}, ${item.productCount} produk, ${categoryStatus.text}"
            categoryTarget.setOnClickListener(null)
            categoryTarget.isClickable = browse != null
            categoryTarget.isFocusable = browse != null
            if (browse != null) categoryTarget.setOnClickListener { browse.invoke(item) }
            editCategory.contentDescription = "Edit kategori ${item.name}"
            editCategory.setOnClickListener { edit(item.id) }
        }
    }

    private object Changes : DiffUtil.ItemCallback<Category>() {
        override fun areItemsTheSame(oldItem: Category, newItem: Category) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Category, newItem: Category) = oldItem == newItem
    }
}
