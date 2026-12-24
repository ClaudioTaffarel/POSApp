package com.app.pos.feature.activitylog.data

import com.app.pos.core.network.*
import com.app.pos.feature.auth.data.StaffProfile

class ActivityLogRepository(private val api: ActivityLogApi) {
    suspend fun load(user: StaffProfile, filter: LogFilter, page: Int): LogPage {
        if (!user.canReadLogs()) throw ApiError("FORBIDDEN", "Akses log ditolak.")
        require(page > 0) { "Halaman tidak valid." }
        filter.check()
        val data = api.list(filter.action,filter.userId,filter.from,filter.to,page).checked()
        val rows = data.data ?: throw ApiError("EMPTY", "Data log tidak tersedia.")
        val meta = data.meta ?: throw ApiError("META", "Info halaman tidak tersedia.")
        if (meta.page != page || meta.size <= 0 || meta.totalItems < 0 ||
            (meta.hasNext && (rows.isEmpty() || meta.page >= meta.totalPages)) ||
            rows.any { it.id <= 0 || it.action.isBlank() || it.createdAt.length < 10 })
            throw ApiError("DATA", "Data log tidak sesuai. Muat ulang.")
        return LogPage(rows,meta.totalItems,meta.hasNext)
    }
}
