package com.app.pos.feature.stock.ui

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.pos.R
import com.app.pos.databinding.ItemStockBinding

internal data class StockRow(val name: String, val quantity: String, val info: String,
                             val link: String = "", val tone: Int = R.color.pos_on_mint, val fill: Int = R.color.pos_mint,
                             val click: (() -> Unit)? = null)

internal class StockAdapter : RecyclerView.Adapter<StockAdapter.Holder>() {
    private var rows = emptyList<StockRow>()
    class Holder(val binding: ItemStockBinding) : RecyclerView.ViewHolder(binding.root)

    fun replace(items: List<StockRow>) {
        rows = items
        notifyDataSetChanged()
    }

    override fun getItemCount() = rows.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemStockBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        val b = holder.binding
        val ctx = b.root.context
        b.stockName.text = row.name
        b.stockQty.text = row.quantity
        b.stockQty.visibility = if (row.quantity.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
        b.stockQty.setTextColor(ContextCompat.getColor(ctx, row.tone))
        b.stockQty.background = GradientDrawable().apply {
            cornerRadius = ctx.resources.displayMetrics.density * 10
            setColor(ContextCompat.getColor(ctx, row.fill))
        }
        b.stockInfo.text = row.info
        b.stockLink.isVisible = row.link.isNotBlank()
        b.stockLink.text = row.link
        b.root.setOnClickListener { row.click?.invoke() }
        b.root.isClickable = row.click != null
        b.root.isFocusable = row.click != null
    }
}
