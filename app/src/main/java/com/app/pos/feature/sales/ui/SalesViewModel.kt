package com.app.pos.feature.sales.ui

import com.app.pos.feature.shift.data.ShiftInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.userMessage
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.sales.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class SalesState(
    val rows: List<Invoice> = emptyList(), val page: Int = 1, val next: Int? = null,
    val shift: Long? = null, val status: String? = null, val query: String = "",
    val detail: Invoice? = null, val ticket: Receipt? = null, val pending: PendingSale? = null,
    val busy: Boolean = false, val error: String? = null, val expired: Boolean = false,
    val audit: ShiftInfo? = null, val reviewAllowed: Boolean = false,
    val createdId: Long = 0, val opened: Boolean = false, val resolvedId: Long? = null
)

class SalesViewModel(private val sales: SaleRepository, private val sessions: TokenStore) : ViewModel() {
    private val current = MutableStateFlow(SalesState())
    val state = current.asStateFlow()
    private val s get() = current.value
    private var owner: String? = null
    private lateinit var user: StaffProfile
    var activeShift: Long? = null
        private set

    fun start(profile: StaffProfile, active: Long?, created: Long) {
        val session = sessions.current
        if (session == null || session.userId != profile.id || (owner != null && owner != session.id)) {
            current.value = SalesState(expired = true)
            return
        }
        if (owner != null) return
        owner = session.id
        user = profile
        activeShift = active
        current.value = s.copy(createdId = created)
        if (created > 0) open(created, true) else history()
    }

    private fun run(block: suspend () -> Unit) {
        if (s.busy) return
        if (sessions.current?.id != owner) {
            current.value = SalesState(expired = true)
            return
        }
        current.value = s.copy(busy = true, error = null)
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                current.value = s.copy(error = if (e is IllegalArgumentException) e.message else e.userMessage())
            } finally {
                current.value = if (sessions.current?.id != owner) SalesState(expired = true)
                else s.copy(busy = false)
            }
        }
    }

    fun history(query: String = "", status: String? = null, shift: Long? = null, page: Int = 1) = run {
        val pending = sales.pending(user)
        val target = pending?.shiftId ?: shift
        current.value = SalesState(busy = true, pending = pending, query = query.trim(),
            status = status, shift = target, page = page)
        val result = sales.history(user, query, status, target, page)
        current.value = s.copy(rows = result.rows, next = result.next, opened = true)
    }

    private suspend fun show(row: Invoice, receipt: Boolean) {
        val review = user.canReviewSale() && s.pending == null && !receipt
        current.value = s.copy(detail = row, ticket = null, audit = null, reviewAllowed = review)
        if (receipt) current.value = s.copy(ticket = sales.receipt(user, row))
        else if (review) current.value = s.copy(audit = sales.auditShift(user, row))
    }

    fun open(id: Long, receipt: Boolean = false) = run {
        current.value = s.copy(ticket = null, audit = null)
        show(sales.detail(user, id), receipt)
    }

    fun exact(code: String) = run { show(sales.invoice(user, code.trim()), false) }

    fun voidSale(selected: Invoice, reason: String) = run {
        if (!s.reviewAllowed || s.audit?.status != "OPEN" || s.pending != null ||
            selected != s.detail || s.ticket != null) return@run
        // Setelah kegagalan, baca ulang detail dan shift sebelum tindakan berikutnya.
        current.value = s.copy(audit = null)
        val result = sales.voidSale(user, selected, reason) { sessions.current?.id == owner }
        show(result, false)
    }

    fun backToList() {
        if (!s.busy) history(s.query, s.status, s.shift, s.page)
    }

    fun resolve(found: Boolean) = run {
        val attempt = s.pending ?: return@run
        val row = if (found) sales.detail(user, requireNotNull(s.detail).id) else null
        if (!found) require(s.opened && s.detail == null && s.status == null && s.query.isBlank())
        sales.resolve(user, attempt, row)
        current.value = s.copy(resolvedId = row?.id ?: 0L, pending = null)
    }
}
