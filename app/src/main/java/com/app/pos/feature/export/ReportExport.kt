package com.app.pos.feature.export

import com.app.pos.feature.report.data.*
import java.math.BigDecimal

data class Section(val name: String, val columns: List<String>, val rows: List<List<Any?>>)
data class ReportFile(val title: String, val period: String, val filename: String,
                      val sections: List<Section>)

fun reportFile(q: ReportQuery, data: ReportResult): ReportFile {
    val parts = mutableListOf<Section>()
    fun section(name: String, keys: String, rows: List<List<Any?>>) {
        val columns = keys.split('|')
        require(rows.all { it.size == columns.size })
        parts += Section(name, columns, rows)
    }
    val kind = when (data) {
        is DailyDashboard -> error("Buka tab Laporan.")
        is SalesSummary -> {
            require(q.dates.from == data.dateFrom && q.dates.to == data.dateTo)
            with(data.totals) {
                section("Total periode", "Indikator|Nilai", listOf(
                    listOf("Transaksi", transactions), listOf("Barang terjual", itemsSold),
                    listOf("Subtotal", subtotal), listOf("Diskon", totalDiscount),
                    listOf("Penjualan bersih", netSales), listOf("Pajak", taxAmount),
                    listOf("Total termasuk pajak", grandTotal), listOf("HPP", totalCost),
                    listOf("Laba kotor", grossProfit), listOf("Margin kotor (%)", grossMarginPercent),
                    listOf("Rata-rata transaksi", averageTransaction),
                    listOf("Transaksi void", voidTransactions), listOf("Nilai void", voidAmount)))
            }
            section("Harian","Tanggal|Transaksi|Barang|Total|Penjualan bersih|Laba kotor",
                data.daily.sortedBy { it.date }.map {
                    listOf(it.date,it.transactions,it.itemsSold,it.grandTotal,it.netSales,it.grossProfit)
                })
            ReportKind.SUMMARY
        }
        is ProductRanking -> {
            section("Produk teratas · " + q.sort.label,"Produk|SKU|Satuan|Terjual|Penjualan|HPP|Laba kotor",
                data.rows.map { listOf(it.productName,it.sku,it.unit,it.qtySold,it.revenue,it.cost,it.grossProfit) })
            ReportKind.PRODUCTS
        }
        is CategorySales -> {
            section("Penjualan per kategori","Kategori|Terjual|Penjualan|HPP|Laba kotor|Kontribusi (%)",
                data.rows.map { listOf(it.categoryName,it.qtySold,it.revenue,it.cost,it.grossProfit,it.contributionPercent) })
            ReportKind.CATEGORIES
        }
        is CashierSales -> {
            section("Per kasir","Username|Nama|Transaksi|Penjualan|Rata-rata",
                data.rows.map { listOf(it.username,it.fullName,it.transactions,it.totalSales,it.averageTransaction) })
            ReportKind.CASHIERS
        }
        is PaymentSales -> {
            section("Metode pembayaran","Kode|Metode|Jumlah|Nominal",
                data.rows.map { listOf(it.method,it.label,it.count,it.amount) })
            ReportKind.PAYMENTS
        }
        is InventoryValue -> {
            with(data) {
                section("Total stok","Indikator|Nilai", listOf(listOf("Produk", totalProducts),
                    listOf("Unit",totalStockQty),listOf("Nilai modal",totalCostValue),
                    listOf("Nilai jual",totalRetailValue),listOf("Potensi laba",potentialProfit),
                    listOf("Stok menipis",lowStockCount)))
                section("Per kategori","Kategori|Produk|Unit|Nilai modal|Nilai jual",categories.orEmpty().map {
                    listOf(it.categoryName,it.productCount,it.stockQty,it.costValue,it.retailValue)
                })
            }
            ReportKind.STOCK
        }
    }
    require(kind == q.kind)
    val stock = kind == ReportKind.STOCK
    val period = if (stock) "Posisi stok saat dimuat" else q.dates.label() + " WIB"
    val suffix = if (stock) ReportDates.today() else q.dates.from + "_" + q.dates.to
    return ReportFile(kind.title,period,"POSApp_${kind.title}_$suffix",parts)
}

private fun cell(value: Any?): String = when (value) {
    null -> ""
    is BigDecimal -> value.toPlainString()
    is Number -> value.toString()
    else -> {
        val s = value.toString().replace(Regex("[\\p{Cntrl}\\p{Cf}]"), " ").trim()
        val safe = if (s.firstOrNull() in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠')) "'$s" else s
        "\"" + safe.replace("\"","\"\"") + "\""
    }
}

// Satu header untuk seluruh file. Kolom Bagian memisahkan total dan rincian.
fun ReportFile.csv(): String = buildString {
    append('\uFEFF')
    val all = sections.flatMap { it.columns }.distinct()
    fun line(values: List<Any?>) {
        append(values.joinToString(",") { cell(it) }).append("\r\n")
    }
    line(listOf("Laporan","Periode","Bagian") + all)
    for (part in sections) for (row in part.rows) {
        val map = part.columns.zip(row).toMap()
        line(listOf(title, period, part.name) + all.map { map[it] })
    }
}
