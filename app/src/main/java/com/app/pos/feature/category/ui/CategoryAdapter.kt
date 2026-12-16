package com.app.pos.feature.category.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.app.pos.R
import com.app.pos.databinding.ItemCategoryBinding
import com.app.pos.feature.category.data.Category

class CategoryAdapter(private val open: (Long) -> Unit) :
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
            val color = if (item.active) R.color.pos_primary else R.color.pos_muted
            categoryStatus.setTextColor(ContextCompat.getColor(root.context, color))
            root.setOnClickListener { open(item.id) }
        }
    }

    private object Changes : DiffUtil.ItemCallback<Category>() {
        override fun areItemsTheSame(oldItem: Category, newItem: Category) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Category, newItem: Category) = oldItem == newItem
    }
}
