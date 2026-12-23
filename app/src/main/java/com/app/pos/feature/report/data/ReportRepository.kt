package com.app.pos.feature.report.data

import com.app.pos.core.network.ApiError
import com.app.pos.core.network.required
import com.app.pos.feature.auth.data.StaffProfile

class ReportRepository(private val api: ReportApi) {
    suspend fun load(user: StaffProfile, q: ReportQuery): ReportResult {
        if (!user.allowsReport(q.kind)) throw ApiError("FORBIDDEN", "Akses laporan ditolak.")
        q.validate()
        val (from, to) = q.dates
        return when (q.kind) {
            ReportKind.DASHBOARD -> api.dashboard(from).required().also {
                checkData(it.date == from && it.totals.grandTotal != null &&
                        it.hourlySales.orEmpty().all { h -> h.hour in 0..23 && h.grandTotal.signum() >= 0 })
            }
            ReportKind.SUMMARY -> api.summary(from, to).required().also {
                checkData(it.dateFrom == from && it.dateTo == to && it.totals.grandTotal != null &&
                        it.daily.all { row -> row.date in from..to && ReportDates.add(row.date,0) == row.date } &&
                        it.daily.distinctBy { row -> row.date }.size == it.daily.size)
            }
            ReportKind.PRODUCTS -> ProductRanking(api.products(from, to, q.sort.field).required())
            ReportKind.CATEGORIES -> CategorySales(api.categories(from, to).required())
            ReportKind.CASHIERS -> CashierSales(api.cashiers(from, to).required())
            ReportKind.PAYMENTS -> PaymentSales(api.payments(from, to).required())
            ReportKind.STOCK -> api.inventory().required()
        }
    }

    private fun checkData(ok: Boolean) {
        if (!ok) throw ApiError("REPORT_DATA", "Data atau periode tidak sesuai. Muat ulang.")
    }
}
