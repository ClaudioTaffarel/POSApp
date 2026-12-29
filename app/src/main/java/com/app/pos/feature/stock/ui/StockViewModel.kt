package com.app.pos.feature.stock.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.*
import com.app.pos.feature.purchase.data.*
import com.app.pos.feature.sales.data.SaleRepository
import com.app.pos.feature.stock.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class StockScreen { LOW, PRODUCTS, CARD, COUNTS }
data class StockState(
    val screen: StockScreen = StockScreen.LOW, val page: Int = 1, val next: Int? = null,
    val query: String = "", val filter: StockFilter = StockFilter(),
    val items: List<Product> = emptyList(), val selected: Product? = null,
    val moves: List<Movement> = emptyList(), val counts: List<StockCount> = emptyList(),
    val document: String? = null, val error: String? = null, val busy: Boolean = false,
    val expired: Boolean = false
)

class StockViewModel(private val stock: StockRepository, private val products: ProductRepository,
                     private val purchases: PurchaseRepository, private val sales: SaleRepository,
                     private val sessions: TokenStore) : ViewModel() {
    private val current = MutableStateFlow(StockState())
    val state = current.asStateFlow()
    private var s: StockState
        get() = current.value
        set(value) { current.value = value }
    private lateinit var user: StaffProfile
    private var owner: String? = null
    private var previous: StockState? = null
    private var job: Job? = null
    private fun valid() = owner != null && sessions.current?.id == owner &&
            sessions.current?.userId == user.id

    fun start(profile: StaffProfile, counts: Boolean) {
        val session = sessions.current
        if (session == null || session.userId != profile.id || (owner != null && owner != session.id)) {
            s = StockState(expired = true)
            return
        }
        if (owner == null || user != profile) {
            owner = session.id
            user = profile
            previous = null
            s = StockState(screen = if (counts) StockScreen.COUNTS else StockScreen.LOW)
        }
        if (!s.busy && s.document == null) refresh()
    }

    private fun load(target: StockState, task: suspend () -> StockState) {
        job?.cancel()
        if (!valid()) { s = StockState(expired = true); return }
        s = target.copy(busy = true, error = null)
        job = viewModelScope.launch {
            val result = try { task() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                target.copy(error = if (e is IllegalArgumentException) e.message else e.userMessage())
            }
            ensureActive()
            s = if (valid()) result.copy(busy = false) else StockState(expired = true)
        }
    }

    // /stock/low bisa mengembalikan ringkasan tanpa imageUrl.
    // Detail hanya diminta untuk baris yang tampil dan akun dengan akses Produk.
    private val photoSlots = Semaphore(3)
    private val resolved = mutableMapOf<Long, String?>()

    internal suspend fun stockPhoto(item: Product): String? {
        val snapshot = s
        fun current() = ::user.isInitialized && valid() && s === snapshot &&
                user.canSeeStock() && snapshot.items.any { it.id == item.id }
        if (!current()) return null
        item.imageUrl?.takeIf { it.isNotBlank() }?.let { return it }
        if (snapshot.screen != StockScreen.LOW || !user.canBrowseProducts()) return null
        return photoSlots.withPermit {
            if (!current()) return@withPermit null
            if (resolved.containsKey(item.id)) return@withPermit resolved[item.id]
            val url = try {
                products.detail(user, item.id).takeIf { it.id == item.id }?.imageUrl
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@withPermit null
            }
            if (!current()) return@withPermit null
            resolved[item.id] = url
            url
        }
    }

    fun browse(all: Boolean, query: String = "", page: Int = 1) {
        previous = null
        resolved.clear()
        val target = StockState(screen = if (all) StockScreen.PRODUCTS else StockScreen.LOW,
            query = query.trim(), page = page)
        load(target) {
            if (!user.canSeeStock()) throw ApiError("FORBIDDEN", "Akses stok ditolak.")
            if (all) {
                val data = products.load(user, target.query, ProductFilter(), page)
                target.copy(items = data.items, next = data.next)
            } else {
                val matches = stock.low(user).lowItems(target.query)
                target.copy(items = matches.drop((page-1)*20).take(20),
                    next = if (matches.size > page*20) page+1 else null)
            }
        }
    }

    fun card(product: Product, filter: StockFilter = StockFilter(), page: Int = 1) {
        if (s.screen != StockScreen.CARD) previous = s.copy(busy = false, error = null)
        val target = StockState(StockScreen.CARD, page, selected = product, filter = filter)
        load(target) {
            val result = stock.movements(user, product.id, filter, page)
            val fresh = if (user.canBrowseProducts()) products.detail(user, product.id) else product
            if (fresh.id != product.id) throw ApiError("DATA", "Produk berubah. Muat ulang.")
            target.copy(moves = result.rows, next = result.next, selected = fresh)
        }
    }

    fun counts(filter: StockFilter = StockFilter(), page: Int = 1) {
        val target = StockState(StockScreen.COUNTS, page, filter = filter)
        load(target) {
            val result = stock.counts(user, filter, page)
            target.copy(counts = result.rows, next = result.next)
        }
    }

    fun refresh(page: Int = s.page, filter: StockFilter = s.filter) {
        when (s.screen) {
            StockScreen.CARD -> s.selected?.let { card(it, filter, page) }
            StockScreen.COUNTS -> counts(filter, page)
            else -> browse(s.screen == StockScreen.PRODUCTS, s.query, page)
        }
    }

    fun back() {
        job?.cancel()
        if (s.document != null) s = s.copy(document = null, error = null, busy = false)
        else if (s.screen == StockScreen.CARD) {
            s = previous ?: StockState()
            previous = null
            refresh()
        }
    }

    private fun StockCount.summary() = buildString {
        appendLine(adjustmentNo)
        appendLine("${createdAt.take(16).replace('T',' ')}  ·  ${createdBy?.fullName.orEmpty()}")
        if (!note.isNullOrBlank()) appendLine(note)
        appendLine("Selisih total  ${totalDifference.signedQty()}")
        for (line in items.orEmpty()) {
            appendLine("\n${line.productName}  ·  ${line.sku.orEmpty()}")
            appendLine("Sistem ${line.systemQty}  →  Fisik ${line.actualQty}   (${line.difference.signedQty()})")
            if (!line.reason.isNullOrBlank()) appendLine(line.reason)
        }
    }.trim()

    fun detail(row: StockCount) {
        val target = s.copy(error = null)
        load(target) { target.copy(document = stock.count(user, row.id).summary()) }
    }

    fun reference(move: Movement) {
        if (!move.canOpen(user)) return
        val number = move.referenceNo ?: return
        val target = s.copy(error = null)
        load(target) {
            val detail = when (move.type) {
                "PURCHASE" -> {
                    val rows = purchases.list(user, PoFilter(search = number), 1).rows
                    val id = rows.firstOrNull { it.purchaseNo == number }?.id
                        ?: throw ApiError("NOT_FOUND", "Nomor PO tidak ditemukan.")
                    val po = purchases.detail(user, id)
                    if (po.purchaseNo != number) throw ApiError("DATA", "Nomor PO tidak cocok.")
                    buildString {
                        appendLine(number)
                        appendLine("${po.supplier.name}  ·  ${po.purchaseDate}")
                        appendLine("${po.status}  ·  ${productMoney(po.totalAmount)}")
                        po.items.orEmpty().forEach { appendLine("\n${it.productName}\n${it.qty} ${it.unit} × ${productMoney(it.costPrice)}") }
                    }
                }
                "SALE", "SALE_VOID" -> {
                    val inv = sales.invoice(user, number)
                    buildString {
                        appendLine(number)
                        appendLine("${inv.saleDate.take(16).replace('T',' ')}  ·  ${inv.statusLabel ?: inv.status}")
                        appendLine("Total  ${productMoney(inv.grandTotal.toBigDecimal())}")
                        inv.voidReason?.let { appendLine(it) }
                        inv.items.orEmpty().forEach { appendLine("\n${it.productName}\n${it.qty} × ${productMoney(it.unitPrice.toBigDecimal())}") }
                    }
                }
                else -> stock.findCount(user, number, move.createdAt.take(10)).summary()
            }
            target.copy(document = detail.trim())
        }
    }
}
