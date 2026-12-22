package com.app.pos.feature.purchase.data

import com.app.pos.core.network.*
import com.app.pos.feature.auth.data.StaffProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.Response

class PurchaseRepository(private val api: PurchaseApi) {
    private val lock = Mutex()
    private fun access(user: StaffProfile) {
        if (!user.canPurchase()) throw ApiError("FORBIDDEN", "Akses pembelian ditolak.")
    }

    suspend fun list(user: StaffProfile, filter: PoFilter, page: Int): PoPage {
        access(user)
        filter.checkDates()
        require(page > 0 && filter.status in listOf(null,"DRAFT","RECEIVED","CANCELLED"))
        val data = api.list(filter.search.trim().ifEmpty { null }, filter.status, filter.supplier?.id,
            filter.from.ifBlank { null }, filter.to.ifBlank { null }, page).checked()
        val meta = data.meta ?: throw ApiError("META","Informasi halaman tidak tersedia.")
        val rows = data.data ?: throw ApiError("DATA","Daftar pembelian tidak tersedia.")
        if (meta.page != page || (meta.hasNext && rows.isEmpty()))
            throw ApiError("META","Halaman berubah. Muat ulang daftar.")
        return PoPage(rows, if (meta.hasNext) page + 1 else null)
    }

    suspend fun detail(user: StaffProfile, id: Long): Purchase {
        access(user)
        require(id > 0)
        val row = api.detail(id).required()
        if (row.id != id || row.purchaseNo.isBlank() || row.items.isNullOrEmpty())
            throw ApiError("DATA","Detail tidak lengkap. Muat ulang.")
        return row
    }

    // Receive tidak membawa JSON. Semua operasi tulis hanya dikirim satu kali.
    private fun once(input: Any?) = object : RequestBody() {
        val bytes = if (input == null) byteArrayOf() else apiJson.toJson(input).toByteArray()
        override fun contentType() = if (input == null) null else "application/json; charset=utf-8".toMediaType()
        override fun contentLength() = bytes.size.toLong()
        override fun isOneShot() = true
        override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
    }

    suspend fun save(user: StaffProfile, original: Purchase?, draft: PoDraft, valid: () -> Boolean): Purchase {
        val body = draft.request()
        return write(user, original, "DRAFT", valid) {
            if (original == null) api.create(once(body)) else api.edit(original.id, once(body))
        }
    }

    suspend fun receive(user: StaffProfile, row: Purchase, valid: () -> Boolean) =
        write(user, row, "RECEIVED", valid) { api.receive(row.id, once(null)) }

    suspend fun cancel(user: StaffProfile, row: Purchase, reason: String, valid: () -> Boolean): Purchase {
        require(reason.trim().length in 5..255) { "Isi alasan 5–255 karakter." }
        return write(user, row, "CANCELLED", valid) {
            api.cancel(row.id, once(CancelPurchase(reason.trim())))
        }
    }

    private suspend fun write(user: StaffProfile, old: Purchase?, status: String, valid: () -> Boolean,
                              send: suspend () -> Response<ApiResponse<Purchase>>): Purchase {
        access(user)
        if (!lock.tryLock()) throw ApiError("BUSY","Pembelian sedang diproses.")
        try {
            if (!valid()) throw ApiError("SESSION","Sesi berubah.")
            if (old != null) {
                if (old.status != "DRAFT") throw ApiError("INVALID_STATUS","Dokumen sudah final.")
                val fresh = detail(user, old.id)
                if (fresh.status != "DRAFT" || fresh.purchaseNo != old.purchaseNo ||
                    fresh.draft().request() != old.draft().request() ||
                    fresh.totalAmount.compareTo(old.totalAmount) != 0)
                    throw ApiError("PO_CHANGED","Dokumen berubah. Periksa detail terbaru.")
            }
            if (!valid()) throw ApiError("SESSION","Sesi berubah.")
            try {
                val response = send()
                if (response.code() in listOf(400,401,403,404,409,422)) response.checked()
                val expected = if (old == null) 201 else 200
                if (response.code() != expected) {
                    response.errorBody()?.close()
                    error("HTTP")
                }
                val result = response.body()?.takeIf { it.success }?.data ?: error("Data")
                check(result.id > 0 && result.purchaseNo.isNotBlank() && result.status == status)
                check(old == null || (result.id == old.id && result.purchaseNo == old.purchaseNo))
                check(!result.items.isNullOrEmpty())
                return result
            } catch (e: CancellationException) { throw e }
            catch (e: ApiError) { throw e }
            catch (_: Exception) {
                throw ApiError("PO_UNKNOWN","Hasil belum pasti. Cek dokumen sebelum melanjutkan.")
            }
        } finally { lock.unlock() }
    }
}
