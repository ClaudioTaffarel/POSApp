package com.app.pos.feature.user.data

data class CreatedUser(val id: Long, val username: String)

class CreateUser(
    val username: String, val fullName: String, val password: String,
    val email: String?, val phone: String?,
    val role: String = "CASHIER", val active: Boolean = true
)

data class StaffAccount(
    val id: Long, val username: String, val fullName: String, val role: String, val active: Boolean,
    val email: String? = null, val phone: String? = null, val lastLoginAt: String? = null,
    val createdAt: String? = null, val updatedAt: String? = null
) {
    fun valid() = id > 0 && username.isNotBlank() && fullName.isNotBlank() && role in staffRoles
    fun fields() = StaffEdit(fullName, email, phone, role, active)
}

val staffRoles = linkedMapOf("CASHIER" to "Kasir", "WAREHOUSE" to "Gudang",
    "SUPERVISOR" to "Supervisor", "ADMIN" to "Admin")

data class StaffFilter(val search: String = "", val role: String? = null, val active: Boolean? = null)
data class StaffPage(val rows: List<StaffAccount>, val total: Int, val next: Boolean)
class ResetStaffPassword(val newPassword: String)

data class StaffEdit(val fullName: String, val email: String?, val phone: String?,
                     val role: String, val active: Boolean) {
    fun validate() {
        require(fullName.isNotBlank() && fullName.length <= 150) { "Isi nama lengkap, maksimal 150 karakter." }
        require(role in staffRoles) { "Pilih peran." }
        require(email == null || email.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) { "Periksa email." }
    }

    fun create(username: String, password: String): CreateUser {
        validate()
        require(username.matches(Regex("[a-z0-9._]{3,50}"))) {
            "Username harus 3–50 karakter. Gunakan huruf kecil, angka, titik atau garis bawah."
        }
        validateStaffPassword(password)
        return CreateUser(username, fullName, password, email, phone, role, active)
    }
}

fun validateStaffPassword(password: String) {
    require(password.isNotBlank() && password.length in 6..64) { "Password harus 6–64 karakter." }
}
