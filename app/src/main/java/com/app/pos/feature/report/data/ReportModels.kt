package com.app.pos.feature.report.data

import com.app.pos.feature.auth.data.StaffProfile
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ReportKind(val title: String) {
    DASHBOARD("Dashboard"), SUMMARY("Ringkasan"), PRODUCTS("Produk"),
    CATEGORIES("Kategori"), CASHIERS("Kasir"), PAYMENTS("Pembayaran"), STOCK("Persediaan")
}

enum class ProductRank(val field: String, val label: String) {
    QTY("qty", "Jumlah terjual"), REVENUE("revenue", "Penjualan"), PROFIT("profit", "Laba kotor")
}

fun StaffProfile.allowsReport(kind: ReportKind): Boolean {
    val key = if (kind == ReportKind.DASHBOARD) "DASHBOARD" else "REPORT"
    return role in setOf("ADMIN", "SUPERVISOR") && key in menus
}

// Semua tanggal menggunakan WIB, termasuk saat zona waktu ponsel berbeda.
object ReportDates {
    private fun zone() = TimeZone.getTimeZone("Asia/Jakarta")
    private fun format(pattern: String = "yyyy-MM-dd") =
        SimpleDateFormat(pattern, Locale.forLanguageTag("id-ID")).apply {
            timeZone = zone()
            isLenient = false
        }
    private fun parse(value: String): Date {
        require(value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) { "Format tanggal tidak valid." }
        return requireNotNull(runCatching { format().parse(value) }.getOrNull()) { "Tanggal tidak valid." }
    }
    fun today(now: Date = Date()): String = format().format(now)
    fun label(day: String): String = format("d MMM yyyy").format(parse(day))
    fun add(day: String, days: Int): String {
        val cal = Calendar.getInstance(zone())
        cal.time = parse(day)
        cal.add(Calendar.DAY_OF_MONTH, days)
        return today(cal.time)
    }
    fun range(preset: Int, day: String = today()): ReportRange {
        val first = day.take(7) + "-01"
        return when (preset) {
            0 -> ReportRange(day)
            1 -> ReportRange(add(day, -6), day)
            2 -> ReportRange(first, day)
            3 -> {
                val end = add(first, -1)
                ReportRange(end.take(7) + "-01", end)
            }
            else -> error("Periode tidak tersedia")
        }
    }
}

data class ReportRange(val from: String, val to: String = from) {
    fun validate() {
        require(from <= to) { "Tanggal akhir mendahului tanggal awal." }
        require(ReportDates.add(from, 365) >= ReportDates.add(to, 0)) { "Maksimal 366 hari." }
    }
    fun label() = if (from == to) ReportDates.label(from)
    else ReportDates.label(from) + " – " + ReportDates.label(to)
}

data class ReportQuery(val kind: ReportKind, val dates: ReportRange,
                       val sort: ProductRank = ProductRank.QTY) {
    fun validate() {
        if (kind == ReportKind.STOCK) return
        dates.validate()
        require(kind != ReportKind.DASHBOARD || dates.from == dates.to) { "Pilih satu hari." }
    }
}

data class ReportTotals(
    val transactions: Int, val itemsSold: Int, val subtotal: BigDecimal?,
    val totalDiscount: BigDecimal?, val netSales: BigDecimal?, val taxAmount: BigDecimal?,
    val grandTotal: BigDecimal?, val totalCost: BigDecimal?, val grossProfit: BigDecimal?,
    val grossMarginPercent: BigDecimal?, val averageTransaction: BigDecimal?,
    val voidTransactions: Int, val voidAmount: BigDecimal?
)
data class ReportHour(val hour: Int, val transactions: Int, val grandTotal: BigDecimal)
data class ReportDay(val date: String, val transactions: Int, val itemsSold: Int,
                     val grandTotal: BigDecimal?, val netSales: BigDecimal?, val grossProfit: BigDecimal?)
data class ReportProduct(val productName: String, val sku: String, val unit: String,
                         val qtySold: Long, val revenue: BigDecimal?, val cost: BigDecimal?, val grossProfit: BigDecimal?)
data class ReportPayment(val method: String, val label: String?, val count: Int, val amount: BigDecimal?)
data class ReportCategory(val categoryName: String?, val qtySold: Long, val revenue: BigDecimal?,
                          val cost: BigDecimal?, val grossProfit: BigDecimal?, val contributionPercent: BigDecimal?)
data class ReportCashier(val username: String, val fullName: String?, val transactions: Int,
                         val totalSales: BigDecimal?, val averageTransaction: BigDecimal?)
data class ReportStockGroup(val categoryName: String?, val productCount: Int, val stockQty: Long,
                            val costValue: BigDecimal?, val retailValue: BigDecimal?)

sealed interface ReportResult
data class DailyDashboard(val date: String, val totals: ReportTotals, val openShifts: Int,
                          val lowStockCount: Int, val topProducts: List<ReportProduct>?, val hourlySales: List<ReportHour>?,
                          val payments: List<ReportPayment>?) : ReportResult
data class SalesSummary(val dateFrom: String, val dateTo: String, val totals: ReportTotals,
                        val daily: List<ReportDay>) : ReportResult
data class ProductRanking(val rows: List<ReportProduct>) : ReportResult
data class CategorySales(val rows: List<ReportCategory>) : ReportResult
data class CashierSales(val rows: List<ReportCashier>) : ReportResult
data class PaymentSales(val rows: List<ReportPayment>) : ReportResult
data class InventoryValue(val totalProducts: Int, val totalStockQty: Long,
                          val totalCostValue: BigDecimal?, val totalRetailValue: BigDecimal?, val potentialProfit: BigDecimal?,
                          val lowStockCount: Int, val categories: List<ReportStockGroup>?) : ReportResult
