package com.app.pos.feature.pos.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.*
import com.app.pos.feature.directory.data.*
import com.app.pos.feature.sales.data.*
import com.app.pos.feature.shift.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class CartViewModel(
    private val sales: SaleRepository, private val products: ProductRepository,
    private val contacts: DirectoryRepository, private val shifts: ShiftRepository,
    private val sessions: TokenStore
) : ViewModel() {
    private val current = MutableStateFlow(CartState())
    val state = current.asStateFlow()
    private val s get() = current.value
    private lateinit var user: StaffProfile
    private var owner: String? = null
    private var shiftId = 0L
    private var revision = 0L
    private var calculator: Job? = null

    fun start(profile: StaffProfile, id: Long) {
        val session = sessions.current
        if (session == null || session.userId != profile.id || (owner != null && owner != session.id)) {
            current.value = CartState(expired = true)
            return
        }
        if (owner != null) {
            if (s.pending && !s.working) checkShift()
            return
        }
        owner = session.id
        user = profile
        shiftId = id
        checkShift()
    }

    private fun valid(): Boolean {
        if (owner != null && sessions.current?.id == owner) return true
        current.value = CartState(expired = true)
        return false
    }

    private fun error(e: Exception) = if (e is IllegalArgumentException) e.message else e.userMessage()
    private fun work(block: suspend () -> Unit) {
        if (s.working || !valid()) return
        current.value = s.copy(working = true, message = null)
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { current.value = s.copy(message = error(e)) }
            finally { if (valid()) current.value = s.copy(working = false) }
        }
    }

    private suspend fun verify(): Boolean {
        val active = shifts.current()
        val ok = user.canRunShift() && active?.id == shiftId && active.status == "OPEN" &&
                active.cashier?.id == user.id && shiftId > 0
        if (!ok) {
            calculator?.cancel()
            current.value = s.copy(ready = false, pricing = false, quote = null,
                message = "Shift berubah. Kembali ke Kasir dan muat ulang.")
        }
        return ok
    }

    private fun lockForReview() {
        calculator?.cancel()
        current.value = s.copy(working = false, pending = true, ready = false, pricing = false,
            quote = null, previewBody = null, message = "Periksa riwayat sebelum mengirim lagi.")
    }

    fun checkShift() = work {
        if (sales.pending(user) != null) lockForReview()
        else if (verify() && valid()) {
            current.value = s.copy(ready = true, pending = false)
            refresh()
        }
    }

    // Bekukan layar sejak konfirmasi. Jangan ulangi POST jika responsnya hilang.
    fun submit() {
        if (!s.canSave || !valid()) return
        val body = s.previewBody ?: return
        val last = s.quote ?: return
        work {
            if (!verify() || !valid()) return@work
            val fresh = sales.calculate(user, body)
            if (!valid()) return@work
            if (last != fresh || !fresh.fullyPaid(body)) {
                price(s.copy(page = CartPage.BASKET, payments = emptyList(), bill = null))
                current.value = s.copy(message = "Hitungan berubah. Periksa total dan pembayaran.")
                return@work
            }
            try {
                val row = sales.save(user, shiftId, body, fresh)
                current.value = CartState(saved = row)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val pending = try { sales.pending(user) != null }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { true }
                if (pending) lockForReview()
                else current.value = s.copy(message = error(e), quote = null, previewBody = null)
            }
        }
    }

    // Setiap perubahan langsung membatalkan total lama.
    private fun price(next: CartState) {
        calculator?.cancel()
        val ticket = ++revision
        val calculate = next.ready && next.basket.rows.isNotEmpty()
        current.value = next.copy(quote = null, previewBody = null, pricing = calculate, message = null)
        if (!calculate) return
        calculator = viewModelScope.launch {
            try {
                delay(350)
                val body = next.basket.request(next.payments)
                val q = sales.calculate(user, body)
                ensureActive()
                if (ticket != revision || !valid()) return@launch
                if (next.page == CartPage.PAYMENT && next.bill != q.grandTotal) {
                    price(s.copy(page = CartPage.BASKET, payments = emptyList(), bill = null))
                    current.value = s.copy(message = "Total berubah. Periksa keranjang.")
                } else current.value = s.copy(quote = q, previewBody = body, pricing = false)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                ensureActive()
                if (ticket == revision && valid()) current.value = s.copy(pricing = false, message = error(e))
            }
        }
    }

    private fun refresh() = price(s)
    private fun replace(basket: Basket) = price(s.copy(basket = basket, payments = emptyList(), bill = null))
    fun edit(change: (Basket) -> Basket) {
        if (!s.ready || s.working || !valid()) return
        try { replace(change(s.basket)) }
        catch (e: IllegalArgumentException) { current.value = s.copy(message = e.message) }
    }
    fun scan(raw: String) {
        if (!s.ready) return
        work {
            val code = raw.trim()
            require(validProductCode(code)) { "Cek SKU atau barcode." }
            val product = products.byCode(user, code)
            if (valid()) replace(s.basket.add(product))
        }
    }

    fun show(page: CartPage) {
        if (s.working || !s.ready || !valid()) return
        if (page == CartPage.PAYMENT) {
            val total = s.quote?.grandTotal ?: return
            if (s.payable) work {
                if (verify() && valid()) current.value = s.copy(page = page, bill = total)
            }
            return
        }
        val next = s.copy(page = page, matches = emptyList(), missing = null,
            query = "", moreMembers = null, message = null)
        if (s.page == CartPage.PAYMENT) price(next.copy(payments = emptyList(), bill = null))
        else if (s.quote == null && !s.pricing && page != CartPage.MEMBER) price(next)
        else current.value = next
    }

    fun pay(list: List<Tender>) {
        val total = s.bill ?: return
        if (s.page != CartPage.PAYMENT || s.working || !s.ready || !valid()) return
        validatePayments(list, total)
        price(s.copy(payments = list))
    }

    fun changeQuery(value: String) {
        if (s.page == CartPage.MEMBER && !s.working && s.query != value)
            current.value = s.copy(query = value, matches = emptyList(), missing = null,
                moreMembers = null, message = null)
    }

    fun find(raw: String, page: Int = 1) {
        val q = raw.trim()
        if (s.working || s.page != CartPage.MEMBER || !valid()) return
        current.value = s.copy(query = q, missing = null, moreMembers = null,
            matches = if (page == 1) emptyList() else s.matches)
        work {
            require(q.length >= 2) { "Ketik nama atau nomor HP." }
            if (validMobile(q)) {
                try {
                    val row = contacts.findPhone(user, q)
                    current.value = s.copy(matches = listOf(row))
                } catch (e: ApiError) {
                    if (e.code !in setOf("NOT_FOUND","HTTP_404","CUSTOMER_NOT_FOUND")) throw e
                    current.value = s.copy(missing = q, message = "Nomor belum terdaftar.")
                }
            } else {
                val result = contacts.list(user, Directory.CUSTOMER, q, true, page)
                val rows = (s.matches + result.items).distinctBy { it.id }
                current.value = s.copy(matches = rows, moreMembers = result.next,
                    message = if (rows.isEmpty()) "Member tidak ditemukan." else null)
            }
        }
    }

    fun select(row: Contact?) {
        if (row?.active == false || !valid()) return
        price(s.copy(page = CartPage.BASKET, basket = s.basket.copy(member = row),
            matches = emptyList(), missing = null, query = "", moreMembers = null))
    }

    fun register(name: String) {
        val number = s.missing ?: return
        work {
            current.value = s.copy(missing = null)
            try {
                val row = contacts.save(user, Directory.CUSTOMER, null, ContactDraft(name, number))
                if (valid()) select(row)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                current.value = s.copy(message = "${error(e)} Cari ulang nomor sebelum mendaftar lagi.")
            }
        }
    }
}
