package com.app.pos.feature.product.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

fun validProductCode(text: String): Boolean =
    text != ".." && text.matches(Regex("[A-Za-z0-9._-]{2,50}"))

fun productMoney(value: BigDecimal): String =
    "Rp" + NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).format(value)

fun productPrice(text: String): BigDecimal? =
    text.trim().takeIf { it.matches(Regex("[0-9]+([.,][0-9]{1,2})?")) }
        ?.replace(',', '.')?.toBigDecimalOrNull()

fun pricePreview(cost: BigDecimal, selling: BigDecimal): String {
    val margin = selling - cost
    val percent = if (selling.signum() == 0) "" else {
        val n = (margin * BigDecimal(100)).divide(selling, 2, RoundingMode.HALF_UP)
        "  (${n.stripTrailingZeros().toPlainString().replace('.', ',')}%)"
    }
    return "Margin  ${productMoney(margin)}$percent" +
            if (margin.signum() < 0) "\nHarga jual di bawah HPP." else ""
}

// Simpan isian sebagai teks sampai pengguna menekan Simpan.
data class ProductDraft(
    val sku: String = "", val barcode: String = "", val name: String = "",
    val description: String = "", val categoryId: Long? = null, val unit: String = "PCS",
    val cost: String = "", val price: String = "", val minimum: String = "0",
    val initial: String = "0", val active: Boolean = true
) {
    fun request(original: Product?, allowed: Set<Long>): ProductRequest {
        require(validProductCode(sku.trim())) { "SKU harus 2–50 karakter. Gunakan huruf, angka, titik, - atau _." }
        val code = barcode.trim()
        require(code.isEmpty() || code.matches(Regex("[a-zA-Z0-9]{4,50}"))) {
            "Barcode harus berisi 4–50 huruf atau angka."
        }
        require(name.trim().length in 1..150) { "Isi nama produk hingga 150 karakter." }
        require(description.trim().length <= 500) { "Deskripsi maksimal 500 karakter." }
        require(categoryId != null && categoryId in allowed) { "Pilih kategori aktif." }
        require(unit.isNotBlank()) { "Isi satuan produk." }
        val buy = requireNotNull(productPrice(cost)) { "Periksa HPP. Contoh 5000." }
        val sell = requireNotNull(productPrice(price)) { "Periksa harga jual. Contoh 8000." }
        val min = requireNotNull(minimum.trim().toIntOrNull()?.takeIf { it >= 0 }) {
            "Stok minimum harus bilangan bulat minimal 0."
        }
        val start = if (original != null) null else
            requireNotNull(initial.trim().toIntOrNull()?.takeIf { it >= 0 }) {
                "Stok awal harus bilangan bulat minimal 0."
            }
        return ProductRequest(sku.trim(), code.ifEmpty { null }, name.trim(),
            description.trim().ifEmpty { null }, categoryId, unit.trim(), buy, sell,
            min, start, active, original?.imageUrl)
    }

    companion object {
        fun from(p: Product) = ProductDraft(
            p.sku, p.barcode.orEmpty(), p.name, p.description.orEmpty(),
            p.category?.id, p.unit, p.costPrice?.stripTrailingZeros()?.toPlainString().orEmpty(),
            p.sellingPrice.stripTrailingZeros().toPlainString(), p.minStock.toString(),
            active = p.active
        )
    }
}
