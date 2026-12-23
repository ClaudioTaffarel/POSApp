package com.app.pos.feature.report.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.*
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.report.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class ReportState(val query: ReportQuery, val data: ReportResult? = null,
                       val busy: Boolean = false, val error: String? = null, val expired: Boolean = false)

class ReportViewModel(private val repository: ReportRepository, private val sessions: TokenStore) : ViewModel() {
    private val current = MutableStateFlow(ReportState(ReportQuery(ReportKind.SUMMARY, ReportDates.range(2))))
    val state = current.asStateFlow()
    private var user: StaffProfile? = null
    private var owner: String? = null
    private var job: Job? = null
    private fun valid(profile: StaffProfile): Boolean {
        val active = sessions.current ?: return false
        return active.id == owner && active.userId == profile.id
    }

    fun start(profile: StaffProfile, dashboard: Boolean) {
        val session = sessions.current
        if (session == null || profile.id != session.userId) {
            job?.cancel()
            current.value = ReportState(current.value.query, expired = true)
            return
        }
        val q = current.value.query
        val reuse = user == profile && owner == session.id && dashboard == (q.kind == ReportKind.DASHBOARD)
        user = profile
        owner = session.id
        if (reuse && current.value.busy) return
        load(if (reuse) q else if (dashboard) ReportQuery(ReportKind.DASHBOARD, ReportDates.range(0))
        else ReportQuery(ReportKind.SUMMARY, ReportDates.range(2)))
    }

    fun load(q: ReportQuery = current.value.query) {
        val profile = user ?: return
        job?.cancel()
        if (!valid(profile)) {
            current.value = ReportState(q, expired = true)
            return
        }
        current.value = ReportState(q, busy = true)
        job = viewModelScope.launch {
            val next = try {
                ReportState(q, data = repository.load(profile, q))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val text = when {
                    e is ApiError && e.code in setOf("HTTP_403", "FORBIDDEN") -> "Akses laporan ditolak."
                    e is IllegalArgumentException -> e.message ?: "Periksa tanggal."
                    else -> e.userMessage()
                }
                ReportState(q, error = text)
            }
            ensureActive()
            current.value = if (valid(profile)) next else ReportState(q, expired = true)
        }
    }
}
