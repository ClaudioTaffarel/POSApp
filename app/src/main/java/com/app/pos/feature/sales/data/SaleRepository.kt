package com.app.pos.feature.sales.data

import com.app.pos.core.network.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.shift.data.canRunShift

import com.app.pos.feature.shift.data.ShiftApi
import com.app.pos.feature.shift.data.ShiftInfo
import kotlinx.coroutines.CancellationException

class SaleRepository(
    private val api: SaleApi, private val journal: SaleJournal? = null,
    private val shifts: ShiftApi? = null
) {
    private fun once(body: Any): RequestBody {
        val bytes = apiJson.toJson(body).toByteArray(Charsets.UTF_8)
        return object : RequestBody() {
            override fun contentType() = "application/json; charset=utf-8".toMediaType()
            override fun contentLength() = bytes.size.toLong()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
        }
    }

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
            book.begin(attempt)
            val response = api.create(once(draft))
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
        return SalesPage(rows.filter { cashier == null || it.cashier?.id == cashier }.map { owned(user, it) },
            if (meta.hasNext) page + 1 else null)
    }

    private fun owned(user: StaffProfile, row: Invoice): Invoice {
        if (user.role == "CASHIER" && row.cashier?.id != user.id)
            throw ApiError("NOT_FOUND", "Transaksi tidak ditemukan.")
        return if (user.canReviewSale()) row else row.copy(totalCost = null, grossProfit = null)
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

    // Shift milik invoice bisa berbeda dengan shift pengguna yang sedang login.
    suspend fun auditShift(user: StaffProfile, row: Invoice): ShiftInfo {
        if (!user.canReviewSale()) throw ApiError("FORBIDDEN", "Akses pemeriksaan ditolak.")
        val id = row.shift?.id ?: throw ApiError("SHIFT", "Shift invoice tidak tersedia.")
        val cashierId = row.cashier?.id ?: throw ApiError("SHIFT", "Kasir tidak tersedia.")
        require(id > 0 && cashierId > 0)
        val result = checkNotNull(shifts).detail(id).required()
        if (result.id != id || result.cashier?.id != cashierId || result.status !in setOf("OPEN", "CLOSED"))
            throw ApiError("SHIFT", "Data shift berbeda. Muat ulang detail.")
        return result
    }

    suspend fun voidSale(user: StaffProfile, selected: Invoice, reason: String,
                         sessionValid: () -> Boolean): Invoice {
        if (!user.canReviewSale()) throw ApiError("FORBIDDEN", "Akses void ditolak.")
        require(reason.validVoidReason()) { "Isi alasan 5–255 karakter." }
        require(selected.status == "COMPLETED") { "Transaksi tidak dapat dibatalkan." }
        if (!lock.tryLock()) throw ApiError("BUSY", "Transaksi sedang diproses.")
        try {
            if (!sessionValid()) throw ApiError("SESSION", "Sesi berubah.")
            if (book.read(user.id) != null) throw ApiError("PENDING", "Periksa pembayaran sebelumnya.")
            val fresh = detail(user, selected.id)
            if (!selected.sameSale(fresh) || fresh.status != "COMPLETED")
                throw ApiError("CHANGED", "Transaksi berubah. Muat ulang detail.")
            if (auditShift(user, fresh).status != "OPEN")
                throw ApiError("SHIFT_CLOSED", "Shift sudah ditutup.")
            if (!sessionValid()) throw ApiError("SESSION", "Sesi berubah.")
            val body = once(VoidRequest(reason.trim()))
            val uncertain = ApiError("VOID_UNKNOWN", "Hasil void belum pasti. Periksa status invoice.")
            try {
                val response = api.voidSale(fresh.id, body)
                if (response.code() in setOf(400, 401, 403, 404, 409, 422)) response.checked()
                if (response.code() != 200) {
                    response.errorBody()?.close()
                    throw uncertain
                }
                val result = response.body()?.takeIf { it.success }?.data ?: throw uncertain
                if (!fresh.sameSale(result) || result.status != "VOID") throw uncertain
                return result
            } catch (e: CancellationException) { throw e }
            catch (e: ApiError) { throw e }
            catch (_: Exception) { throw uncertain }
        } finally { lock.unlock() }
    }
}
