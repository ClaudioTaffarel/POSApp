package com.app.pos.feature.directory.data

import com.app.pos.feature.auth.data.StaffProfile
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

enum class Directory(val label: String, val menu: String) {
    CUSTOMER("Pelanggan", "CUSTOMER"), SUPPLIER("Supplier", "SUPPLIER");

    fun allows(user: StaffProfile): Boolean = menu in user.menus && when (this) {
        CUSTOMER -> user.role in setOf("ADMIN", "SUPERVISOR", "CASHIER")
        SUPPLIER -> user.role in setOf("ADMIN", "SUPERVISOR", "WAREHOUSE")
    }
    fun canDelete(user: StaffProfile) = this == CUSTOMER && allows(user) &&
            user.role in setOf("ADMIN", "SUPERVISOR")
}

data class Contact(
    val id: Long, val code: String, val name: String, val phone: String?,
    val email: String?, val address: String?, val active: Boolean,
    val contactPerson: String? = null, val points: Long? = null,
    val totalSpent: BigDecimal? = null, val totalTransactions: Int? = null,
    val lastVisitAt: String? = null
)
data class ContactPage(val items: List<Contact>, val total: Int, val next: Int?)
data class PersonId(val id: Long)
data class MemberSale(
    val invoiceNo: String, val saleDate: String?, val statusLabel: String?,
    val grandTotal: BigDecimal, val customer: PersonId?, val cashier: PersonId?
)

fun directoryMoney(value: BigDecimal) =
    "Rp" + NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).format(value)

fun validMobile(phone: String) = Regex("[0-9]{8,20}").matches(phone)

// contactPerson hanya dikirim untuk supplier. Nomor telepon tetap String.
data class ContactDraft(
    val name: String = "", val phone: String = "", val email: String = "",
    val address: String = "", val active: Boolean = true, val contactPerson: String? = null
) {
    fun checkedFor(type: Directory): ContactDraft {
        val member = type == Directory.CUSTOMER
        require(name.isNotBlank()) { "Nama wajib diisi." }
        if (member) require(validMobile(phone.trim())) { "Nomor HP harus 8–20 digit." }
        require(email.isBlank() || Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(email.trim())) {
            "Periksa alamat email."
        }
        return copy(name = name.trim(), phone = phone.trim(), email = email.trim(),
            address = address.trim(), contactPerson = if (member) null else contactPerson.orEmpty().trim())
    }

    companion object {
        fun from(row: Contact) = ContactDraft(row.name, row.phone.orEmpty(), row.email.orEmpty(),
            row.address.orEmpty(), row.active, row.contactPerson)
    }
}
