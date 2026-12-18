package com.app.pos.feature.sales.data

import com.app.pos.core.network.required
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.shift.data.canRunShift

class SaleRepository(private val api: SaleApi) {
    suspend fun calculate(user: StaffProfile, body: SaleDraft): SalePreview {
        require(user.canRunShift()) { "Akses kasir ditolak." }
        require(body.items.isNotEmpty() && body.items.all { it.productId > 0 && it.qty > 0 && it.discount >= 0 })
        require(body.items.distinctBy { it.productId }.size == body.items.size)
        require(body.transactionDiscount >= 0)
        val paid = body.payments.orEmpty()
        require(paid.size <= 5 && paid.all { it.amount > 0 && it.method.isNotBlank() })
        val result = api.calculate(body).required()
        val want = body.items.associateBy { it.productId }
        require(result.customer?.id == body.customerId &&
            result.items.size == want.size && result.items.map { it.productId }.toSet() == want.keys &&
            result.items.all { want[it.productId] == SaleItem(it.productId, it.qty, it.discount) } &&
            result.grandTotal >= 0 && result.totalPaid == paid.sumOf { it.amount }) {
            "Hasil perhitungan berbeda. Hitung ulang."
        }
        return result
    }
}
