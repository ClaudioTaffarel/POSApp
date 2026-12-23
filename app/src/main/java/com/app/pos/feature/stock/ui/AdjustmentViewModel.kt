package com.app.pos.feature.stock.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.*
import com.app.pos.feature.stock.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class CountStep { EDIT, PICK, INPUT, REVIEW, DONE, CHECK }

data class AdjustmentState(
    val step: CountStep = CountStep.EDIT,
    val draft: CountDraft = CountDraft(),
    val query: String = "", val page: Int = 1, val next: Int? = null,
    val options: List<Product> = emptyList(),
    val product: Product? = null, val qty: String = "", val reason: String = "",
    val fromPicker: Boolean = false, val result: StockCount? = null,
    val busy: Boolean = false, val expired: Boolean = false,
    val message: String? = null
)

class AdjustmentViewModel(
    private val stock: StockRepository,
    private val products: ProductRepository,
    private val sessions: TokenStore
) : ViewModel() {
    private val current = MutableStateFlow(AdjustmentState())
    val state = current.asStateFlow()
    private var s: AdjustmentState
        get() = current.value
        set(value) { current.value = value }
    private lateinit var user: StaffProfile
    private var owner: String? = null
    private fun valid() = owner != null && sessions.current?.id == owner &&
            sessions.current?.userId == user.id && user.canMakeCount()

    fun start(profile: StaffProfile, checkHistory: Boolean = false) {
        val session = sessions.current
        if (session == null || session.userId != profile.id || !profile.canMakeCount() ||
            (owner != null && owner != session.id)) {
            s = AdjustmentState(expired = true)
            return
        }
        if (owner != null) return
        user = profile
        owner = session.id
        if (checkHistory) s = AdjustmentState(step = CountStep.CHECK,
            message = "Periksa riwayat. Proses simpan sebelumnya terputus.")
    }

    private fun runTask(work: suspend () -> Unit) {
        if (s.busy) return
        if (!valid()) { s = AdjustmentState(expired = true); return }
        s = s.copy(busy = true, message = null)
        viewModelScope.launch {
            try { work() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val text = if (e is IllegalArgumentException) e.message else e.userMessage()
                s = when {
                    e is ApiError && e.code == "COUNT_UNKNOWN" -> s.copy(step = CountStep.CHECK, message = text)
                    s.step == CountStep.REVIEW -> s.copy(step = CountStep.EDIT, message = text)
                    else -> s.copy(message = text)
                }
            } finally {
                s = if (valid()) s.copy(busy = false) else AdjustmentState(expired = true)
            }
        }
    }

    fun note(text: String) {
        if (!s.busy && s.step == CountStep.EDIT) s = s.copy(draft = s.draft.copy(note = text.trim()))
    }

    fun pick(query: String = "", page: Int = 1, byCode: Boolean = false) {
        if (s.step !in listOf(CountStep.EDIT, CountStep.PICK)) return
        runTask {
            val q = query.trim()
            s = s.copy(step = CountStep.PICK, query = q, page = page, options = emptyList(), next = null)
            if (byCode) {
                require(validProductCode(q)) { "Masukkan SKU atau barcode lengkap." }
                val product = products.byCode(user, q)
                require(product.sku.equals(q, true) || product.barcode == q) { "Kode produk tidak cocok." }
                s = s.copy(options = listOf(product))
                begin(product, true)
            } else {
                val result = products.load(user, q, ProductFilter(active = true), page)
                s = s.copy(options = result.items.filter { it.active }, next = result.next)
            }
        }
    }

    fun select(id: Long) {
        if (s.step !in listOf(CountStep.EDIT, CountStep.PICK)) return
        runTask {
            val p = products.detail(user, id)
            require(p.id == id) { "Produk tidak sesuai." }
            begin(p, s.step == CountStep.PICK)
        }
    }

    private fun begin(p: Product, fromPicker: Boolean) {
        require(p.active && p.stock >= 0) { "Produk tidak tersedia." }
        val old = s.draft.rows.firstOrNull { it.productId == p.id }
        require(old != null || s.draft.rows.size < 500) { "Maksimal 500 produk." }
        val changed = old != null && old.systemQty != p.stock
        s = s.copy(step = CountStep.INPUT, product = p, fromPicker = fromPicker,
            qty = if (changed) "" else old?.actualQty?.toString().orEmpty(),
            reason = if (changed) "" else old?.reason.orEmpty(),
            message = if (changed) "Stok berubah. Hitung ulang barang ini." else null)
    }

    fun input(qty: String, reason: String) {
        if (s.step == CountStep.INPUT && !s.busy) s = s.copy(qty = qty, reason = reason, message = null)
    }

    fun applyLine() {
        if (s.busy || s.step != CountStep.INPUT) return
        val p = s.product ?: return
        try {
            val qty = requireNotNull(s.qty.trim().toIntOrNull()) { "Isi jumlah fisik dengan bilangan bulat." }
            val line = CountEntry.from(p, qty, s.reason)
            s = AdjustmentState(draft = s.draft.put(line))
        } catch (e: IllegalArgumentException) { s = s.copy(message = e.message) }
    }

    fun remove() {
        if (s.busy || s.step != CountStep.INPUT) return
        val id = s.product?.id ?: return
        s = AdjustmentState(draft = s.draft.copy(rows = s.draft.rows.filterNot { it.productId == id }))
    }

    fun back() {
        if (s.busy) return
        s = when (s.step) {
            CountStep.INPUT -> if (s.fromPicker) s.copy(step = CountStep.PICK, product = null, message = null)
            else AdjustmentState(draft = s.draft)
            CountStep.PICK, CountStep.REVIEW -> AdjustmentState(draft = s.draft)
            else -> return
        }
    }

    fun review() {
        if (s.busy || s.step != CountStep.EDIT) return
        try {
            s.draft.request()
            s = s.copy(step = CountStep.REVIEW, message = null)
        } catch (e: IllegalArgumentException) { s = s.copy(message = e.message) }
    }

    fun submit() {
        if (s.busy || s.step != CountStep.REVIEW) return
        val draft = s.draft
        runTask {
            // Batasi pembacaan paralel. Jangan menimpa perubahan yang diketahui.
            for (batch in draft.rows.chunked(4)) {
                if (!valid()) throw ApiError("SESSION", "Sesi berubah.")
                val fresh = coroutineScope {
                    batch.map { async { products.detail(user, it.productId) } }.awaitAll()
                }
                for ((line, p) in batch.zip(fresh)) {
                    require(p.id == line.productId && p.sku == line.sku && p.active && p.unit == line.unit) {
                        "Data ${line.sku} berubah. Hapus baris dan pilih ulang."
                    }
                    if (line.systemQty != p.stock) {
                        begin(p, false)
                        return@runTask
                    }
                }
            }
            val result = stock.saveCount(user, draft, ::valid)
            val baseline = draft.rows.associate { it.productId to it.systemQty }
            val changed = result.items.orEmpty().any { baseline[it.productId] != it.systemQty }
            s = AdjustmentState(step = CountStep.DONE, result = result, busy = true,
                message = if (changed) "Stok berubah saat diproses. Cek selisih pada dokumen ini." else null)
        }
    }

    // Pemeriksaan setelah simpan hanya membaca data, tanpa POST kedua.
    fun verify(line: CountLine) {
        val row = s.result ?: return
        if (s.step != CountStep.DONE || !user.canSeeStock()) return
        runTask {
            val filter = StockFilter(type = "ADJUSTMENT", reference = row.adjustmentNo)
            val moves = stock.movements(user, line.productId, filter, 1).rows
            val found = moves.any {
                it.referenceNo == row.adjustmentNo && it.type == "ADJUSTMENT" && it.balanced() &&
                        it.stockBefore == line.systemQty && it.qtyChange == line.difference && it.stockAfter == line.actualQty
            }
            val message = when {
                found -> "${line.productName} · Mutasi cocok, ${line.systemQty} → ${line.actualQty}."
                line.difference == 0 -> "Selisih nol. Tidak ada perubahan jumlah."
                else -> "Mutasi belum cocok. Cek kartu stok dan nomor dokumen."
            }
            s = s.copy(message = message)
        }
    }
}
