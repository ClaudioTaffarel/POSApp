package com.app.pos.feature.store.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.store.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class StoreState(val shop: StoreInfo? = null, val editing: Boolean = false,
                      val draft: StoreForm? = null, val busy: Boolean = false, val error: String? = null,
                      val saved: Boolean = false, val blocked: Boolean = false,
                      val expired: Boolean = false, val denied: Boolean = false)

class StoreViewModel(private val repo: StoreRepository, private val sessions: TokenStore) : ViewModel() {
    private val current = MutableStateFlow(StoreState())
    val state = current.asStateFlow()
    private var s: StoreState
        get() = current.value
        set(value) { current.value = value }
    private var owner: String? = null
    private lateinit var actor: StaffProfile
    private fun valid() = owner != null && sessions.current?.id == owner && sessions.current?.userId == actor.id

    fun start(user: StaffProfile) {
        if (!user.canEditStore()) { s = StoreState(denied = true); return }
        if (owner != null) {
            if (!valid() || user.id != actor.id) s = StoreState(expired = true)
            return
        }
        owner = sessions.current?.id
        actor = user
        reload()
    }
    fun reload() = work(StoreState()) { StoreState(shop = repo.settings(actor)) }

    fun edit() {
        if (!s.busy && s.shop != null && !s.blocked) s = s.copy(editing = true, saved = false, error = null)
    }
    fun cancel() {
        if (!s.busy && !s.blocked) s = StoreState(shop = s.shop)
    }
    fun keep(form: StoreForm) {
        if (s.editing && !s.busy && !s.blocked) s = s.copy(draft = form)
    }
    fun save(form: StoreForm) {
        val old = s.shop ?: return
        if (!s.editing || s.blocked) return
        work(s.copy(draft = form)) {
            StoreState(shop = repo.save(actor,old,form,::valid), saved = true)
        }
    }
    private fun work(before: StoreState, action: suspend () -> StoreState) {
        if (s.busy || s.denied || s.expired) return
        if (!valid()) { s = StoreState(expired = true); return }
        s = before.copy(busy = true, error = null)
        viewModelScope.launch {
            val result = try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val code = (e as? ApiError)?.code
                when (code) {
                    "HTTP_401","SESSION" -> StoreState(expired = true)
                    "HTTP_403","FORBIDDEN" -> StoreState(denied = true)
                    else -> before.copy(busy = false, blocked = code == "STALE" || code == "UNCERTAIN",
                        error = when (e) {
                            is IllegalArgumentException -> e.message
                            is ApiError -> e.fields.values.firstOrNull() ?: e.message
                            else -> e.userMessage()
                        })
                }
            }
            s = if (valid()) result else StoreState(expired = true)
        }
    }
}
