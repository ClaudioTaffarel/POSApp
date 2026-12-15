package com.app.pos.navigation

import com.app.pos.feature.auth.data.StaffProfile

object MenuRouter {
    val labels = mapOf(
        "DASHBOARD" to "Dashboard", "POS" to "Kasir", "SHIFT" to "Shift",
        "SALES_HISTORY" to "Riwayat", "PRODUCT" to "Produk", "CATEGORY" to "Kategori",
        "CUSTOMER" to "Pelanggan", "SUPPLIER" to "Supplier", "PURCHASE" to "Pembelian",
        "STOCK" to "Stok", "STOCK_OPNAME" to "Opname", "REPORT" to "Laporan",
        "USER" to "Kelola staf", "STORE_SETTING" to "Toko", "ACTIVITY_LOG" to "Log aktivitas",
        "MORE" to "Lainnya", "ACCOUNT" to "Akun"
    )
    fun menuFor(user: StaffProfile): List<String> {
        val tabs = when (user.role) {
            "ADMIN" -> listOf("DASHBOARD","POS","PRODUCT","REPORT","MORE")
            "SUPERVISOR" -> listOf("DASHBOARD","POS","SALES_HISTORY","REPORT","MORE")
            "CASHIER" -> listOf("POS","SALES_HISTORY","PRODUCT","CUSTOMER","ACCOUNT")
            "WAREHOUSE" -> listOf("STOCK","PURCHASE","PRODUCT","STOCK_OPNAME","ACCOUNT")
            else -> listOf("ACCOUNT")
        }
        return tabs.filter { it == "ACCOUNT" || it == "MORE" || it in user.menus }
    }
    fun canCreate(user: StaffProfile) = user.role == "ADMIN" && "USER" in user.menus
}
