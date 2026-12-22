package com.app.pos.feature.purchase.data

import com.app.pos.feature.auth.data.StaffProfile
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.*

fun StaffProfile.canPurchase() = role in setOf("ADMIN","SUPERVISOR","WAREHOUSE") && "PURCHASE" in menus

fun todayPo(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun validPoDate(raw: String): Boolean = raw.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) &&
        runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(raw) }.getOrNull() != null

data class PoSupplier(val id: Long, val name: String)
data class PoStaff(val fullName: String?)
data class PoItem(val productId: Long, val qty: Int, val costPrice: BigDecimal)
data class PoLine(val productId: Long, val productName: String, val sku: String, val unit: String,
                  val qty: Int, val costPrice: BigDecimal) {
    fun amount() = costPrice.multiply(qty.toBigDecimal())
    fun item() = PoItem(productId, qty, costPrice.stripTrailingZeros().let { if (it.scale()<0) it.setScale(0) else it })
}

data class Purchase(
    val id: Long, val purchaseNo: String, val supplier: PoSupplier, val status: String,
    val purchaseDate: String, val supplierInvoiceNo: String?, val note: String?,
    val totalQty: Int, val totalAmount: BigDecimal, val items: List<PoLine>?,
    val createdBy: PoStaff?, val receivedBy: PoStaff?, val receivedAt: String?,
    val cancelledBy: PoStaff?, val cancelledAt: String?, val cancelReason: String?
) {
    fun draft() = PoDraft(supplier, purchaseDate, supplierInvoiceNo.orEmpty(), note.orEmpty(), items.orEmpty())
}

data class PurchaseRequest(val supplierId: Long, val purchaseDate: String,
                           val supplierInvoiceNo: String?, val note: String?, val items: List<PoItem>)
data class CancelPurchase(val reason: String)

data class PoDraft(val supplier: PoSupplier? = null, val date: String = todayPo(),
                   val invoice: String = "", val note: String = "", val lines: List<PoLine> = emptyList()) {
    fun amount(): BigDecimal = lines.fold(BigDecimal.ZERO) { n, row -> n + row.amount() }
    fun request(): PurchaseRequest {
        val id = requireNotNull(supplier?.id) { "Pilih supplier." }
        require(id > 0 && validPoDate(date)) { "Periksa supplier dan tanggal." }
        require(lines.isNotEmpty()) { "Tambahkan barang." }
        require(lines.distinctBy { it.productId }.size == lines.size) { "Produk sudah ada di daftar." }
        require(lines.all { it.productId > 0 && it.qty > 0 && it.costPrice.signum() >= 0 }) {
            "Jumlah minimal 1 dan harga beli tidak boleh negatif."
        }
        return PurchaseRequest(id, date, invoice.trim().ifEmpty { null }, note.trim().ifEmpty { null },
            lines.map { it.item() }.sortedBy { it.productId })
    }
}

data class PoFilter(val status: String? = null, val search: String = "",
                    val supplier: PoSupplier? = null, val from: String = "", val to: String = "") {
    fun checkDates() {
        require((from.isBlank() || validPoDate(from)) && (to.isBlank() || validPoDate(to))) {
            "Gunakan tanggal yyyy-MM-dd."
        }
        require(from.isBlank() || to.isBlank() || from <= to) { "Tanggal akhir terlalu awal." }
    }
}
data class PoPage(val rows: List<Purchase>, val next: Int?)
