package com.app.pos.feature.home.ui

import androidx.lifecycle.ViewModel
import com.app.pos.feature.sales.data.SaleRepository
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.SessionStore
import com.app.pos.feature.auth.data.*
import com.app.pos.feature.master.data.*
import com.app.pos.feature.shift.data.*
import com.app.pos.feature.store.data.*
import com.app.pos.feature.user.data.*
import com.app.pos.navigation.MenuRouter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class HomeState(
    val user: StaffProfile? = null,
    val store: StoreInfo? = null,
    val methods: List<PaymentMethod> = emptyList(),
    val shift: ShiftInfo? = null,
    val needsCheck: Boolean = false,
    val reviewed: Boolean = false,
    val shiftCheckRequired: Boolean = false,
    val busy: Boolean = false,
    val warning: String? = null,
    val restoreSession: Boolean = false,
    val leave: String? = null
)

// Dibagi oleh Beranda dan Akun melalui activityViewModels.
class HomeViewModel(
    private val sessions: SessionStore,
    private val auth: AuthRepository,
    private val shifts: ShiftRepository,
    private val stores: StoreRepository,
    private val masters: MasterRepository,
    private val users: UserRepository,
    private val sales: SaleRepository
) : ViewModel() {
    private val current = MutableStateFlow(HomeState())
    val state = current.asStateFlow()
    private var loadedId: String? = null
    var tab: String? = null
    var refreshOnReturn = false

    fun load(force: Boolean = false) {
        if (current.value.busy) return
        val id = sessions.current?.id
        if (id == null) {
            current.value = HomeState(restoreSession = true)
            return
        }
        if (id == loadedId && !force) return
        if (id != loadedId) tab = null
        loadedId = id
        current.value = HomeState(busy = true)
        viewModelScope.launch {
            try {
                val user = auth.profile()
                val shift = if ("SHIFT" in user.menus) shifts.current() else null
                val pending = user.canRunShift() && sales.pending(user) != null
                val shop = stores.store()
                val options = masters.master().paymentMethods
                if (sessions.current?.id == id) current.value = HomeState(
                    user, shop, options, shift, needsCheck = pending,
                    warning = if (pending) "Periksa transaksi yang belum pasti di Riwayat." else null
                )
                else current.value = HomeState(leave = "Sesi berubah. Silakan masuk kembali.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(e) }
        }
    }

    private fun fail(e: Exception) {
        if (sessions.current == null) {
            tab = null
            current.value = HomeState(leave = "Sesi berakhir. Silakan masuk kembali.")
        } else {
            current.value = current.value.copy(busy = false, warning = e.userMessage())
        }
    }

    fun reviewShift() {
        val s = current.value
        val shift = s.shift ?: return
        runShift { user ->
            val info = shifts.review(user, shift.id)
            if (info.expected() == null) throw ApiError("EMPTY", "Rekap kas belum tersedia.")
            s.copy(shift = info, reviewed = true, warning = null)
        }
    }

    fun submitShift(confirmed: ShiftInfo?, amount: Long, note: String) {
        val s = current.value
        if (amount < 0 || s.shift?.id != confirmed?.id) return
        if (confirmed != null && (!s.reviewed || confirmed.expected() == null)) return
        runShift { user ->
            if (confirmed == null) {
                val opened = shifts.open(user, amount, note)
                s.copy(shift = opened, reviewed = false, warning = null)
            } else {
                val closed = shifts.close(user, confirmed.id, requireNotNull(confirmed.expected()), amount, note)
                s.copy(shift = null, reviewed = false,
                    warning = "${closed.shiftNo} ditutup · Selisih ${shiftMoney(closed.cashDifference)}")
            }
        }
    }

    private fun runShift(action: suspend (StaffProfile) -> HomeState) {
        val s = current.value
        val user = s.user ?: return
        val id = sessions.current?.id ?: return
        if (s.needsCheck || s.busy || s.shiftCheckRequired || id != loadedId || !user.canRunShift()) return
        current.value = s.copy(busy = true, warning = null)
        viewModelScope.launch {
            try {
                if (sales.pending(user) != null) {
                    current.value = s.copy(busy = false, needsCheck = true,
                        warning = "Periksa transaksi yang belum pasti di Riwayat.")
                    return@launch
                }
                val next = action(user)
                current.value = next.copy(busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Tidak mengulangi POST. Cek status dulu lewat tombol muat ulang.
                current.value = s.copy(reviewed = false, shiftCheckRequired = true,
                    warning = e.userMessage() + " Periksa status dengan Muat ulang.")
            } finally {
                if (sessions.current?.id != id) current.value = HomeState(restoreSession = true)
            }
        }
    }

    fun logout() {
        if (current.value.busy) return
        current.value = current.value.copy(busy = true)
        viewModelScope.launch {
            try {
                val ok = auth.logout()
                loadedId = null
                tab = null
                current.value = HomeState(leave = if (ok) "Berhasil keluar."
                else "Sesi lokal dihapus. Server belum mengonfirmasi logout.")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                current.value = HomeState(warning = "Penyimpanan lokal bermasalah. Coba keluar lagi.")
            }
        }
    }

    fun changePassword(body: PasswordRequest) = submit {
        auth.changePassword(body)
        "Password berhasil diganti."
    }

    fun createCashier(body: CreateUser) {
        val user = current.value.user ?: return
        if (!MenuRouter.canCreate(user) || body.role != "CASHIER") return
        submit {
            val result = users.create(body)
            "Akun ${result.username} dibuat. Sesi admin tetap aktif."
        }
    }

    private fun submit(action: suspend () -> String) {
        if (current.value.busy || current.value.user == null) return
        current.value = current.value.copy(busy = true, warning = null)
        viewModelScope.launch {
            try {
                val message = action()
                current.value = current.value.copy(busy = false, warning = message)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e is java.io.IOException || (e is ApiError && e.code.startsWith("HTTP_5"))) {
                    current.value = current.value.copy(busy = false,
                        warning = "Hasil belum pasti. Periksa akun sebelum mengirim lagi.")
                } else fail(e)
            }
        }
    }
}
