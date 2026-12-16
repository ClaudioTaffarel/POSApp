package com.app.pos.feature.product.data

import com.app.pos.core.network.ApiError
import com.app.pos.core.network.checked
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
            next = if (meta.hasNext) meta.page +1 else null
        )
    }
}