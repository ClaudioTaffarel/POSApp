package com.app.pos.feature.sales.data

import com.app.pos.core.network.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.shift.data.canRunShift

class SaleRepository(private val api: SaleApi, private val journal: SaleJournal? = null) {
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

    private val lock = Mutex()
    private val book get() = checkNotNull(journal)
    suspend fun pending(user: StaffProfile) = lock.withLock { book.read(user.id) }

    // Hanya satu submit. Jangan mengulangi POST setelah timeout, 5xx atau JSON tak lengkap.
    suspend fun save(user: StaffProfile, shiftId: Long, draft: SaleDraft, preview: SalePreview): Invoice {
        require(user.canRunShift() && shiftId > 0 && preview.fullyPaid(draft))
        check(lock.tryLock()) { "Pengiriman sedang diproses." }
        try {
            if (book.read(user.id) != null) throw ApiError("PENDING", "Periksa transaksi sebelumnya.")
            val attempt = PendingSale(user.id, shiftId, draft, preview.grandTotal)
            val bytes = apiJson.toJson(draft).toByteArray()
            val once = object : RequestBody() {
                override fun contentType() = "application/json; charset=utf-8".toMediaType()
                override fun contentLength() = bytes.size.toLong()
                override fun isOneShot() = true
                override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
            }
            book.begin(attempt)
            val response = api.create(once)
            if (response.code() in listOf(400, 401, 403, 404, 422)) {
                book.finish(attempt, null)
                response.checked()
            }
            if (response.code() != 201) {
                response.errorBody()?.close()
                throw ApiError("PENDING", "Status transaksi belum pasti.")
            }
            val row = response.required()
            check(row.id > 0 && row.invoiceNo.isNotBlank() && row.cashier?.id == user.id &&
                    row.shift?.id == shiftId && row.status == "COMPLETED")
            book.finish(attempt, row)
            return row
        } finally { lock.unlock() }
    }

    suspend fun resolve(user: StaffProfile, attempt: PendingSale, row: Invoice?) = lock.withLock {
        require(attempt.cashierId == user.id && (row == null || attempt.matches(row)))
        book.finish(attempt, row)
    }

    private fun access(user: StaffProfile) {
        if (user.role !in setOf("CASHIER", "ADMIN", "SUPERVISOR") || "SALES_HISTORY" !in user.menus)
            throw ApiError("FORBIDDEN", "Akses riwayat ditolak.")
    }

    suspend fun history(user: StaffProfile, query: String, status: String?, shiftId: Long?, page: Int): SalesPage {
        access(user)
        require(page > 0)
        val cashier = user.id.takeIf { user.role == "CASHIER" || shiftId != null }
        val result = api.history(query.trim().ifBlank { null }, status, cashier, shiftId, page).checked()
        val meta = result.meta ?: throw ApiError("META", "Halaman tidak tersedia.")
        val rows = result.data ?: throw ApiError("EMPTY", "Daftar tidak tersedia.")
        require(meta.page == page && (!meta.hasNext || rows.isNotEmpty()))
        return SalesPage(rows.filter { cashier == null || it.cashier?.id == cashier },
            if (meta.hasNext) page + 1 else null)
    }

    private fun owned(user: StaffProfile, row: Invoice): Invoice {
        if (user.role == "CASHIER" && row.cashier?.id != user.id)
            throw ApiError("NOT_FOUND", "Transaksi tidak ditemukan.")
        return row
    }

    suspend fun detail(user: StaffProfile, id: Long): Invoice {
        access(user)
        require(id > 0)
        return owned(user, api.detail(id).required()).also { require(it.id == id) }
    }

    suspend fun invoice(user: StaffProfile, number: String): Invoice {
        access(user)
        require(Regex("[A-Za-z0-9_-]{1,100}").matches(number)) { "Periksa nomor invoice." }
        return owned(user, api.byInvoice(number).required()).also { require(it.invoiceNo.equals(number, true)) }
    }

    suspend fun receipt(user: StaffProfile, row: Invoice): Receipt {
        access(user)
        owned(user, row)
        val ticket = api.receipt(row.id).required()
        require(ticket.invoiceNo == row.invoiceNo && ticket.receiptText.isNotBlank() &&
                ticket.status == row.status) { "Status berubah. Muat ulang transaksi." }
        return ticket
    }
}
