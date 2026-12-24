package com.app.pos.feature.store.data

import com.app.pos.feature.auth.data.StaffProfile
import java.math.BigDecimal

fun StaffProfile.canEditStore() = role == "ADMIN" && "STORE_SETTING" in menus

data class StoreInfo(
    val storeName: String, val currency: String? = null,
    val phone: String? = null, val taxPercent: Double? = null,
    val cashierMaxDiscountPercent: Double? = null,
    val address: String? = null, val email: String? = null, val pointAmount: Long? = null,
    val receiptFooter: String? = null, val updatedAt: String? = null, val updatedBy: String? = null
) {
    fun form() = StoreForm(storeName, address.orEmpty(), phone.orEmpty(), email.orEmpty(),
        taxPercent?.toBigDecimal()?.plain().orEmpty(),
        cashierMaxDiscountPercent?.toBigDecimal()?.plain().orEmpty(),
        pointAmount?.toString().orEmpty(), receiptFooter.orEmpty())
}

private fun BigDecimal.plain() = stripTrailingZeros().toPlainString()

private fun percentage(raw: String, field: String): BigDecimal {
    val text = raw.trim().replace(',', '.')
    val message = "$field harus berupa angka 0–100."
    require(text.matches(Regex("[0-9]+([.][0-9]+)?"))) { message }
    val number = text.toBigDecimal()
    require(number <= BigDecimal("100")) { message }
    return number.plain().toBigDecimal()
}

// Hanya delapan kolom ini yang boleh dikirim ke PUT /store.
data class StoreUpdate(
    val storeName: String, val address: String?, val phone: String?, val email: String?,
    val taxPercent: BigDecimal, val cashierMaxDiscountPercent: BigDecimal,
    val pointAmount: Long, val receiptFooter: String?
)

data class StoreForm(
    val name: String, val address: String, val phone: String, val email: String,
    val tax: String, val discount: String, val points: String, val footer: String
) {
    fun request(): StoreUpdate {
        require(name.isNotBlank()) { "Nama toko wajib diisi." }
        val mail = email.trim()
        require(mail.isEmpty() || mail.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) { "Periksa email toko." }
        val amount = points.trim().toLongOrNull()
        require(amount != null && amount >= 0) { "Isi kelipatan poin dengan rupiah bulat, minimal 0." }
        return StoreUpdate(name.trim(), address.trim().ifEmpty { null }, phone.trim().ifEmpty { null },
            mail.ifEmpty { null }, percentage(tax, "Pajak"), percentage(discount, "Batas diskon"),
            amount, footer.trim().ifEmpty { null })
    }
    fun differences(old: StoreForm): List<String> {
        val before = old.request()
        val after = request()
        val changes = mutableListOf<String>()
        fun add(label: String, a: Any?, b: Any?) {
            if (a != b) changes += "$label\n${a ?: "—"} → ${b ?: "—"}"
        }
        add("Nama toko", before.storeName, after.storeName)
        add("Alamat", before.address, after.address)
        add("Telepon", before.phone, after.phone)
        add("Email", before.email, after.email)
        add("Pajak (%)", before.taxPercent, after.taxPercent)
        add("Batas diskon (%)", before.cashierMaxDiscountPercent, after.cashierMaxDiscountPercent)
        add("Rupiah per poin", before.pointAmount, after.pointAmount)
        add("Teks struk", before.receiptFooter, after.receiptFooter)
        return changes
    }
}
