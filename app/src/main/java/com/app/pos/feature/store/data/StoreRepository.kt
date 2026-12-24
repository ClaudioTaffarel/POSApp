package com.app.pos.feature.store.data

import com.app.pos.core.network.*
import com.app.pos.feature.auth.data.StaffProfile
import com.google.gson.GsonBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink

class StoreRepository(private val api: StoreApi) {
    private val saving = Mutex()

    // Info toko pada Beranda tetap bisa dibaca oleh semua peran.
    suspend fun store(): StoreInfo = api.store().required()

    suspend fun settings(actor: StaffProfile): StoreInfo {
        if (!actor.canEditStore()) throw ApiError("FORBIDDEN", "Akses pengaturan ditolak.")
        val row = store()
        if (runCatching { row.form().request() }.isFailure)
            throw ApiError("STORE_DATA", "Data toko tidak lengkap. Periksa respons GET /store.")
        return row
    }

    private fun once(update: StoreUpdate) = object : RequestBody() {
        private val bytes = GsonBuilder().serializeNulls().create().toJson(update).toByteArray(Charsets.UTF_8)
        override fun contentType() = "application/json; charset=utf-8".toMediaType()
        override fun contentLength() = bytes.size.toLong()
        override fun isOneShot() = true
        override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
    }

    suspend fun save(actor: StaffProfile, before: StoreInfo, form: StoreForm,
                     valid: () -> Boolean): StoreInfo {
        if (!actor.canEditStore()) throw ApiError("FORBIDDEN", "Akses pengaturan ditolak.")
        val change = form.request()
        require(change != before.form().request()) { "Belum ada perubahan." }
        if (!saving.tryLock()) throw ApiError("BUSY", "Tunggu proses simpan.")
        val uncertain = ApiError("UNCERTAIN", "Hasil belum pasti. Muat ulang sebelum mengedit lagi.")
        fun session() { if (!valid()) throw ApiError("SESSION", "Sesi berubah.") }
        try {
            session()
            val fresh = settings(actor)
            if (fresh != before) throw ApiError("STALE", "Pengaturan sudah berubah. Muat ulang data toko.")
            session()
            val response = try { api.update(once(change)) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { throw uncertain }
            session()
            if (response.code() in 400..499 && response.code() != 408) response.checked()
            if (!response.isSuccessful || response.body()?.success != true) throw uncertain
            // Baca ulang konfigurasi yang benar-benar tersimpan.
            val result = try { settings(actor) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e is ApiError && e.code in setOf("FORBIDDEN", "HTTP_403", "HTTP_401")) throw e
                throw uncertain
            }
            session()
            if (result.form().request() != change) throw uncertain
            return result
        } finally { saving.unlock() }
    }
}
