package com.app.pos.feature.category.data

import com.app.pos.feature.auth.data.StaffProfile

// Bentuk data yang diterima dari GET, POST dan PUT.
data class Category(
    val id: Long,
    val name: String,
    val description: String? = null,
    val active: Boolean,
    val productCount: Int
)

// Hanya tiga field ini yang dikirim ke server.
data class CategoryRequest(val name: String, val description: String, val active: Boolean)

fun StaffProfile.canManageCategories(): Boolean =
    (role == "ADMIN" || role == "SUPERVISOR") && "CATEGORY" in menus

fun List<Category>.matching(query: String, active: Boolean?): List<Category> =
    filter { (active == null || it.active == active) && it.name.contains(query.trim(), ignoreCase = true) }

fun categoryNameError(input: String, id: Long?, rows: List<Category>): String? {
    val name = input.trim()
    return when {
        name.isEmpty() -> "Isi nama kategori."
        name.length > 100 -> "Maksimal 100 karakter."
        rows.any { it.id != id && it.name.trim().equals(name, ignoreCase = true) } ->
            "Nama kategori sudah dipakai."
        else -> null
    }
}