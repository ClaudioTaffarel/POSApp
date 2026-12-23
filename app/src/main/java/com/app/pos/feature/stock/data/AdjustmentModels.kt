package com.app.pos.feature.stock.data

import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.Product
import com.app.pos.feature.product.data.canBrowseProducts

fun StaffProfile.canMakeCount() = canSeeCounts() && canBrowseProducts()

// Hanya tiga atribut ini yang dikirim per barang. Server menghitung selisihnya.
data class AdjustmentItem(val productId: Long, val actualQty: Int, val reason: String?)
data class AdjustmentRequest(val note: String?, val items: List<AdjustmentItem>)

data class CountEntry(
    val productId: Long, val sku: String, val name: String, val unit: String,
    val systemQty: Int, val actualQty: Int, val reason: String
) {
    val delta get() = actualQty - systemQty

    fun check() {
        require(productId > 0 && systemQty >= 0) { "Periksa data produk." }
        require(actualQty >= 0) { "Jumlah fisik minimal 0." }
        require(delta == 0 || reason.isNotBlank()) { "Isi alasan selisih." }
    }

    companion object {
        fun from(p: Product, qty: Int, reason: String): CountEntry {
            require(p.active) { "Produk tidak aktif." }
            return CountEntry(p.id, p.sku, p.name, p.unit, p.stock, qty, reason.trim())
                .also { it.check() }
        }
    }
}

data class CountDraft(val rows: List<CountEntry> = emptyList(), val note: String = "") {
    val changed get() = rows.count { it.delta != 0 }
    val difference get() = rows.sumOf { it.delta.toLong() }

    fun put(entry: CountEntry): CountDraft {
        entry.check()
        val at = rows.indexOfFirst { it.productId == entry.productId }
        require(at >= 0 || rows.size < 500) { "Maksimal 500 produk per opname." }
        return copy(rows = if (at < 0) rows + entry else rows.toMutableList().apply { set(at, entry) })
    }

    fun request(): AdjustmentRequest {
        require(rows.size in 1..500) { "Pilih 1 sampai 500 produk." }
        require(rows.distinctBy { it.productId }.size == rows.size) { "Produk ganda." }
        return AdjustmentRequest(note.trim().ifBlank { null }, rows.map {
            it.check()
            AdjustmentItem(it.productId, it.actualQty, it.reason.trim().ifEmpty { null })
        })
    }
}

// Jika balasan tidak lengkap, jangan menebak apakah stok berubah.
internal fun StockCount.matches(body: AdjustmentRequest): Boolean {
    val lines = items ?: return false
    if (id <= 0 || adjustmentNo.isNullOrBlank() || itemCount != body.items.size ||
        lines.size != itemCount || lines.distinctBy { it.productId }.size != itemCount) return false
    val wanted = body.items.associateBy { it.productId }
    return lines.all {
        wanted[it.productId]?.actualQty == it.actualQty && it.systemQty >= 0 &&
                it.actualQty - it.systemQty == it.difference
    } && lines.sumOf { it.difference.toLong() } == totalDifference.toLong()
}
