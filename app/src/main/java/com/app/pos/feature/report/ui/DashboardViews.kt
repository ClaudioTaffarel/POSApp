package com.app.pos.feature.report.ui

import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.app.pos.R
import com.app.pos.feature.product.ui.showProductPhoto
import com.app.pos.feature.report.data.*
import kotlinx.coroutines.*
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

internal class DashboardViews(
    private val body: LinearLayout, private val owner: LifecycleOwner, private val vm: ReportViewModel
) {
    private val ctx = body.context
    private val density = ctx.resources.displayMetrics.density
    private val config = ctx.resources.configuration
    private val compact = config.screenWidthDp < 340 || config.fontScale > 1.30f
    private val number = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = 2
    }
    private var photos: Job? = null
    fun cancelPhotos() { photos?.cancel(); photos = null }
    private fun money(n: BigDecimal?) = n?.let { "Rp" + number.format(it) } ?: "—"
    private fun dp(v: Int) = (density*v).roundToInt()
    private fun tone(id: Int) = ctx.getColor(id)
    private fun text(value: String, size: Int, color: Int = R.color.pos_text, strong: Boolean = false) =
        TextView(ctx).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(tone(color))
            if (strong) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
    private fun box(horizontal: Boolean = false) = LinearLayout(ctx).apply {
        orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun View.pad(x: Int, y: Int = x) = setPadding(dp(x),dp(y),dp(x),dp(y))
    private fun View.action(block: () -> Unit) {
        val a = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        foreground = a.getDrawable(0)
        a.recycle()
        isFocusable = true
        setOnClickListener { block() }
    }
    private fun LinearLayout.put(child: View, top: Int = 0, start: Int = 0,
                                 w: Int = -1, h: Int = -2, weight: Float = 0f) {
        addView(child, LinearLayout.LayoutParams(w,h,weight).apply {
            topMargin = dp(top)
            marginStart = dp(start)
        })
    }
    private fun shape(fill: Int, radius: Int, border: Boolean = false) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (border) setStroke(dp(1),tone(R.color.pos_divider))
    }
    private fun panel() = box().apply {
        background = shape(Color.WHITE,18,true)
        pad(14)
    }
    private fun title(s: String) = text(s,17,strong=true)
    private fun pair(a: View, b: View) {
        if (compact) { body.put(a,10); body.put(b,10); return }
        val line = box(true)
        line.put(a,w=0,h=-1,weight=1f)
        line.put(b,start=10,w=0,h=-1,weight=1f)
        body.put(line,10)
    }

    fun show(data: DailyDashboard, stockAllowed: Boolean, openStock: () -> Unit, pickDate: () -> Unit) {
        cancelPhotos()
        val t = data.totals
        val hero = box().apply {
            background = object : GradientDrawable(Orientation.TL_BR,
                intArrayOf(0xff043f40.toInt(),0xff007d70.toInt())) {
                private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x19afffea
                    style = Paint.Style.STROKE
                    strokeWidth = dp(12).toFloat()
                }
                override fun draw(canvas: Canvas) {
                    super.draw(canvas)
                    for (radius in listOf(44,68,92)) {
                        canvas.drawCircle(bounds.width()+dp(14).toFloat(),bounds.height()+dp(18).toFloat(),
                            dp(radius).toFloat(),arc)
                    }
                }
            }.apply { cornerRadius = dp(21).toFloat() }
            clipToOutline = true
            pad(18,15)
        }
        val top = box(!compact)
        top.put(text("Total penjualan",15,R.color.pos_on_primary,true),
            w=if (compact) -1 else 0,weight=if (compact) 0f else 1f)
        val date = text(ReportDates.label(data.date)+"  ▾",13,R.color.pos_on_primary,true).apply {
            background = shape(0x25ffffff,18)
            pad(10,6)
        }
        top.put(date,top=if (compact) 6 else 0,w=-2)
        hero.put(top)
        val total = money(t.grandTotal)
        hero.put(text(total, if (total.length > 14) 24 else 30,R.color.pos_on_primary,true),5)
        val void = if (t.voidTransactions > 0) "    ·    ${t.voidTransactions} void (${money(t.voidAmount)})" else ""
        hero.put(text("Termasuk pajak$void",13,R.color.pos_mint),5)
        hero.action(pickDate)
        hero.contentDescription = "Penjualan $total termasuk pajak$void. Ubah tanggal ${ReportDates.label(data.date)}"
        body.put(hero)

        pair(metric("Transaksi",number.format(t.transactions),R.drawable.ic_pos, Tile.BLUE),
            metric("Barang terjual",number.format(t.itemsSold),R.drawable.ic_bag, Tile.VIOLET))
        pair(metric("Laba kotor",money(t.grossProfit),R.drawable.ic_report, Tile.GREEN, negative=t.grossProfit?.signum()==-1),
            metric("Rata-rata transaksi",money(t.averageTransaction),R.drawable.ic_dashboard, Tile.ORANGE))
        hourly(data.hourlySales.orEmpty())
        val low = metric(if (stockAllowed) "Stok menipis  ›" else "Stok menipis",
            "${data.lowStockCount} produk",R.drawable.ic_stock, Tile.ROSE)
        if (stockAllowed) low.action(openStock)
        pair(metric("Shift terbuka",number.format(data.openShifts),R.drawable.ic_history, Tile.INDIGO),low)
        ranking(data)
        payments(data.payments.orEmpty())
    }

    // Warna hanya untuk kartu Dashboard. Tema utama aplikasi tetap sama.
    private enum class Tile(val fill: Long, val ink: Long) {
        BLUE(0xFFEAF3FF, 0xFF195CA6),
        VIOLET(0xFFF4EEFF, 0xFF7440AE),
        GREEN(0xFFE8F7EE, 0xFF166743),
        ORANGE(0xFFFFF2E2, 0xFF974407),
        INDIGO(0xFFEEEDFF, 0xFF4746A0),
        ROSE(0xFFFFEDF1, 0xFFA2294C)
    }

    private fun metric(label: String, value: String, icon: Int, palette: Tile,
                       negative: Boolean = false): LinearLayout {
        val tile = panel()
        tile.pad(12)
        val colors = if (negative) Tile.ROSE else palette
        val ink = colors.ink.toInt()
        tile.background = shape(colors.fill.toInt(), 18)
        val head = box(true)
        val img = ImageView(ctx).apply {
            setImageResource(icon)
            setColorFilter(ink)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        head.put(img,w=dp(18),h=dp(18))
        head.put(text(label,13,strong=true).apply { setTextColor(ink) },start=6,w=0,weight=1f)
        tile.put(head)
        val color = if (negative) R.color.pos_error else R.color.pos_text
        val amount = text(value,21,color,true)
        // Pakai nominal lengkap. Jika terlalu panjang, izinkan baris tambahan.
        val limit = dp(if (compact) config.screenWidthDp-68 else (config.screenWidthDp-46)/2-28)
        var sp = 21
        while (amount.paint.measureText(value)>limit && sp>15) amount.textSize = (--sp).toFloat()
        tile.put(amount,6)
        return tile
    }

    private fun hourly(input: List<ReportHour>) {
        val card = panel()
        body.put(card,14)
        card.put(title("Penjualan per jam"))
        val hours = chartHours(input)
        if (hours.isEmpty()) {
            card.put(text("Belum ada penjualan.",14,R.color.pos_muted),10)
            return
        }
        val bars = HourBars(ctx,hours)
        val label = text("",14,R.color.pos_muted)
        val amount = text("",19,R.color.pos_on_mint,true)
        val previous = text("‹",25,R.color.pos_secondary,true)
        val next = text("›",25,R.color.pos_secondary,true)
        val controls = box(true)
        val info = box()
        info.put(amount)
        info.put(label,1)
        info.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        controls.put(info,w=0,weight=1f)
        for (button in listOf(previous,next)) {
            button.gravity = Gravity.CENTER
            button.background = shape(tone(R.color.pos_selected),14)
            controls.put(button,start=5,w=dp(48),h=dp(48))
        }
        card.put(controls,10)
        card.put(bars,10,h=dp(if (compact) 148 else 126))
        previous.contentDescription = "Jam sebelumnya"
        next.contentDescription = "Jam berikutnya"
        previous.action { bars.select(bars.selected-1) }
        next.action { bars.select(bars.selected+1) }
        bars.changed = { h ->
            amount.text = money(h.grandTotal)
            label.text = "${clock(h.hour)}   ·   ${h.transactions} transaksi"
            previous.isEnabled = bars.selected > 0
            next.isEnabled = bars.selected < hours.lastIndex
            for (v in listOf(previous,next)) v.alpha = if (v.isEnabled) 1f else .4f
            bars.contentDescription = "Penjualan pukul ${clock(h.hour)}, ${amount.text}, ${h.transactions} transaksi"
        }
        bars.select(bars.selected)
    }

    private fun ranking(report: DailyDashboard) {
        val card = panel()
        card.put(title("Produk teratas"))
        body.put(card,14)
        val rows = report.topProducts.orEmpty().take(5)
        if (rows.isEmpty()) { card.put(text("Belum ada produk terjual.",14,R.color.pos_muted),8); return }
        val images = mutableListOf<Pair<String,ImageView>>()
        for ((index,p) in rows.withIndex()) {
            if (index>0) card.put(View(ctx).apply { setBackgroundColor(tone(R.color.pos_divider)) },h=dp(1))
            val row = box(true).apply { pad(0,11) }
            val img = ImageView(ctx)
            img.showProductPhoto(owner,null)
            row.put(img,w=dp(52),h=dp(52))
            images.add(p.sku to img)
            val content = box()
            content.put(text(p.productName,15,strong=true))
            val detail = text("${p.sku}   ·   Laba ${money(p.grossProfit)}",13,R.color.pos_muted)
            val sales = box(!compact)
            sales.put(text("${p.qtySold} ${p.unit}",13,R.color.pos_muted),
                w=if (compact) -1 else 0,weight=if (compact) 0f else 1f)
            sales.put(text(money(p.revenue),14,R.color.pos_on_mint,true),w=-2)
            content.put(sales,4)
            content.put(detail,5)
            detail.visibility = View.GONE
            row.put(content,start=11,w=0,weight=1f)
            row.action { detail.visibility = if (detail.visibility == View.GONE) View.VISIBLE else View.GONE }
            card.put(row)
        }
        photos = owner.lifecycleScope.launch {
            images.groupBy { it.first }.forEach { (sku, matches) ->
                launch {
                    val url = vm.photoFor(report,sku)
                    ensureActive()
                    matches.forEach { it.second.showProductPhoto(owner,url) }
                }
            }
        }
    }

    private fun payments(rows: List<ReportPayment>) {
        val card = panel()
        body.put(card,14)
        card.put(title("Metode pembayaran"))
        if (rows.isEmpty()) { card.put(text("Belum ada pembayaran.",14,R.color.pos_muted),8); return }
        val parts = paymentParts(rows)
        val stacked = compact || config.screenWidthDp < 360 || config.fontScale > 1.1f
        val panel = box(!stacked)
        panel.gravity = Gravity.CENTER
        if (parts.isNotEmpty()) {
            val frame = FrameLayout(ctx)
            frame.addView(PaymentRing(ctx,parts),-1,-1)
            val count = rows.sumOf { it.count.toLong() }
            if (count < 10000 && config.fontScale <= 1.2f) {
                frame.addView(text(number.format(count),18,strong=true).apply {
                    gravity = Gravity.CENTER
                    contentDescription = "$count pembayaran"
                },-1,-1)
            }
            val size = dp(if (stacked) 132 else 106)
            panel.put(frame,w=size,h=size)
        }
        val list = box()
        rows.forEachIndexed { i,p ->
            val row = box(true)
            row.put(View(ctx).apply { background = shape(paymentColors[i%paymentColors.size],6) },
                w=dp(10),h=dp(10))
            val values = box()
            values.put(text("${p.label ?: p.method}  (${p.count})",13,R.color.pos_muted))
            values.put(text(money(p.amount),15,strong=true))
            row.put(values,start=9,w=0,weight=1f)
            list.put(row,if (i==0) 0 else 10)
        }
        panel.put(list,top=if (stacked) 12 else 0,start=if (!stacked && parts.isNotEmpty()) 14 else 0,
            w=if (stacked) -1 else 0,weight=if (stacked) 0f else 1f)
        card.put(panel,14)
    }
}
