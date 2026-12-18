package com.app.pos.feature.shift.data

import com.app.pos.core.network.*
import com.app.pos.feature.auth.data.StaffProfile
import java.math.BigDecimal

class ShiftRepository(private val api: ShiftApi) {
    suspend fun current(): ShiftInfo? = api.current().checked().data

    private fun permit(user: StaffProfile) {
        if (!user.canRunShift()) throw ApiError("FORBIDDEN", "Akses shift ditolak.")
    }
    private fun owned(user: StaffProfile, shift: ShiftInfo?, id: Long? = null): ShiftInfo {
        if (shift == null || shift.status != "OPEN" || shift.id <= 0 ||
            shift.cashier?.id != user.id || (id != null && id != shift.id)) {
            throw ApiError("SHIFT_CHANGED", "Shift berubah. Muat ulang terlebih dahulu.")
        }
        return shift
    }

    suspend fun open(user: StaffProfile, amount: Long, note: String): ShiftInfo {
        permit(user)
        require(amount >= 0)
        // Layar bisa tertinggal jika akun juga dipakai di perangkat lain.
        current()?.let { return owned(user, it) }
        val result = try {
            api.open(OpenCash(amount, note.trim().ifEmpty { null })).required()
        } catch (e: ApiError) {
            if (e.code != "SHIFT_ALREADY_OPEN") throw e
            current()
        }
        return owned(user, result)
    }

    suspend fun review(user: StaffProfile, id: Long): ShiftInfo {
        permit(user)
        require(id > 0)
        return owned(user, api.detail(id).required(), id)
    }

    suspend fun close(user: StaffProfile, id: Long, reviewed: BigDecimal, cash: Long, note: String): ShiftInfo {
        permit(user)
        require(cash >= 0)
        owned(user, current(), id)
        val fresh = review(user, id)
        if (fresh.expected()?.compareTo(reviewed) != 0)
            throw ApiError("SHIFT_CHANGED", "Rekap berubah. Muat ulang dan hitung kembali.")
        val result = api.close(id, CloseCash(cash, note.trim().ifEmpty { null })).required()
        if (result.id != id || result.status != "CLOSED") {
            throw ApiError("SHIFT_CHANGED", "Periksa status shift lewat Muat ulang.")
        }
        return result
    }
}
