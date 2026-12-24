package com.app.pos.feature.activitylog.data

import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.report.data.ReportDates
import java.util.Locale

fun StaffProfile.canReadLogs() = role == "ADMIN" && "ACTIVITY_LOG" in menus

data class LogEntry(
    val id: Long, val userId: Long?, val username: String?, val action: String,
    val entityType: String?, val entityId: Long?, val description: String?,
    val ipAddress: String?, val createdAt: String
)

data class LogFilter(val action: String? = null, val userId: Long? = null,
                     val from: String? = null, val to: String? = null) {
    fun check() {
        require(action == null || action.matches(Regex("[A-Z0-9_]+"))) { "Periksa kode aksi." }
        require(userId == null || userId > 0) { "Isi ID staf dengan bilangan positif." }
        if (from != null) ReportDates.add(from,0)
        if (to != null) ReportDates.add(to,0)
        require(from == null || to == null || from <= to) { "Tanggal akhir mendahului tanggal awal." }
    }
    companion object {
        fun parse(action: String, id: String, from: String?, to: String?): LogFilter {
            val who = id.trim().takeIf { it.isNotEmpty() }?.let {
                requireNotNull(it.toLongOrNull()) { "ID staf harus berupa angka." }
            }
            return LogFilter(action.trim().uppercase(Locale.ROOT).ifBlank { null },who,from,to)
                .also { it.check() }
        }
    }
}
data class LogPage(val entries: List<LogEntry>, val total: Int, val hasNext: Boolean)
