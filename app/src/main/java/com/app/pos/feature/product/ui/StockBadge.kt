package com.app.pos.feature.product.ui

import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import com.app.pos.R
import com.app.pos.feature.product.data.Product
import kotlin.math.roundToInt

internal enum class Availability { OFF, EMPTY, LOW, READY }

internal fun Product.availability() = when {
    !active -> Availability.OFF
    stock <= 0 -> Availability.EMPTY
    lowStock -> Availability.LOW
    else -> Availability.READY
}

internal fun Product.stockLabel(): String = when (availability()) {
    Availability.EMPTY -> "Habis"
    Availability.LOW -> "Menipis · $stock $unit"
    else -> "Stok $stock $unit"
}

internal fun TextView.stockBadge(p: Product) {
    val (ink, fill) = when (p.availability()) {
        Availability.OFF -> R.color.pos_muted to R.color.pos_surface_soft
        Availability.EMPTY -> R.color.pos_error to R.color.pos_error_bg
        Availability.LOW -> R.color.pos_warning to R.color.pos_warning_bg
        Availability.READY -> R.color.pos_on_mint to R.color.pos_selected
    }
    text = p.stockLabel()
    setTextColor(context.getColor(ink))
    val scale = resources.displayMetrics.density
    background = GradientDrawable().apply {
        cornerRadius = 8f * scale
        setColor(context.getColor(fill))
    }
    val x = (8 * scale).roundToInt()
    val y = (4 * scale).roundToInt()
    setPadding(x,y,x,y)
}
