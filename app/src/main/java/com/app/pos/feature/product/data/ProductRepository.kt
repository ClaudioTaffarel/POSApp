package com.app.pos.feature.product.data

import com.app.pos.core.network.ApiError
import com.app.pos.core.network.checked
import com.app.pos.core.network.required
import com.app.pos.feature.auth.data.StaffProfile

class ProductRepository(private val api: ProductApi) {
    suspend fun load(
        user: StaffProfile,
        query: String,
        filter: ProductFilter,
        page: Int
    ): ProductPage {
        if (!user.canBrowseProducts()) throw ApiError("FORBIDDEN", "Akses produk ditolak.")
        require(page > 0)
        val result = api.list(
            search = query.trim().ifEmpty { null },
            categoryId = filter.categoryId,
            active = filter.active,
            lowStock = if (filter.lowOnly) true else null,
            sortBy = filter.sort.key,
            sortDir = filter.sort.direction,
            page = page,
            size = 20
        ).checked()

        val rows = result.data ?: throw ApiError("EMPTY", "Data produk tidak tersedia.")
        val meta = result.meta ?: throw ApiError("META", "Informasi halaman tidak tersedia.")
        if (meta.page != page || meta.size <= 0 || meta.totalItems < 0 ||
            (meta.hasNext && (rows.isEmpty() || meta.page >= meta.totalPages))) {
            throw ApiError("PAGE", "Urutan halaman tidak sesuai. Muat ulang daftar.")
        }
        return ProductPage(
            items = rows.map { it.forRole(user.role) },
            total = meta.totalItems,
            next = if (meta.hasNext) meta.page + 1 else null
        )
    }
    private fun checkAccess(user: StaffProfile, write: Boolean = false) {
        if (!user.canBrowseProducts() || (write && !user.canEditProducts())) {
            throw ApiError("FORBIDDEN", "Akses produk ditolak.")
        }
    }

    suspend fun detail(user: StaffProfile, id: Long): Product {
        checkAccess(user)
        require(id > 0)
        return api.detail(id).required().forRole(user.role)
    }

    suspend fun byCode(user: StaffProfile, code: String): Product {
        checkAccess(user)
        val key = code.trim()
        require(validProductCode(key))
        return api.byCode(key).required().forRole(user.role)
    }

    suspend fun save(user: StaffProfile, id: Long?, request: ProductRequest): Product {
        checkAccess(user, write = true)
        if (id == null) return api.create(request).required()
        require(id > 0)
        // PUT tidak boleh mengubah jumlah stok.
        return api.update(id, request.copy(initialStock = null)).required()
    }

    suspend fun delete(user: StaffProfile, id: Long) {
        checkAccess(user, write = true)
        require(id > 0)
        val response = api.delete(id)
        if (response.code() != 204) response.checked()
    }
}
