package com.app.pos.feature.stock.data

import com.app.pos.core.network.*
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.Product
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink

class StockRepository(private val api: StockApi) {
    private val saving = Mutex()

    // Jangan ulangi POST jika koneksi putus setelah server menerima data.
    private fun singleUse(value: AdjustmentRequest) = object : RequestBody() {
        private val bytes = apiJson.toJson(value).toByteArray(Charsets.UTF_8)
        override fun contentType() = "application/json; charset=utf-8".toMediaType()
        override fun contentLength() = bytes.size.toLong()
        override fun isOneShot() = true
        override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
    }

    suspend fun saveCount(user: StaffProfile, draft: CountDraft, valid: () -> Boolean): StockCount {
        access(user.canMakeCount())
        val body = draft.request()
        if (!saving.tryLock()) throw ApiError("BUSY", "Opname sedang disimpan.")
        try {
            if (!valid()) throw ApiError("SESSION", "Sesi berubah.")
            val uncertain = ApiError("COUNT_UNKNOWN", "Hasil belum pasti. Periksa riwayat sebelum membuat opname lagi.")
            val response = try { api.createCount(singleUse(body)) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { throw uncertain }
            if (!valid()) throw ApiError("SESSION", "Sesi berubah.")
            if (response.code() in 400..499 && response.code() != 408) {
                response.checked()
            }
            if (!response.isSuccessful) throw uncertain
            val envelope = response.body()
            val row = envelope?.data
            if (envelope?.success != true || row == null ||
                !runCatching { row.matches(body) }.getOrDefault(false)) throw uncertain
            return row
        } finally {
            saving.unlock()
        }
    }

    private fun access(allowed: Boolean) {
        if (!allowed) throw ApiError("FORBIDDEN", "Akses persediaan ditolak.")
    }

    private fun <T> ApiResponse<List<T>>.page(number: Int): StockPage<T> {
        val rows = data ?: throw ApiError("EMPTY", "Daftar tidak tersedia.")
        val m = meta ?: throw ApiError("META", "Informasi halaman tidak tersedia.")
        if (m.page != number || m.size <= 0 || m.totalItems < 0 ||
            (m.hasNext && (rows.isEmpty() || number >= m.totalPages)))
            throw ApiError("META", "Halaman tidak sesuai. Muat ulang.")
        return StockPage(rows, if (m.hasNext) number + 1 else null)
    }

    suspend fun low(user: StaffProfile): List<Product> {
        access(user.canSeeStock())
        return api.low().required().lowItems("")
    }

    suspend fun movements(user: StaffProfile, productId: Long, f: StockFilter, page: Int): StockPage<Movement> {
        access(user.canSeeStock())
        require(productId > 0 && page > 0)
        f.validate()
        val data = api.movements(productId, f.type, f.reference.trim().ifEmpty { null },
            f.from.ifEmpty { null }, f.to.ifEmpty { null }, page).checked().page(page)
        if (data.rows.any { it.product.id != productId })
            throw ApiError("DATA", "Mutasi tidak sesuai produk.")
        return data
    }

    suspend fun counts(user: StaffProfile, f: StockFilter, page: Int): StockPage<StockCount> {
        access(user.canSeeCounts())
        f.validate()
        require(page > 0)
        return api.counts(f.from.ifEmpty { null }, f.to.ifEmpty { null }, page).checked().page(page)
    }

    suspend fun count(user: StaffProfile, id: Long): StockCount {
        access(user.canSeeCounts())
        require(id > 0)
        val row = api.count(id).required()
        if (row.id != id || row.items.isNullOrEmpty() || row.items.size != row.itemCount)
            throw ApiError("DATA", "Detail opname tidak lengkap.")
        return row
    }

    // Mutasi hanya memberi nomor dokumen. Cari ID dari daftar pada tanggal yang sama.
    suspend fun findCount(user: StaffProfile, number: String, date: String): StockCount {
        val f = StockFilter(date, date)
        var page = 1
        while (page <= 10) {
            val result = counts(user, f, page)
            val match = result.rows.firstOrNull { it.adjustmentNo == number }
            if (match != null) {
                val detail = count(user, match.id)
                if (detail.adjustmentNo == number) return detail
                break
            }
            page = result.next ?: break
        }
        throw ApiError("NOT_FOUND", "Cek nomor dokumen di riwayat opname.")
    }
}
