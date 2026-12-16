package com.app.pos.feature.product.data

import com.app.pos.feature.auth.data.StaffProfile
import java.math.BigDecimal

data class ProductCategory(val id: Long, val name: String)

data class Product(
    val id: Long,
    val name: String,
    val sku: String,
    val barcode: String?,
    val category: ProductCategory?,
    val unit: String,
    val sellingPrice: BigDecimal,
    val stock: Int,
    val minStock: Int,
    val lowStock: Boolean,
    val active: Boolean,
    val costPrice: BigDecimal?,
    val margin: BigDecimal?,
    val marginPercent: BigDecimal?
)

enum class ProductSort(val label: String, val key: String, val direction: String) {
    NAME("Nama A–Z", "name", "asc"),
    NAME_DESC("Nama Z–A", "name", "desc"),
    SKU("SKU A–Z", "sku", "asc"),
    SKU_DESC("SKU Z–A", "sku", "desc"),
    STOCK("Stok terendah", "stock", "asc"),
    STOCK_DESC("Stok tertinggi", "stock", "desc"),
    PRICE("Harga terendah", "sellingPrice", "asc"),
    PRICE_DESC("Harga tertinggi", "sellingPrice", "desc"),
    NEWEST("Terbaru", "createdAt", "desc"),
    UPDATED("Terakhir diubah", "updatedAt", "desc")
}

data class ProductFilter(
    val categoryId: Long? = null,
    val active: Boolean? = null,
    val lowOnly: Boolean = false,
    val sort: ProductSort = ProductSort.NAME
)

data class ProductPage(val items: List<Product>, val total: Int, val next: Int?)

fun StaffProfile.canBrowseProducts(): Boolean =
    "PRODUCT" in menus && role in setOf("ADMIN", "SUPERVISOR", "CASHIER", "WAREHOUSE")

fun Product.forRole(role: String): Product =
    if (role in setOf("ADMIN", "SUPERVISOR", "WAREHOUSE")) this
else copy(costPrice = null, margin = null, marginPercent = null)