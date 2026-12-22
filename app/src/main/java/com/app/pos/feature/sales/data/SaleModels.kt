package com.app.pos.feature.sales.data

// Semua nominal dalam rupiah. discount berlaku per unit.
data class SaleItem(val productId: Long, val qty: Int, val discount: Long)

data class Tender(val method: String, val amount: Long, val referenceNo: String? = null)

data class SaleDraft(
    val customerId: Long?, val items: List<SaleItem>, val transactionDiscount: Long,
    val payments: List<Tender>?, val note: String?
)

data class QuotedItem(
    val productId: Long, val qty: Int, val unitPrice: Long, val discount: Long,
    val subtotal: Long, val stockAvailable: Int?
)

data class SaleCustomer(val id: Long)

data class SalePreview(
    val customer: SaleCustomer?, val items: List<QuotedItem>, val totalQty: Int,
    val subtotal: Long, val totalDiscount: Long, val taxPercent: Double, val taxAmount: Long,
    val grandTotal: Long, val totalPaid: Long, val changeAmount: Long,
    val remainingAmount: Long, val pointsEarned: Int
)

// GET /sales mengirim ringkasan. GET /sales/{id} juga membawa items dan payments.
data class SaleParty(val id: Long, val name: String?, val fullName: String?)

data class SoldLine(
    val productId: Long,
    val productName: String,
    val qty: Int,
    val unitPrice: Long,
    val discount: Long,
    val subtotal: Long
)

data class Invoice(
    val id: Long,
    val invoiceNo: String,
    val saleDate: String,
    val status: String,

    val statusLabel: String?,
    val cashier: SaleParty?,
    val customer: SaleParty?,
    val shift: SaleParty?,
    val totalQty: Int,

    val grandTotal: Long,
    val subtotal: Long,
    val totalDiscount: Long,
    val transactionDiscount: Long,
    val taxAmount: Long,

    val totalPaid: Long,
    val changeAmount: Long,
    val pointsEarned: Int,
    val items: List<SoldLine>?,
    val payments: List<Tender>?,

    val note: String?,
    val voidReason: String?,
    val voidedBy: SaleParty? = null,
    val voidedAt: String? = null,

    val totalCost: Long? = null,
    val grossProfit: Long? = null
)
data class Receipt(val invoiceNo: String, val status: String, val receiptText: String)

data class SalesPage(val rows: List<Invoice>, val next: Int?)

data class PendingSale(
    val cashierId: Long,
    val shiftId: Long,
    val draft: SaleDraft,
    val total: Long,
    val startedAt: Long = System.currentTimeMillis()
) {
    // Waktu tetap harus dicek kasir karena jam perangkat dan server bisa berbeda.
    fun matches(row: Invoice): Boolean {
        val paymentOrder = compareBy<Tender>({ it.method }, { it.amount }, { it.referenceNo.orEmpty() })
        return row.cashier?.id == cashierId && row.shift?.id == shiftId && total == row.grandTotal &&
                draft.customerId == row.customer?.id && draft.transactionDiscount == row.transactionDiscount &&
                draft.items.sortedBy { it.productId } == row.items?.map {
            SaleItem(it.productId, it.qty, it.discount)
        }?.sortedBy { it.productId } &&
                draft.payments.orEmpty().map { it.copy(referenceNo = it.referenceNo.orEmpty()) }
                    .sortedWith(paymentOrder) == row.payments?.map {
            it.copy(referenceNo = it.referenceNo.orEmpty())
        }?.sortedWith(paymentOrder)
    }
}

fun SalePreview.fullyPaid(draft: SaleDraft): Boolean {
    val paid = draft.payments.orEmpty()
    return paid.size in 1..5 && paid.all { it.amount > 0 && it.method.isNotBlank() } &&
            paid.filter { it.method != "CASH" }.sumOf { it.amount } <= grandTotal &&
            grandTotal >= 0 && totalPaid >= grandTotal && totalPaid == paid.sumOf { it.amount } &&
            remainingAmount == 0L && changeAmount == totalPaid - grandTotal &&
            customer?.id == draft.customerId && draft.items.isNotEmpty() &&
            draft.items.sortedBy { it.productId } ==
            items.map { SaleItem(it.productId, it.qty, it.discount) }.sortedBy { it.productId }
}

data class VoidRequest(val reason: String)

fun com.app.pos.feature.auth.data.StaffProfile.canReviewSale(): Boolean =
    role in setOf("ADMIN", "SUPERVISOR") && "SALES_HISTORY" in menus && "SHIFT" in menus

fun String.validVoidReason(): Boolean = trim().length in 5..255

fun Invoice.sameSale(other: Invoice): Boolean =
    id > 0 && id == other.id && invoiceNo.isNotBlank() && invoiceNo == other.invoiceNo &&
            grandTotal == other.grandTotal && cashier?.id == other.cashier?.id &&
            shift?.id == other.shift?.id && customer?.id == other.customer?.id
