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
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class ProductListState(
    val query: String = "",
    val filter: ProductFilter = ProductFilter(),
    val categories: List<Category> = emptyList(),
    val items: List<Product> = emptyList(),
    val total: Int = 0,
    val next: Int? = null,
    val loading: Boolean = false,
    val failedPage: Int? = null,
    val error: String? = null,
    val expired: Boolean = false,
    val denied: Boolean = false
)

class ProductListViewModel(
    private val products: ProductRepository,
    private val categoryRepo: CategoryRepository,
    private val sessions: TokenStore
) : ViewModel() {
    private val current = MutableStateFlow(ProductListState())
    val state = current.asStateFlow()
    private var profile: StaffProfile? = null
    private var owner: String? = null
    private var task: Job? = null
    private var categoryTask: Job? = null
    private var revision = 0

    fun start(user: StaffProfile, initialCategory: Long? = null) {
        val session = sessions.current
        if (session == null || session.userId != user.id || !user.canBrowseProducts()) {
            task?.cancel()
            categoryTask?.cancel()
            owner = null
            profile = null
            val expired = session == null || session.userId != user.id
            current.value = ProductListState(expired = expired, denied = !expired)
            return
        }
        if (owner == session.id && profile == user) return
        owner = session.id
        profile = user
        current.value = ProductListState(filter = ProductFilter(
            categoryId = initialCategory?.takeIf { it > 0L }))
        refresh()
    }

    internal fun photoImporter(): PhotoImport? {
        val user = profile ?: return null
        val sessionId = owner ?: return null
        if (!valid() || user.role != "ADMIN" || !user.canEditProducts()) return null
        return PhotoImport(products, user, { valid() && owner == sessionId && profile == user })
    }

    private fun valid() = owner != null && sessions.current?.id == owner

    // Kategori bersifat tambahan. Jika GET /categories ditolak, daftar produk tetap berfungsi.
    private fun loadCategories() {
        categoryTask?.cancel()
        categoryTask = viewModelScope.launch {
            try {
                val rows = categoryRepo.all()
                ensureActive()
                if (valid()) current.update { it.copy(categories = rows) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Filter lain tetap bisa dipakai. Muat ulang akan mencoba lagi.
            } finally {
                if (isActive && !valid()) current.value = ProductListState(expired = true)
            }
        }
    }

    fun refresh() {
        loadCategories()
        fetch(1)
    }

    fun search(value: String) {
        if (value == current.value.query) return
        current.update { it.copy(query = value) }
        fetch(1, pause = value.isNotBlank())
    }

    fun applyFilter(filter: ProductFilter) {
        if (filter == current.value.filter) return
        current.update { it.copy(filter = filter) }
        fetch(1)
    }

    fun clearAll() {
        val s = current.value
        if (s.query.isEmpty() && s.filter == ProductFilter()) return
        current.value = s.copy(query = "", filter = ProductFilter())
        fetch(1)
    }

    fun more() {
        val s = current.value
        if (!s.loading && s.failedPage == null) s.next?.let { fetch(it) }
    }

    fun retry() {
        val s = current.value
        if (!s.loading) s.failedPage?.let { fetch(it) }
    }

    private fun fetch(page: Int, pause: Boolean = false) {
        val user = profile ?: return
        if (!valid()) {
            current.value = ProductListState(expired = true)
            return
        }
        // Permintaan lama tidak boleh menimpa hasil pencarian yang baru.
        val ticket = ++revision
        task?.cancel()
        val snapshot = current.value
        val previous = if (page == 1) emptyList() else snapshot.items
        current.value = snapshot.copy(
            items = previous, total = if (page == 1) 0 else snapshot.total,
            next = null, loading = true, error = null, failedPage = null
        )
        task = viewModelScope.launch {
            try {
                if (pause) delay(300)
                val result = products.load(user, snapshot.query, snapshot.filter, page)
                ensureActive()
                if (ticket != revision || !valid()) return@launch
                val combined = (previous + result.items).distinctBy { it.id }
                current.update { it.copy(items = combined, total = result.total,
                    next = result.next, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ticket != revision) return@launch
                if (e is ApiError && e.code in setOf("FORBIDDEN", "HTTP_403")) {
                    current.value = ProductListState(denied = true)
                } else {
                    current.update { it.copy(loading = false, failedPage = page, error = e.userMessage()) }
                }
            } finally {
                if (ticket == revision && !valid()) current.value = ProductListState(expired = true)
            }
        }
    }
}
