package com.app.pos.feature.user.data

import com.app.pos.core.network.*
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.navigation.MenuRouter
import com.google.gson.GsonBuilder
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.Response

class UserRepository(private val api: UserApi) {
    private val json = GsonBuilder().serializeNulls().create()

    private fun access(actor: StaffProfile) {
        if (!MenuRouter.canCreate(actor)) throw ApiError("FORBIDDEN", "Akses staf ditolak.")
    }

    suspend fun list(actor: StaffProfile, filter: StaffFilter, page: Int): StaffPage {
        access(actor)
        require(page >= 1 && (filter.role == null || filter.role in staffRoles))
        val result = api.list(filter.search.trim().ifBlank { null }, filter.role, filter.active, page).checked()
        val meta = result.meta ?: throw ApiError("META", "Info halaman tidak tersedia.")
        val rows = result.data ?: throw ApiError("EMPTY", "Daftar staf tidak tersedia.")
        if (meta.page != page || meta.size <= 0 || meta.totalItems < 0 ||
            (meta.hasNext && (page >= meta.totalPages || rows.isEmpty())) || rows.any { !it.valid() })
            throw ApiError("DATA", "Daftar staf tidak sesuai. Muat ulang.")
        return StaffPage(rows, meta.totalItems, meta.hasNext)
    }

    suspend fun detail(actor: StaffProfile, id: Long): StaffAccount {
        access(actor)
        require(id > 0)
        val row = api.detail(id).required()
        if (row.id != id || !row.valid()) throw ApiError("DATA", "Akun tidak sesuai. Muat ulang.")
        return row
    }

    // Satu kali kirim. Jangan ulangi perubahan otomatis saat koneksi terputus.
    private fun body(value: Any) = object : RequestBody() {
        private val bytes = json.toJson(value).toByteArray(Charsets.UTF_8)
        override fun contentType() = "application/json; charset=utf-8".toMediaType()
        override fun contentLength() = bytes.size.toLong()
        override fun isOneShot() = true
        override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
    }

    private suspend fun send(expected: (StaffAccount) -> Boolean,
                             call: suspend () -> Response<ApiResponse<StaffAccount>>): StaffAccount {
        val uncertain = ApiError("UNCERTAIN", "Hasil belum pasti. Periksa akun sebelum mengulangi tindakan.")
        val response = try { call() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { throw uncertain }
        if (response.code() in 400..499 && response.code() != 408) response.checked()
        val row = response.body()?.data
        if (!response.isSuccessful || response.body()?.success != true || row == null ||
            !runCatching { row.valid() && expected(row) }.getOrDefault(false)) throw uncertain
        return row
    }

    // Kompatibilitas dengan HomeViewModel dan form kasir versi awal.
    suspend fun create(body: CreateUser): CreatedUser {
        require(body.role == "CASHIER" && body.active)
        val row = post(body)
        return CreatedUser(row.id, row.username)
    }

    private suspend fun post(data: CreateUser): StaffAccount =
        send({ it.username == data.username && it.role == data.role && it.active == data.active }) {
            api.create(body(data))
        }

    suspend fun add(actor: StaffProfile, username: String, password: String, form: StaffEdit): StaffAccount {
        access(actor)
        return post(form.create(username, password))
    }

    suspend fun update(actor: StaffProfile, old: StaffAccount, form: StaffEdit,
                       sessionValid: () -> Boolean): StaffAccount {
        access(actor)
        form.validate()
        require(old.valid())
        if (old.id == actor.id && (!form.active || form.role != "ADMIN"))
            throw ApiError("SELF_MODIFICATION", "Peran dan status akun sendiri terkunci.")
        if (!sessionValid()) throw ApiError("SESSION", "Sesi berubah.")
        val fresh = detail(actor, old.id)
        if (old != fresh) throw ApiError("STALE", "Akun sudah berubah. Buka ulang detail staf.")
        if (old.role == "ADMIN" && old.active && (form.role != "ADMIN" || !form.active)) {
            if (!sessionValid()) throw ApiError("SESSION", "Sesi berubah.")
            val admins = list(actor, StaffFilter(role = "ADMIN", active = true), 1)
            if (admins.rows.none { it.active && it.role == "ADMIN" && it.id != old.id })
                throw ApiError("LAST_ADMIN", "Minimal satu admin harus tetap aktif.")
        }
        if (!sessionValid()) throw ApiError("SESSION", "Sesi berubah.")
        return send({ it.id == old.id && it.username == old.username &&
                it.active == form.active && it.role == form.role }) { api.update(old.id, body(form)) }
    }

    suspend fun reset(actor: StaffProfile, old: StaffAccount, password: String): StaffAccount {
        access(actor)
        require(old.valid())
        if (old.id == actor.id) throw ApiError("SELF_MODIFICATION", "Gunakan Ganti password di Profil.")
        validateStaffPassword(password)
        return send({ it.id == old.id && it.username == old.username }) {
            api.reset(old.id, body(ResetStaffPassword(password)))
        }
    }
}
