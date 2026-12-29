package com.app.pos.feature.stock.ui

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.app.pos.feature.product.data.Product
import com.app.pos.feature.product.ui.showProductPhoto
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.app.pos.R
import com.app.pos.databinding.ItemStockBinding

internal data class StockRow(
    val product: Product?, val name: String, val quantity: String, val info: String,
    val link: String, val tone: Int, val fill: Int, val click: (() -> Unit)?
) {
    // Mutasi dan opname tidak memerlukan foto.
    constructor(name: String, quantity: String, info: String, link: String = "",
                tone: Int = R.color.pos_on_mint, fill: Int = R.color.pos_mint, click: (() -> Unit)? = null) :
            this(null, name, quantity, info, link, tone, fill, click)
}

internal fun stockProductRow(p: Product, open: () -> Unit): StockRow {
    val (label, ink, background) = when {
        !p.active -> Triple("Nonaktif", R.color.pos_muted, R.color.pos_surface_soft)
        p.stock <= 0 -> Triple("Habis", R.color.pos_error, R.color.pos_error_bg)
        p.stock <= p.minStock -> Triple("Menipis", R.color.pos_warning, R.color.pos_warning_bg)
        else -> Triple("Tersedia", R.color.pos_on_mint, R.color.pos_mint)
    }
    return StockRow(p, p.name, "$label · ${p.stock} ${p.unit}",
        "${p.sku}  ·  Min. ${p.minStock}", "Kartu stok  ›", ink, background, open)
}

internal class StockAdapter(
    private val owner: LifecycleOwner? = null,
    private val resolve: suspend (Product) -> String? = { it.imageUrl }
) : RecyclerView.Adapter<StockAdapter.Holder>() {
    private var rows = emptyList<StockRow>()
    class Holder(val binding: ItemStockBinding) : RecyclerView.ViewHolder(binding.root) {
        var request: Job? = null
    }

    override fun onViewRecycled(holder: Holder) {
        holder.request?.cancel()
        owner?.let { holder.binding.stockPhoto.showProductPhoto(it, null) }
        super.onViewRecycled(holder)
    }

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
        holder.request?.cancel()
        val item = row.product
        b.stockPhoto.isVisible = owner != null && item != null
        if (owner != null) {
            b.stockPhoto.showProductPhoto(owner, null)
            if (item != null) {
                holder.request = owner.lifecycleScope.launch {
                    val url = resolve(item)
                    if (url != null && rows.getOrNull(position) === row) {
                        b.stockPhoto.showProductPhoto(owner, url)
                    }
                }
            }
        }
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
