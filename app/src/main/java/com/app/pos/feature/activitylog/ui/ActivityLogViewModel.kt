package com.app.pos.feature.activitylog.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.activitylog.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class ActivityLogState(val filter: LogFilter = LogFilter(), val page: Int = 1,
                            val result: LogPage? = null, val busy: Boolean = false, val error: String? = null,
                            val denied: Boolean = false, val expired: Boolean = false)

class ActivityLogViewModel(private val repo: ActivityLogRepository, private val sessions: TokenStore) : ViewModel() {
    private val current = MutableStateFlow(ActivityLogState())
    val state = current.asStateFlow()
    private var owner: String? = null
    private lateinit var actor: StaffProfile
    private fun valid() = owner != null && sessions.current?.id == owner && sessions.current?.userId == actor.id

    fun start(user: StaffProfile) {
        if (!user.canReadLogs()) { current.value = ActivityLogState(denied = true); return }
        if (owner != null) {
            if (!valid() || actor.id != user.id) current.value = ActivityLogState(expired = true)
            return
        }
        actor = user
        owner = sessions.current?.id
        load()
    }

    fun load(filter: LogFilter = current.value.filter, page: Int = 1) {
        if (current.value.busy || current.value.denied || current.value.expired) return
        if (!valid()) { current.value = ActivityLogState(expired = true); return }
        val target = ActivityLogState(filter,page)
        current.value = target.copy(busy = true)
        viewModelScope.launch {
            val next = try { target.copy(result = repo.load(actor,filter,page)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                when ((e as? ApiError)?.code) {
                    "HTTP_401" -> ActivityLogState(expired = true)
                    "FORBIDDEN","HTTP_403" -> ActivityLogState(denied = true)
                    else -> target.copy(error = if (e is IllegalArgumentException) e.message else e.userMessage())
                }
            }
            current.value = if (valid()) next else ActivityLogState(expired = true)
        }
    }
}
