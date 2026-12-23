package com.app.pos.feature.report.ui

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.app.pos.R
import com.app.pos.feature.report.data.*
import com.google.android.material.button.MaterialButton
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

// Baris laporan dibuat sesuai jumlah hasil API, tanpa file XML per jenis laporan.
internal class ReportViews(private val body: LinearLayout) {
    private val ctx = body.context
    private val number = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = 2
    }
    private fun money(value: BigDecimal?) = value?.let { "Rp" + number.format(it) } ?: "—"
    private fun percent(value: BigDecimal?) = value?.let { number.format(it) + "%" } ?: "—"
    private fun dp(n: Int) = (ctx.resources.displayMetrics.density * n).roundToInt()
    private fun color(id: Int) = ctx.getColor(id)
    private fun label(value: String, size: Int = 15, strong: Boolean = false,
                      tone: Int = R.color.pos_text) = TextView(ctx).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color(tone))
        if (strong) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun section(title: String) {
        body.addView(label(title, 17, true).apply { setPadding(0,dp(22),0,dp(6)) })
    }
    private fun empty(text: String = "Belum ada data.") {
        body.addView(label(text, 14, false, R.color.pos_muted).apply { setPadding(0,dp(10),0,dp(12)) })
    }
    fun tab(title: String) = label(title, 14, true).apply {
        minHeight = dp(48)
        gravity = Gravity.CENTER
        setPadding(dp(14),0,dp(14),0)
        isFocusable = true
    }
    fun select(tab: TextView, selected: Boolean) {
        tab.isSelected = selected
        tab.setTextColor(color(if (selected) R.color.pos_on_mint else R.color.pos_muted))
        tab.background = if (selected) GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(color(R.color.pos_mint))
        } else null
    }
    private fun hero(title: String, value: String, caption: String) {
        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_panel)
            setPadding(dp(16),dp(16),dp(16),dp(16))
            addView(label(title, 14, true, R.color.pos_secondary))
            addView(label(value, 26, true).apply { setPadding(0,dp(3),0,dp(6)) })
            addView(label(caption, 14, false, R.color.pos_muted))
        }, -1, -2)
    }

    private fun row(name: String, value: String, detail: String? = null) {
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0,dp(12),0,dp(if (detail == null) 12 else 3))
        }
        line.addView(label(name).apply { setPadding(0,0,dp(6),0) }, LinearLayout.LayoutParams(0,-2,1f))
        line.addView(label(value,15,true,R.color.pos_on_mint).apply {
            gravity = Gravity.END
            maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.48).toInt()
        })
        body.addView(line,-1,-2)
        if (detail != null) body.addView(label(detail,13,false,R.color.pos_muted).apply {
            setPadding(0,0,0,dp(12))
        })
        body.addView(View(ctx).apply { setBackgroundColor(color(R.color.pos_divider)) },-1,dp(1))
    }

    private fun totals(t: ReportTotals, full: Boolean) {
        hero("Total penjualan termasuk pajak", money(t.grandTotal),
            "${t.transactions} transaksi   ·   ${t.itemsSold} barang terjual")
        row("Laba kotor", money(t.grossProfit))
        row("Rata-rata transaksi", money(t.averageTransaction))
        row("Void (${t.voidTransactions})", money(t.voidAmount))
        if (full) {
            row("Subtotal", money(t.subtotal))
            row("Diskon", money(t.totalDiscount))
            row("Penjualan bersih", money(t.netSales))
            row("Pajak", money(t.taxAmount))
            row("HPP", money(t.totalCost))
            row("Margin kotor", percent(t.grossMarginPercent))
        }
    }
    private fun hours(all: List<ReportHour>) {
        section("Penjualan per jam")
        val peak = all.maxOfOrNull { it.grandTotal } ?: BigDecimal.ZERO
        if (peak.signum() == 0) return empty("Belum ada penjualan.")
        all.sortedBy { it.hour }.filter { it.transactions > 0 || it.grandTotal.signum() > 0 }.forEach { h ->
            val title = h.hour.toString().padStart(2,'0') + ".00"
            val track = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 1f
                setBackgroundColor(color(R.color.pos_surface_soft))
            }
            val part = h.grandTotal.divide(peak, 5, java.math.RoundingMode.HALF_UP).toFloat()
            track.addView(View(ctx).apply { setBackgroundColor(color(R.color.pos_primary)) },
                LinearLayout.LayoutParams(0,dp(8),part))
            val amount = money(h.grandTotal)
            val count = label("${h.transactions} transaksi", 14, false, R.color.pos_muted)
            count.isVisible = false
            val bar = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                minimumHeight = dp(52)
                setPadding(0,dp(8),0,dp(8))
                addView(label("$title     $amount",14,true))
                addView(track,-1,dp(8))
                addView(count)
                contentDescription = "Pukul $title, $amount, ${h.transactions} transaksi"
                isFocusable = true
                setOnClickListener { count.isVisible = !count.isVisible }
            }
            body.addView(bar,-1,-2)
        }
    }

    private fun products(rows: List<ReportProduct>) {
        if (rows.isEmpty()) empty()
        rows.forEachIndexed { i, p ->
            row("${i+1}. ${p.productName}", money(p.revenue),
                "${p.sku}   ·   ${p.qtySold} ${p.unit}   ·   Laba ${money(p.grossProfit)}")
        }
    }
    private fun payments(list: List<ReportPayment>) {
        section("Metode pembayaran")
        if (list.isEmpty()) empty()
        list.forEach { row(it.label ?: it.method, money(it.amount), "${it.count} pembayaran") }
    }
    private fun low(count: Int, allowed: Boolean, open: () -> Unit) {
        if (!allowed) row("Stok menipis", "$count produk")
        else body.addView(MaterialButton(ctx).apply {
            text = "Stok menipis · $count produk"
            isAllCaps = false
            setOnClickListener { open() }
        },-1,-2)
    }

    private fun days(data: List<ReportDay>) {
        section("Rincian harian")
        if (data.isEmpty()) return empty()
        val sorted = data.sortedByDescending { it.date }
        var offset = 0
        val next = MaterialButton(ctx)
        fun append() {
            body.removeView(next)
            sorted.drop(offset).take(14).forEach { d ->
                row(ReportDates.label(d.date), money(d.grandTotal),
                    "${d.transactions} transaksi   ·   ${d.itemsSold} barang   ·   Laba ${money(d.grossProfit)}")
                offset++
            }
            if (offset < sorted.size) {
                next.text = "Lihat hari sebelumnya"
                body.addView(next,-1,-2)
            }
        }
        next.setOnClickListener { append() }
        append()
    }

    fun show(data: ReportResult, seeStock: Boolean, openStock: () -> Unit) {
        when (data) {
            is DailyDashboard -> {
                totals(data.totals, false)
                hours(data.hourlySales.orEmpty())
                row("Shift terbuka", data.openShifts.toString())
                low(data.lowStockCount, seeStock, openStock)
                section("Produk teratas")
                products(data.topProducts.orEmpty().take(5))
                payments(data.payments.orEmpty())
            }
            is SalesSummary -> {
                totals(data.totals, true)
                days(data.daily)
            }
            is ProductRanking -> products(data.rows)
            is CategorySales -> {
                if (data.rows.isEmpty()) empty()
                data.rows.forEach { row(it.categoryName ?: "Tanpa kategori",money(it.revenue),
                    "${it.qtySold} terjual   ·   Kontribusi ${percent(it.contributionPercent)}\nLaba ${money(it.grossProfit)}") }
            }
            is CashierSales -> {
                if (data.rows.isEmpty()) empty()
                data.rows.forEach { row(it.fullName ?: it.username,money(it.totalSales),
                    "${it.transactions} transaksi   ·   Rata-rata ${money(it.averageTransaction)}") }
            }
            is PaymentSales -> payments(data.rows)
            is InventoryValue -> {
                section("Persediaan saat ini")
                hero("Nilai modal",money(data.totalCostValue),
                    "${data.totalProducts} produk   ·   ${data.totalStockQty} unit")
                row("Nilai jual", money(data.totalRetailValue))
                row("Potensi laba", money(data.potentialProfit))
                low(data.lowStockCount, seeStock, openStock)
                section("Modal per kategori")
                if (data.categories.isNullOrEmpty()) empty()
                data.categories.orEmpty().forEach {
                    row(it.categoryName ?: "Tanpa kategori",money(it.costValue),
                        "${it.productCount} produk   ·   ${it.stockQty} unit\nNilai jual ${money(it.retailValue)}")
                }
            }
        }
    }
}
