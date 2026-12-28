package com.app.pos.feature.report.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import com.app.pos.feature.report.data.ReportHour
import com.app.pos.feature.report.data.ReportPayment
import java.math.BigDecimal
import java.math.RoundingMode

internal fun clock(hour: Int) = hour.toString().padStart(2, '0') + ".00"

// Pertahankan jarak waktu untuk jam kosong. Minimal delapan kolom saat toko baru buka.
internal fun chartHours(input: List<ReportHour>): List<ReportHour> {
    val byHour = input.filter { it.hour in 0..23 }.groupBy { it.hour }
    val all = (0..23).map { hour ->
        val rows = byHour[hour].orEmpty()
        ReportHour(hour, rows.sumOf { it.transactions }, rows.sumOf { it.grandTotal })
    }
    val active = all.filter { it.transactions > 0 || it.grandTotal.signum() > 0 }
    if (active.isEmpty()) return emptyList()
    val first = active.first().hour
    val last = active.last().hour
    val count = (last - first + 1).coerceAtLeast(8)
    val start = ((first + last + 1 - count) / 2).coerceIn(0, 24 - count)
    return all.subList(start, start + count)
}

internal fun fraction(amount: BigDecimal, total: BigDecimal): Float =
    if (total.signum() <= 0) 0f else amount.divide(total, 8, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)

internal fun paymentParts(rows: List<ReportPayment>): List<Float> {
    if (rows.any { it.amount == null || it.amount.signum() < 0 }) return emptyList()
    val total = rows.sumOf { it.amount ?: BigDecimal.ZERO }
    if (total.signum() == 0) return emptyList()
    return rows.map { fraction(requireNotNull(it.amount), total) }
}

internal val paymentColors = intArrayOf(0xff00776d.toInt(),0xffe9a738.toInt(),0xff5567bc.toInt(),
    0xff37bcb1.toInt(),0xffc65c6c.toInt(),0xff496774.toInt(),0xff9774c1.toInt())

internal class PaymentRing(context: Context, private val parts: List<Float>) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val circle = RectF()
    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) * .42f
        val x = width * .5f
        val y = height * .5f
        brush.strokeWidth = r * .30f
        circle.set(x-r, y-r, x+r, y+r)
        var angle = -90f
        for ((i, part) in parts.withIndex()) {
            val span = part * 360f
            if (span <= 0f) continue
            brush.color = paymentColors[i % paymentColors.size]
            val gap = if (part >= 1f) 0f else minOf(2.5f, span * .12f)
            canvas.drawArc(circle, angle + gap/2, span-gap, false, brush)
            angle += span
        }
    }
}

// Ketuk batang atau pakai tombol kiri dan kanan untuk membaca nilai persis.
internal class HourBars(context: Context, val hours: List<ReportHour>) : View(context) {
    private val d = resources.displayMetrics.density
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
    }
    private val peak = hours.maxOf { it.grandTotal }
    private val heights = hours.map { fraction(it.grandTotal, peak) }
    var selected = hours.indexOfFirst { it.grandTotal.compareTo(peak) == 0 }
        private set
    var changed: (ReportHour) -> Unit = {}
    private var touchX = -1f
    init { isClickable = true }
    fun select(index: Int) {
        selected = index.coerceIn(hours.indices)
        changed(hours[selected])
        invalidate()
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> { touchX = event.x; performClick() }
            MotionEvent.ACTION_CANCEL -> touchX = -1f
        }
        return true
    }
    override fun performClick(): Boolean {
        super.performClick()
        if (touchX >= 0 && width > 0) select((touchX * hours.size / width).toInt())
        touchX = -1f
        return true
    }
    override fun onDraw(canvas: Canvas) {
        val step = width.toFloat()/hours.size
        val half = minOf(12*d, step*.33f)
        val base = height - brush.textSize - 11*d
        brush.color = 0xffe5efed.toInt()
        brush.strokeWidth = d
        for (i in 0..3) {
            val y = base - (base-6*d)*i/3
            canvas.drawLine(0f,y,width.toFloat(),y,brush)
        }
        val tick = (brush.measureText("00")*1.8f / step).toInt().coerceAtLeast(1)
        val interval = maxOf(tick+1, (hours.size+5)/6)
        for (i in hours.indices) {
            val x = (i+.5f)*step
            val h = heights[i]
            brush.color = when {
                i == selected -> 0xff00776d.toInt()
                h == 0f -> 0xffdeeae8.toInt()
                else -> 0xff75cfc1.toInt()
            }
            val bar = if (h == 0f) 2*d else maxOf(4*d,h*(base-6*d))
            canvas.drawRoundRect(x-half,base-bar,x+half,base,4*d,4*d,brush)
            if (i % interval == 0) {
                val label = hours[i].hour.toString().padStart(2,'0')
                val w = brush.measureText(label)/2
                brush.color = 0xff526765.toInt()
                canvas.drawText(label,x.coerceIn(w,maxOf(w,width-w)),height-3*d,brush)
            }
        }
    }
}
