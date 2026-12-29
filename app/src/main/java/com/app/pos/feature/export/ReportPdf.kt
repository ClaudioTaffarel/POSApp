package com.app.pos.feature.export

import android.graphics.*
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.text.NumberFormat
import java.util.Locale

fun ReportFile.writePdf(output: OutputStream) {
    val report = this
    val ink = Color.rgb(22,46,48)
    val teal = Color.rgb(0,100,94)
    val mint = Color.rgb(227,245,242)
    val numbers = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = 12
    }
    val doc = PdfDocument()
    try {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var page: PdfDocument.Page? = null
        var y = 0f
        var pageNo = 0
        fun canvas() = requireNotNull(page).canvas
        fun label(s: String,x: Float,base: Float,size: Float,bold: Boolean = false,color: Int = ink,
                  right: Boolean = false) {
            paint.textSize = size
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.color = color
            paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            canvas().drawText(s,x,base,paint)
        }
        fun rect(top: Float, bottom: Float, color: Int) {
            paint.color = color
            canvas().drawRect(32f,top,810f,bottom,paint)
        }
        fun begin() {
            page?.let { doc.finishPage(it) }
            page = doc.startPage(PdfDocument.PageInfo.Builder(842,595,++pageNo).create())
            label("POSApp   /   " + report.title,32f,42f,19f,true,teal)
            label(report.period,810f,42f,11f,right=true)
            rect(54f,56f,teal)
            label("Nominal dalam rupiah",32f,575f,9f,color=teal)
            label("Halaman $pageNo",810f,575f,9f,right=true)
            y = 66f
        }
        fun wrap(s: String,width: Float): List<String> {
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 10f
            val lines = mutableListOf<String>()
            var rest = s.replace(Regex("\\s+")," ").trim()
            while (rest.isNotEmpty()) {
                val fit = paint.breakText(rest,true,width,null).coerceAtLeast(1)
                val len = if (fit >= rest.length) rest.length
                else rest.lastIndexOf(' ',fit).takeIf { it > 0 } ?: fit
                lines += rest.take(len)
                rest = rest.drop(len).trimStart()
            }
            return lines.ifEmpty { listOf("–") }
        }
        try {
            begin()
            for (part in sections) {
                val shares = if (part.columns.size == 7) listOf(202,104,70,70,114,104,114)
                else List(part.columns.size) { 778 / part.columns.size }
                val left = shares.runningFold(32f) { a,b -> a + b }
                fun header() {
                    label(part.name,32f,y+14,12f,true,teal)
                    y += 22
                    rect(y,y+23,teal)
                    part.columns.forEachIndexed { i,s ->
                        label(s,left[i]+5,y+15,9f,true,Color.WHITE)
                    }
                    y += 23
                }
                if (y > 463f) begin()
                header()
                if (part.rows.isEmpty()) {
                    label("Tidak ada data.",38f,y+16,10f)
                    y += 24
                }
                part.rows.forEachIndexed { index, row ->
                    val lines = row.mapIndexed { i,v ->
                        wrap(when(v) {
                            null -> "–"
                            is Number -> numbers.format(v)
                            else -> v.toString()
                        },shares[i]-12f)
                    }
                    val count = lines.maxOf { it.size }
                    var offset = 0
                    while (offset < count) {
                        if (y + 21 > 554 || (offset == 0 && count <= 32 && y + count*13 + 8 > 554)) {
                            begin()
                            header()
                        }
                        val take = minOf(count-offset, ((554-y-8)/13).toInt())
                        val height = 8 + take*13
                        if (index % 2 == 0) rect(y,y+height,mint)
                        lines.forEachIndexed { col, chunks ->
                            val right = row[col] is Number
                            val x = if (right) left[col+1]-6 else left[col]+5
                            for (k in 0 until take) chunks.getOrNull(offset+k)?.let {
                                label(it,x,y+13+k*13,10f,right=right)
                            }
                        }
                        y += height
                        offset += take
                    }
                }
                y += 12
            }
        } finally { page?.let { doc.finishPage(it) } }
        doc.writeTo(output)
    } finally {
        doc.close()
    }
}
