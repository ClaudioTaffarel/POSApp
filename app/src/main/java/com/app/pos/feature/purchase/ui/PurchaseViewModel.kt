package com.app.pos.feature.purchase.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.directory.data.*
import com.app.pos.feature.product.data.*
import com.app.pos.feature.purchase.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class PoScreen { LIST, DETAIL, EDIT, PRODUCTS, SUPPLIERS, FILTER_SUPPLIER, CHECK }
data class PurchaseState(
    val screen: PoScreen = PoScreen.LIST, val filter: PoFilter = PoFilter(),
    val rows: List<Purchase> = emptyList(), val page: Int = 1, val next: Int? = null,
    val row: Purchase? = null, val draft: PoDraft? = null, val stocks: List<Product> = emptyList(),
    val query: String = "", val options: List<Product> = emptyList(), val suppliers: List<Contact> = emptyList(),
    val pickPage: Int = 1, val pickNext: Int? = null,
    val busy: Boolean = false, val message: String? = null, val expired: Boolean = false
)

class PurchaseViewModel(private val po: PurchaseRepository, private val products: ProductRepository,
                        private val directory: DirectoryRepository, private val sessions: TokenStore) : ViewModel() {
    private val current = MutableStateFlow(PurchaseState())
    val state = current.asStateFlow()
    private var s: PurchaseState
        get() = current.value
        set(value) { current.value = value }
    private lateinit var user: StaffProfile
    private var owner: String? = null
    private fun valid() = owner != null && sessions.current?.id == owner && sessions.current?.userId == user.id

    fun start(profile: StaffProfile, newDraft: Boolean = false) {
        val session = sessions.current
        if (!profile.canPurchase() || session == null || session.userId != profile.id ||
            (owner != null && owner != session.id)) {
            s = PurchaseState(expired = true)
            return
        }
        if (owner != null) return
        owner = session.id
        user = profile
        if (newDraft) edit(null) else list()
    }

    private fun run(block: suspend () -> Unit) {
        if (s.busy) return
        if (!valid()) { s = PurchaseState(expired = true); return }
        s = s.copy(busy = true, message = null)
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val code = (e as? ApiError)?.code
                s = if (code in setOf("PO_UNKNOWN","PO_CHANGED","INVALID_STATUS")) {
                    s.copy(screen = PoScreen.CHECK, message = e.message)
                } else s.copy(message = if (e is IllegalArgumentException) e.message else e.userMessage())
            } finally {
                s = if (valid()) s.copy(busy = false) else PurchaseState(expired = true)
            }
        }
    }

    fun list(filter: PoFilter = s.filter, page: Int = 1) = run {
        filter.checkDates()
        s = PurchaseState(filter = filter, page = page, busy = true)
        val result = po.list(user, filter, page)
        s = PurchaseState(filter = filter, page = page, rows = result.rows, next = result.next, busy = true)
    }

    private suspend fun show(row: Purchase) {
        s = s.copy(screen = PoScreen.DETAIL, row = row, draft = null, stocks = emptyList())
        if (row.status == "RECEIVED" && user.canBrowseProducts()) {
            try {
                val fresh = row.items.orEmpty().map { line ->
                    if (!valid()) throw ApiError("SESSION","Sesi berubah.")
                    products.detail(user, line.productId).also { check(it.id == line.productId) }
                }
                s = s.copy(stocks = fresh)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                s = s.copy(message = "PO diterima. Muat ulang untuk melihat stok dan HPP.")
            }
        }
    }

    fun open(id: Long) = run { show(po.detail(user, id)) }

    fun edit(row: Purchase?) {
        if (s.busy || (row != null && row.status != "DRAFT")) return
        s = s.copy(screen = PoScreen.EDIT, row = row, draft = row?.draft() ?: PoDraft(), message = null)
    }
    fun update(draft: PoDraft) {
        if (!s.busy && s.draft != null) s = s.copy(screen = PoScreen.EDIT, draft = draft, message = null)
    }
    // Pilih hasil sebelum mengubah jumlah atau harga beli.
    fun scanProduct(code: String) {
        if (s.screen != PoScreen.PRODUCTS || s.draft == null) return
        run {
            s = s.copy(query = code, pickPage = 1, pickNext = null,
                options = emptyList(), suppliers = emptyList())
            val product = products.byCode(user, code)
            require(product.sku.equals(code, true) || product.barcode == code) {
                "Kode produk tidak cocok."
            }
            require(product.active) { "Produk tidak aktif." }
            s = s.copy(options = listOf(product))
        }
    }

    fun pick(screen: PoScreen, query: String = "", page: Int = 1) = run {
        s = s.copy(screen = screen, query = query.trim(), pickPage = page, pickNext = null,
            options = emptyList(), suppliers = emptyList())
        if (screen == PoScreen.PRODUCTS) {
            val result = products.load(user, query, ProductFilter(active = true), page)
            s = s.copy(options = result.items.filter { it.active }, pickNext = result.next)
        } else {
            val result = directory.list(user, Directory.SUPPLIER, query, true, page)
            s = s.copy(suppliers = result.items.filter { it.active }, pickNext = result.next)
        }
    }
    fun up() {
        if (s.busy) return
        when (s.screen) {
            PoScreen.FILTER_SUPPLIER -> s = s.copy(screen = PoScreen.LIST, message = null)
            PoScreen.SUPPLIERS, PoScreen.PRODUCTS -> s = s.copy(screen = PoScreen.EDIT, message = null)
            PoScreen.EDIT -> if (s.row == null) list(s.filter, s.page)
            else s = s.copy(screen = PoScreen.DETAIL, draft = null, message = null)
            PoScreen.DETAIL -> list(s.filter, s.page)
            PoScreen.CHECK -> list(PoFilter())
            PoScreen.LIST -> Unit
        }
    }

    fun save() = run {
        val draft = requireNotNull(s.draft)
        draft.request()
        val supplier = directory.detail(user, Directory.SUPPLIER, requireNotNull(draft.supplier).id)
        require(supplier.active && supplier.id == draft.supplier.id) { "Pilih supplier aktif." }
        show(po.save(user, s.row, draft, ::valid))
    }
    fun receive(row: Purchase) = run {
        if (s.screen == PoScreen.DETAIL && s.row == row) show(po.receive(user, row, ::valid))
    }
    fun cancel(row: Purchase, reason: String) = run {
        if (s.screen == PoScreen.DETAIL && s.row == row) show(po.cancel(user, row, reason, ::valid))
    }
}
