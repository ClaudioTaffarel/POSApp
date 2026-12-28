package com.app.pos.feature.product.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.ApiError
import com.app.pos.core.network.userMessage
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.category.data.Category
import com.app.pos.feature.category.data.CategoryRepository
import com.app.pos.feature.product.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProductDetailState(
    val product: Product? = null,
    val editing: Boolean = false,
    val categories: List<Category> = emptyList(),
    val busy: Boolean = false,
    val writing: Boolean = false,
    val error: String? = null,
    val inUse: Boolean = false,
    val changed: Boolean = false,
    val deleted: Boolean = false,
    val expired: Boolean = false,
    val uncertain: Boolean = false
)

class ProductDetailViewModel(
    private val products: ProductRepository,
    private val categories: CategoryRepository,
    private val sessions: TokenStore
) : ViewModel() {
    private val current = MutableStateFlow(ProductDetailState())
    val state = current.asStateFlow()
    private var owner: String? = null
    private lateinit var user: StaffProfile
    private var productId = 0L
    private var code: String? = null
    private var creating = false
    var draft = ProductDraft()
    var photo: ByteArray? = null
        private set
    private var uploaded: String? = null

    fun selectPhoto(data: ByteArray?) {
        if (!current.value.editing || current.value.busy) return
        photo = data
        uploaded = null
    }

    fun start(profile: StaffProfile, id: Long, lookup: String?, create: Boolean) {
        val session = sessions.current
        if (session == null || session.userId != profile.id ||
            (owner != null && owner != session.id)) {
            current.value = ProductDetailState(expired = true)
            return
        }
        if (owner != null) return
        owner = session.id
        user = profile
        productId = id
        code = lookup
        creating = create
        reload()
    }

    fun reload() {
        if (creating) edit() else perform {
            val row = code?.let { products.byCode(user, it) } ?: products.detail(user, productId)
            productId = row.id
            code = null
            current.value = ProductDetailState(product = row, changed = current.value.changed)
        }
    }

    fun edit() {
        val row = current.value.product
        if (!user.canEditProducts() || (row == null && !creating)) return
        perform {
            val options = categories.all().filter { it.active }
            if (options.isEmpty()) throw ApiError("CATEGORY", "Buat kategori aktif terlebih dahulu.")
            photo = null
            uploaded = null
            draft = row?.let(ProductDraft::from) ?: ProductDraft()
            current.value = current.value.copy(editing = true, categories = options, inUse = false)
        }
    }

    fun cancelEdit() {
        if (!current.value.busy) current.value = current.value.copy(editing = false, error = null)
    }

    fun save() {
        val snapshot = current.value
        if (!snapshot.editing || snapshot.busy || snapshot.uncertain) return
        val body = try {
            draft.request(snapshot.product, snapshot.categories.map { it.id }.toSet())
        } catch (e: IllegalArgumentException) {
            current.value = snapshot.copy(error = e.message)
            return
        }
        perform(write = true) {
            val bytes = photo
            val url = if (bytes == null) body.imageUrl else try {
                uploaded ?: ProductPhotos.upload(bytes).also { uploaded = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val why = (e as? IllegalArgumentException)?.message ?: "Upload gagal. Cek jaringan dan preset."
                current.value = current.value.copy(error = why, writing = false)
                return@perform
            }
            if (owner == null || sessions.current?.id != owner) return@perform
            val result = products.save(user, snapshot.product?.id, body.copy(imageUrl = url))
            photo = null
            uploaded = null
            productId = result.id
            creating = false
            code = null
            // Perubahan sudah diterima. Jika pembacaan ulang gagal, jangan ulang POST/PUT.
            current.value = ProductDetailState(product = result, changed = true, busy = true)
            val fresh = products.detail(user, result.id)
            current.value = current.value.copy(product = fresh,
                error = if (bytes != null && fresh.imageUrl != url)
                    "Produk tersimpan, tetapi URL foto tidak cocok. Cek API." else null)
        }
    }

    fun remove() {
        val row = current.value.product ?: return
        if (current.value.editing || current.value.uncertain) return
        perform(write = true) {
            products.delete(user, row.id)
            current.value = ProductDetailState(changed = true, deleted = true)
        }
    }

    private fun perform(write: Boolean = false, block: suspend () -> Unit) {
        val before = current.value
        if (before.busy || before.expired || before.deleted) return
        if (owner == null || sessions.current?.id != owner) {
            current.value = ProductDetailState(expired = true)
            return
        }
        current.value = before.copy(busy = true, writing = write, error = null, inUse = false)
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val s = current.value
                val inUse = e is ApiError && e.code == "DATA_IN_USE"
                val uncertain = s.writing && (e !is ApiError ||
                        e.code.startsWith("HTTP_5") || e.code == "EMPTY")
                val message = when {
                    write && !s.writing -> "Tersimpan. Muat ulang untuk memeriksa data terbaru."
                    uncertain -> "Hasil belum pasti. Kembali dan cek SKU sebelum mengirim ulang."
                    inUse -> "Produk sudah dipakai. Pilih Edit dan matikan Produk aktif."
                    e is ApiError && e.fields.isNotEmpty() -> e.fields.values.joinToString("\n")
                    else -> e.userMessage()
                }
                current.value = s.copy(error = message, inUse = inUse, uncertain = uncertain,
                    changed = s.changed || uncertain)
            } finally {
                current.value = if (sessions.current?.id == owner)
                    current.value.copy(busy = false, writing = false)
                else ProductDetailState(expired = true)
            }
        }
    }
}
