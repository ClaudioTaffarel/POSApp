package com.app.pos.feature.category.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.ApiError
import com.app.pos.core.network.userMessage
import com.app.pos.core.session.SessionStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.category.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

data class CategoryEditor(
    val original: Category? = null,
    val name: String = original?.name.orEmpty(),
    val description: String = original?.description.orEmpty(),
    val active: Boolean = original?.active ?: true,
    val nameError: String? = null,
    val error: String? = null,
    val inUse: Boolean = false
)

data class CategoryState(
    val rows: List<Category> = emptyList(),
    val busy: Boolean = false,
    val loaded: Boolean = false,
    val editor: CategoryEditor? = null,
    val error: String? = null,
    val expired: Boolean = false,
    val denied: Boolean = false
)

class CategoryViewModel(
    private val repo: CategoryRepository,
    private val sessions: SessionStore
) : ViewModel() {
    private val current = MutableStateFlow(CategoryState())
    val state = current.asStateFlow()
    private var owner: String? = null
    var query = ""
    var filter: Boolean? = null
    private var started = false

    fun start(user: StaffProfile) {
        val session = sessions.current
        if (session == null || session.userId != user.id) {
            current.value = CategoryState(expired = true)
            return
        }
        if (!user.canManageCategories()) {
            current.value = CategoryState(denied = true)
            return
        }
        if (!started) {
            started = true
            owner = session.id
            reload()
        }
    }

    private fun valid() = owner != null && sessions.current?.id == owner

    fun reload() = request {
        current.value = CategoryState(rows = repo.all(), loaded = true)
    }

    fun add() {
        val s = current.value
        if (s.loaded && !s.busy && valid()) current.value = s.copy(editor = CategoryEditor())
    }

    fun open(id: Long) = request {
        val item = repo.detail(id)
        current.value = current.value.copy(editor = CategoryEditor(item))
    }

    fun close() {
        if (!current.value.busy) current.value = current.value.copy(editor = null)
    }

    fun edit(name: String, description: String, active: Boolean) {
        val s = current.value
        val e = s.editor ?: return
        if (s.busy) return
        current.value = s.copy(editor = e.copy(name = name, description = description,
            active = active, error = null, nameError = null, inUse = false))
    }

    fun save() {
        val s = current.value
        val e = s.editor ?: return
        val id = e.original?.id
        val problem = categoryNameError(e.name, id, s.rows)
        if (problem != null) {
            current.value = s.copy(editor = e.copy(nameError = problem))
            return
        }
        write { repo.save(id, CategoryRequest(e.name.trim(), e.description.trim(), e.active)) }
    }

    fun delete() {
        val id = current.value.editor?.original?.id ?: return
        write { repo.delete(id) }
    }

    // Jika DELETE ditolak, pertahankan nama dan deskripsi yang sudah ada di server.
    fun deactivate() {
        val e = current.value.editor ?: return
        val item = e.original ?: return
        if (!e.inUse || !item.active) return
        write {
            val latest = repo.detail(item.id)
            if (latest.active) repo.save(latest.id,
                CategoryRequest(latest.name, latest.description.orEmpty(), false))
        }
    }

    private fun write(action: suspend () -> Unit) = request(writing = true) {
        action()
        // Setelah server menerima perubahan, tutup form sebelum memuat ulang.
        current.value = CategoryState(busy = true)
        current.value = CategoryState(rows = repo.all(), loaded = true)
    }

    private fun request(writing: Boolean = false, action: suspend () -> Unit) {
        val s = current.value
        if (s.busy || !valid() || s.denied) return
        current.value = s.copy(busy = true, error = null,
            editor = s.editor?.copy(error = null, nameError = null, inUse = false))
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val now = current.value
                val form = now.editor
                val api = e as? ApiError
                current.value = when {
                    !valid() -> CategoryState(expired = true)
                    api?.code in listOf("FORBIDDEN", "HTTP_403") -> CategoryState(denied = true)
                    writing && form == null -> CategoryState(
                        error = "Perubahan tersimpan. Muat ulang daftar.")
                    writing && (e is IOException || api?.code?.startsWith("HTTP_5") == true) ->
                        CategoryState(error = "Hasil belum pasti. Muat ulang sebelum mencoba lagi.")
                    form == null -> now.copy(error = e.userMessage())
                    api?.code == "DATA_IN_USE" -> now.copy(editor = form.copy(
                        inUse = true, error = "Kategori masih dipakai produk."))
                    api?.code == "DUPLICATE_DATA" -> now.copy(editor = form.copy(
                        nameError = "Nama kategori sudah dipakai."))
                    else -> now.copy(editor = form.copy(error = e.userMessage()))
                }
            } finally {
                current.value = if (valid()) current.value.copy(busy = false)
                else CategoryState(expired = true)
            }
        }
    }
}
