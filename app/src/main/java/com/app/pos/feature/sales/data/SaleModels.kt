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
