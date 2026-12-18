package com.app.pos.feature.directory.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.ApiError
import com.app.pos.core.network.userMessage
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.directory.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ContactScreen { LIST, DETAIL, FORM }

data class DirectoryState(
    val screen: ContactScreen = ContactScreen.LIST,
    val query: String = "", val active: Boolean? = null,
    val rows: List<Contact> = emptyList(), val total: Int = 0, val next: Int? = null,
    val selected: Contact? = null, val sales: List<MemberSale>? = null,
    val busy: Boolean = false, val writing: Boolean = false,
    val error: String? = null, val missingPhone: String? = null,
    val uncertain: Boolean = false, val expired: Boolean = false
)

class DirectoryViewModel(
    private val repo: DirectoryRepository,
    private val sessions: TokenStore
) : ViewModel() {
    private val current = MutableStateFlow(DirectoryState())
    val state = current.asStateFlow()
    private lateinit var user: StaffProfile
    private lateinit var type: Directory
    private var owner: String? = null
    private var task: Job? = null
    private var dirty = false
    var draft = ContactDraft()
        private set

    fun start(profile: StaffProfile, directory: Directory) {
        val session = sessions.current
        if (session == null || session.userId != profile.id || !directory.allows(profile) ||
            (owner != null && session.id != owner)) {
            task?.cancel()
            current.value = DirectoryState(expired = true)
            return
        }
        if (owner != null) return
        owner = session.id
        user = profile
        type = directory
        reload()
    }

    // Saat pencarian berganti, batalkan GET sebelumnya. Jangan batalkan permintaan simpan.
    private fun execute(write: Boolean = false, phone: String? = null,
                        block: suspend () -> DirectoryState) {
        if (current.value.writing || current.value.expired) return
        if (sessions.current?.id != owner) {
            current.value = DirectoryState(expired = true)
            return
        }
        task?.cancel()
        val before = current.value.copy(error = null, missingPhone = null, busy = false, writing = false)
        current.value = before.copy(busy = true, writing = write)
        task = viewModelScope.launch {
            try {
                val result = block()
                ensureActive()
                current.value = result.copy(busy = false, writing = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val api = e as? ApiError
                val missing = phone != null && api?.code in listOf("NOT_FOUND", "HTTP_404")
                val unsure = write && (e is java.io.IOException ||
                        e is com.google.gson.JsonParseException || api?.code == "EMPTY" ||
                        api?.code?.startsWith("HTTP_5") == true)
                if (unsure) dirty = true
                val message = when {
                    missing -> "Nomor belum terdaftar."
                    unsure -> "Hasil belum pasti. Kembali dan periksa daftar sebelum mengirim lagi."
                    api?.code == "DATA_IN_USE" -> "Pelanggan sudah bertransaksi. Nonaktifkan lewat Edit."
                    !api?.fields.isNullOrEmpty() -> api?.fields?.values?.joinToString("\n")
                    e is IllegalArgumentException -> e.message
                    else -> e.userMessage()
                }
                current.value = before.copy(error = message, uncertain = unsure,
                    missingPhone = if (missing) phone else null)
            } finally {
                if (isActive && sessions.current?.id != owner) current.value = DirectoryState(expired = true)
            }
        }
    }

    fun reload(query: String = state.value.query, active: Boolean? = state.value.active, wait: Boolean = false) {
        if (current.value.writing || current.value.expired) return
        current.value = DirectoryState(query = query, active = active)
        fetch(1, wait)
    }

    fun more() {
        val s = current.value
        if (!s.busy) s.next?.let { fetch(it, false) }
    }

    private fun fetch(page: Int, wait: Boolean) {
        val s = current.value
        execute {
            if (wait) delay(300)
            val result = repo.list(user, type, s.query, s.active, page)
            val list = (s.rows + result.items).distinctBy { it.id }
            s.copy(rows = list, total = result.total, next = result.next, error = null)
        }
    }

    fun open(id: Long) {
        execute { show(repo.detail(user, type, id)) }
    }

    fun lookup() {
        val number = current.value.query.trim()
        if (type == Directory.CUSTOMER && validMobile(number)) {
            execute(phone = number) { show(repo.findPhone(user, number)) }
        }
    }

    private fun show(row: Contact) = current.value.copy(screen = ContactScreen.DETAIL,
        selected = row, sales = null, error = null, uncertain = false, missingPhone = null)

    fun edit(phone: String = "") {
        val s = current.value
        if (s.writing || s.uncertain || s.expired) return
        task?.cancel()
        draft = s.selected?.let(ContactDraft::from) ?: ContactDraft(phone = phone)
        current.value = s.copy(screen = ContactScreen.FORM, busy = false, error = null, missingPhone = null)
    }

    fun keep(input: ContactDraft) {
        if (state.value.screen == ContactScreen.FORM && !state.value.busy) draft = input
    }

    fun save(input: ContactDraft) {
        val s = current.value
        if (s.screen != ContactScreen.FORM || s.busy || s.uncertain) return
        draft = input
        execute(write = true) {
            val saved = repo.save(user, type, s.selected?.id, input)
            dirty = true
            show(saved)
        }
    }

    fun remove() {
        val s = current.value
        val row = s.selected ?: return
        if (s.screen != ContactScreen.DETAIL || s.busy || s.uncertain) return
        execute(write = true) {
            repo.remove(user, type, row)
            dirty = true
            DirectoryState(query = s.query, active = s.active)
        }
        // Baca ulang secara terpisah agar GET gagal tidak mengulang DELETE.
        val request = task
        viewModelScope.launch {
            request?.join()
            if (task == request && state.value.screen == ContactScreen.LIST && !state.value.expired) {
                dirty = false
                reload()
            }
        }
    }

    fun history() {
        val s = current.value
        val row = s.selected ?: return
        if (type == Directory.CUSTOMER && !s.busy && !s.uncertain)
            execute { s.copy(sales = repo.history(user, row.id), error = null) }
    }

    fun back(): Boolean {
        val s = current.value
        if (s.writing) return true
        if (s.screen == ContactScreen.LIST) return false
        task?.cancel()
        if (s.screen == ContactScreen.FORM && s.selected != null && !s.uncertain) {
            current.value = show(s.selected).copy(busy = false)
        } else if (dirty || s.rows.isEmpty()) {
            dirty = false
            reload()
        } else current.value = s.copy(screen = ContactScreen.LIST, selected = null, sales = null,
            error = null, busy = false, missingPhone = null, uncertain = false)
        return true
    }
}
