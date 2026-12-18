package com.app.pos.feature.product.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.app.pos.R
import com.app.pos.databinding.ItemProductBinding
import com.app.pos.feature.product.data.Product
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

class ProductAdapter(private val open: (Long) -> Unit) : ListAdapter<Product, ProductAdapter.Row>(Diff) {
    private object Diff : DiffUtil.ItemCallback<Product>() {
        override fun areItemsTheSame(oldItem: Product, newItem: Product) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Product, newItem: Product) = oldItem == newItem
    }

    private val amount = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID"))
    private fun rupiah(value: BigDecimal) = "Rp" + amount.format(value)

    class Row(val b: ItemProductBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row =
        Row(ItemProductBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Row, position: Int) {
        val p = getItem(position)
        with(holder.b) {
            root.isFocusable = true
            root.setOnClickListener { open(p.id) }
            productName.text = p.name
            productPrice.text = rupiah(p.sellingPrice)
            productCode.text = listOfNotNull(p.sku, p.category?.name).joinToString(" · ")
            val label = if (p.lowStock) "Stok menipis" else "Stok"
            productStock.text = "$label  ${p.stock} ${p.unit}"
            val color = if (p.lowStock) R.color.pos_error else R.color.pos_muted
            productStock.setTextColor(ContextCompat.getColor(root.context, color))
            inactive.isVisible = !p.active
            val costs = listOfNotNull(
                p.costPrice?.let { "HPP ${rupiah(it)}" },
                p.margin?.let { "Margin ${rupiah(it)}" }
            )
            productCost.text = costs.joinToString(" · ")
            productCost.isVisible = costs.isNotEmpty()
        }
    }
}
