package com.app.pos.feature.pos.ui

import com.app.pos.feature.product.data.Product
import com.app.pos.feature.directory.data.Contact
import com.app.pos.feature.sales.data.*

data class CartLine(val product: Product, val qty: Int, val discount: Long = 0)
data class Basket(
    val rows: List<CartLine> = emptyList(),
    val member: Contact? = null, val discount: Long = 0, val note: String = ""
) {
    fun add(product: Product): Basket {
        val old = rows.find { it.product.id == product.id }
        return set(product, (old?.qty ?: 0) + 1, old?.discount ?: 0)
    }

    fun set(product: Product, qty: Int, unitDiscount: Long): Basket {
        require(qty >= 0) { "Jumlah tidak valid." }
        if (qty > 0) {
            require(product.active && qty <= product.stock) { "Stok tersedia ${product.stock}." }
            require(unitDiscount >= 0 && unitDiscount.toBigDecimal() <= product.sellingPrice) {
                "Diskon melebihi harga satuan."
            }
        }
        val next = rows.toMutableList()
        val index = next.indexOfFirst { it.product.id == product.id }
        val line = CartLine(product, qty, unitDiscount)
        when {
            qty == 0 -> if (index >= 0) next.removeAt(index)
            index < 0 -> next.add(line)
            else -> next[index] = line
        }
        return copy(rows = next, discount = if (next.isEmpty()) 0 else discount)
    }

    fun request(payments: List<Tender>): SaleDraft {
        require(member?.active != false) { "Member nonaktif." }
        val net = rows.fold(java.math.BigDecimal.ZERO) { total, line ->
            total + (line.product.sellingPrice - line.discount.toBigDecimal()) * line.qty.toBigDecimal()
        }
        require(discount >= 0 && discount.toBigDecimal() <= net) { "Kurangi diskon nota." }
        return SaleDraft(member?.id, rows.map { SaleItem(it.product.id, it.qty, it.discount) },
            discount, payments.ifEmpty { null }, note.trim().ifEmpty { null })
    }
}

fun validatePayments(list: List<Tender>, total: Long) {
    require(list.size <= 5) { "Maksimal lima pembayaran." }
    require(list.all { it.amount in 1..999999999999999L }) { "Isi nominal yang valid." }
    require(list.filter { it.method != "CASH" }.sumOf { it.amount } <= total) {
        "Nontunai melebihi tagihan."
    }
}

fun roundCash(n: Long, step: Long): Long {
    require(n >= 0 && step > 0)
    return if (n == 0L) 0 else ((n - 1) / step + 1) * step
}

enum class CartPage { CATALOG, BASKET, MEMBER, PAYMENT }
data class CartState(
    val pending: Boolean = false, val saved: Invoice? = null,
    val previewBody: SaleDraft? = null,
    val page: CartPage = CartPage.CATALOG,
    val basket: Basket = Basket(), val payments: List<Tender> = emptyList(),
    val quote: SalePreview? = null, val bill: Long? = null,
    val working: Boolean = false, val pricing: Boolean = false, val ready: Boolean = false,
    val message: String? = null, val expired: Boolean = false,
    val matches: List<Contact> = emptyList(), val missing: String? = null,
    val query: String = "", val moreMembers: Int? = null
) {
    val canSave: Boolean get() = page == CartPage.PAYMENT && payable && !pending &&
            saved == null && previewBody != null && quote?.fullyPaid(previewBody) == true &&
            bill == quote.grandTotal && previewBody == basket.request(payments)
    val payable get() = ready && quote != null && !working && !pricing && basket.rows.isNotEmpty()
}
