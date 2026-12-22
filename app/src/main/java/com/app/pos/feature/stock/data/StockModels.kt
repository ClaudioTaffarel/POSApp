package com.app.pos.feature.stock.data

import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.Product
import com.app.pos.feature.purchase.data.canPurchase
import java.text.SimpleDateFormat
import java.util.Locale

private val stockRoles = setOf("ADMIN", "SUPERVISOR", "WAREHOUSE")
fun StaffProfile.canSeeStock() = role in stockRoles && "STOCK" in menus
fun StaffProfile.canSeeCounts() = role in stockRoles && "STOCK_OPNAME" in menus

data class StockActor(val fullName: String?)
data class StockProduct(val id: Long, val name: String, val code: String?)
data class Movement(
    val id: Long, val product: StockProduct, val type: String, val typeLabel: String?,
    val qtyChange: Int, val stockBefore: Int, val stockAfter: Int, val referenceNo: String?,
    val note: String?, val createdBy: StockActor?, val createdAt: String
) {
    fun balanced() = stockBefore.toLong() + qtyChange == stockAfter.toLong() && stockAfter >= 0
    fun canOpen(user: StaffProfile) = user.canSeeStock() && !referenceNo.isNullOrBlank() && when (type) {
        "PURCHASE" -> user.canPurchase()
        "SALE", "SALE_VOID" -> user.role in setOf("ADMIN", "SUPERVISOR") && "SALES_HISTORY" in user.menus
        "ADJUSTMENT" -> user.canSeeCounts()
        else -> false
    }
}

data class CountLine(val productId: Long, val sku: String?, val productName: String,
                     val systemQty: Int, val actualQty: Int, val difference: Int, val reason: String?)
data class StockCount(val id: Long, val adjustmentNo: String, val note: String?,
                      val itemCount: Int, val totalDifference: Int, val createdBy: StockActor?,
                      val createdAt: String, val items: List<CountLine>?)
data class StockPage<T>(val rows: List<T>, val next: Int?)

val movementTypes = linkedMapOf("INITIAL" to "Stok awal", "PURCHASE" to "Pembelian",
    "SALE" to "Penjualan", "SALE_VOID" to "Void penjualan", "ADJUSTMENT" to "Opname")

data class StockFilter(val from: String = "", val to: String = "", val type: String? = null,
                       val reference: String = "") {
    fun validate() {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        for (v in listOf(from, to)) {
            require(v.isEmpty() || (v.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) &&
                    runCatching { format.parse(v) }.getOrNull() != null)) { "Gunakan tanggal yang valid, yyyy-MM-dd." }
        }
        require(from.isEmpty() || to.isEmpty() || from <= to) { "Tanggal akhir terlalu awal." }
        require(type == null || type in movementTypes) { "Jenis mutasi tidak dikenal." }
    }
}

fun Int.signedQty() = if (this > 0) "+$this" else toString()
fun List<Product>.lowItems(query: String): List<Product> {
    val term = query.trim()
    return filter { it.active && it.stock <= it.minStock &&
            (it.name.contains(term, true) || it.sku.contains(term, true) || it.barcode == term) }
        .sortedWith(compareBy<Product> { it.stock }.thenBy { it.name })
}
