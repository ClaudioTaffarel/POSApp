package com.app.pos.feature.product.ui

import android.view.LayoutInflater
import androidx.lifecycle.findViewTreeLifecycleOwner
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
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

    class Row(val b: ItemProductBinding, val list: ViewGroup) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row =
        Row(ItemProductBinding.inflate(LayoutInflater.from(parent.context), parent, false), parent)

    override fun onBindViewHolder(holder: Row, position: Int) {
        val p = getItem(position)
        with(holder.b) {
            root.isFocusable = true
            root.setOnClickListener { open(p.id) }
            holder.list.findViewTreeLifecycleOwner()?.let { productPhoto.showProductPhoto(it, p.imageUrl) }
            productName.text = p.name
            productPrice.text = rupiah(p.sellingPrice)
            productCode.text = listOfNotNull(p.sku, p.category?.name).joinToString(" · ")
            productStock.stockBadge(p)
            val metrics = root.resources.displayMetrics
            val need = productPrice.paint.measureText(productPrice.text.toString()) +
                    productStock.paint.measureText(productStock.text.toString()) + 162f * metrics.density
            val stack = need > root.resources.configuration.screenWidthDp * metrics.density
            priceRow.orientation = if (stack) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            priceSpace.layoutParams = if (stack) LinearLayout.LayoutParams(0,(5*metrics.density).toInt())
            else LinearLayout.LayoutParams(0,0,1f)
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
