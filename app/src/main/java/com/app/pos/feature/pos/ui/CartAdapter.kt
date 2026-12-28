package com.app.pos.feature.pos.ui

import android.view.LayoutInflater
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.app.pos.feature.product.ui.showProductPhoto
import com.app.pos.feature.product.ui.stockBadge
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.pos.R
import com.app.pos.databinding.ItemCartProductBinding
import com.app.pos.feature.product.data.*
import com.google.android.material.button.MaterialButton

class CartAdapter(
    private val change: (Product, Int) -> Unit,
    private val load: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var products = emptyList<Product>()
    private var counts = emptyMap<Long,Int>()
    private var enabled = false
    var footer: String? = null
        private set

    fun update(items: List<Product>, basket: Basket, ready: Boolean, button: String?) {
        val next = basket.rows.associate { it.product.id to it.qty }
        if (products == items && counts == next && enabled == ready && footer == button) return
        products = items
        counts = next
        enabled = ready
        footer = button
        notifyDataSetChanged()
    }

    class Card(val b: ItemCartProductBinding, val list: ViewGroup) : RecyclerView.ViewHolder(b.root)
    class End(val b: MaterialButton) : RecyclerView.ViewHolder(b)
    override fun getItemCount() = products.size + if (footer == null) 0 else 1
    override fun getItemViewType(position: Int) = if (position == products.size) 1 else 0
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        if (viewType == 1) End(MaterialButton(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(-1, -2)
            isAllCaps = false
            setOnClickListener { load() }
        }) else Card(ItemCartProductBinding.inflate(LayoutInflater.from(parent.context), parent, false), parent)

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is End) { holder.b.text = footer; return }
        val p = products[position]
        val n = counts[p.id] ?: 0
        with((holder as Card).b) {
            val density = root.resources.displayMetrics.density
            root.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 16f * density
                setColor(ContextCompat.getColor(root.context, if (n > 0) R.color.pos_selected else R.color.pos_surface))
                setStroke(((if (n > 0) 2 else 1) * density).toInt(),
                    ContextCompat.getColor(root.context, if (n > 0) R.color.pos_primary else R.color.pos_divider))
            }
            holder.list.findViewTreeLifecycleOwner()?.let { cartPhoto.showProductPhoto(it, p.imageUrl) }
            itemSku.text = p.sku
            itemName.text = p.name
            itemPrice.text = productMoney(p.sellingPrice)
            itemStock.stockBadge(p)
            itemName.contentDescription = p.name
            addGoods.contentDescription = if (!p.active) "${p.name} nonaktif"
            else if (p.stock <= 0) "${p.name} habis" else "Tambah ${p.name}"
            units.contentDescription = "${p.name}, $n ${p.unit}"
            stepper.isVisible = n > 0
            addGoods.isVisible = n == 0
            addGoods.text = if (!p.active) "Nonaktif" else if (p.stock > 0) "Tambah" else "Habis"
            units.text = n.toString()
            addGoods.isEnabled = enabled && p.active && p.stock > 0
            more.isEnabled = enabled && p.active && p.stock > n
            less.isEnabled = enabled
            more.contentDescription = "Tambah ${p.name}"
            less.contentDescription = "Kurangi ${p.name}"
            addGoods.setOnClickListener { change(p, 1) }
            more.setOnClickListener { change(p, 1) }
            less.setOnClickListener { change(p, -1) }
        }
    }
}
