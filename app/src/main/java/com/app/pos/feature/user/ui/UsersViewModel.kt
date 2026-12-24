package com.app.pos.feature.user.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.user.data.*
import com.app.pos.navigation.MenuRouter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class StaffScreen { LIST, DETAIL, NEW, EDIT, RESET }

data class UsersState(
    val screen: StaffScreen = StaffScreen.LIST, val filter: StaffFilter = StaffFilter(),
    val page: Int = 1, val result: StaffPage? = null, val account: StaffAccount? = null,
    val busy: Boolean = false, val error: String? = null, val notice: String? = null,
    val expired: Boolean = false, val denied: Boolean = false, val blocked: Boolean = false
)

class UsersViewModel(private val repo: UserRepository, private val sessions: TokenStore) : ViewModel() {
    private val current = MutableStateFlow(UsersState())
    val state = current.asStateFlow()
    private var s: UsersState
        get() = current.value
        set(value) { current.value = value }
    private lateinit var actor: StaffProfile
    private var owner: String? = null

    private fun valid(): Boolean {
        val session = sessions.current ?: return false
        return owner == session.id && session.userId == actor.id
    }

    fun start(profile: StaffProfile) {
        if (!MenuRouter.canCreate(profile)) { s = UsersState(denied = true); return }
        if (owner != null) {
            if (!valid() || actor.id != profile.id) s = UsersState(expired = true)
            return
        }
        actor = profile
        owner = sessions.current?.id
        load()
    }

    private fun work(initial: UsersState, request: suspend () -> UsersState) {
        if (s.busy || s.denied || s.expired) return
        if (!valid()) { s = UsersState(expired = true); return }
        s = initial.copy(busy = true, error = null, notice = null, blocked = false)
        viewModelScope.launch {
            val next = try { request() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val code = (e as? ApiError)?.code
                val message = when (code) {
                    "SELF_MODIFICATION" -> "Akun sendiri tidak bisa dinonaktifkan atau diubah perannya."
                    "LAST_ADMIN" -> "Minimal satu admin harus tetap aktif."
                    "USERNAME_EXISTS", "DUPLICATE_USERNAME" -> "Username sudah digunakan."
                    else -> when (e) {
                        is IllegalArgumentException -> e.message ?: "Periksa isian."
                        is ApiError -> e.fields.values.firstOrNull() ?: e.message
                        else -> e.userMessage()
                    }
                }
                when (code) {
                    "FORBIDDEN", "HTTP_403" -> UsersState(denied = true)
                    "SESSION", "HTTP_401" -> UsersState(expired = true)
                    else -> initial.copy(busy = false, notice = null, error = message,
                        blocked = code == "UNCERTAIN" || code == "STALE")
                }
            }
            s = if (valid()) next else UsersState(expired = true)
        }
    }

    fun load(filter: StaffFilter = s.filter, page: Int = s.page) {
        val target = UsersState(filter = filter, page = page)
        work(target) {
            val result = repo.list(actor, filter, page)
            if (page > 1 && result.rows.isEmpty()) target.copy(page = 1, result = repo.list(actor,filter,1))
            else target.copy(result = result)
        }
    }

    fun detail(id: Long) {
        val before = s.copy(error = null, notice = null, blocked = false)
        work(before) { before.copy(screen = StaffScreen.DETAIL, account = repo.detail(actor,id)) }
    }

    fun form(screen: StaffScreen) {
        if (s.busy || !valid()) return
        if (screen == StaffScreen.NEW && s.screen == StaffScreen.LIST)
            s = s.copy(screen = screen, account = null, error = null, notice = null)
        if (s.screen == StaffScreen.DETAIL && s.account != null &&
            (screen == StaffScreen.EDIT || (screen == StaffScreen.RESET && s.account?.id != actor.id)))
            s = s.copy(screen = screen, error = null, notice = null)
    }

    fun back(): Boolean {
        if (s.busy) return true
        if (s.screen == StaffScreen.LIST) return false
        if (s.blocked || s.screen == StaffScreen.NEW || s.screen == StaffScreen.DETAIL) load()
        else s = s.copy(screen = StaffScreen.DETAIL, notice = null, error = null)
        return true
    }

    fun save(username: String, fields: StaffEdit, password: String) {
        val before = s
        if (before.blocked || before.screen !in listOf(StaffScreen.EDIT, StaffScreen.NEW)) return
        work(before) {
            val row = if (before.screen == StaffScreen.NEW) repo.add(actor, username, password, fields)
            else repo.update(actor, requireNotNull(before.account), fields, ::valid)
            before.copy(screen = StaffScreen.DETAIL, account = row, error = null,
                notice = if (before.screen == StaffScreen.NEW) "Akun dibuat." else "Perubahan disimpan.")
        }
    }

    fun reset(password: String) {
        val before = s
        if (before.blocked || before.screen != StaffScreen.RESET) return
        work(before) {
            val row = repo.reset(actor, requireNotNull(before.account), password)
            before.copy(screen = StaffScreen.DETAIL, account = row, error = null, notice = "Password direset.")
        }
    }
}
