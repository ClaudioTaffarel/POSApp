package com.app.pos.feature.product.ui

import com.app.pos.feature.category.data.Category
import com.app.pos.feature.product.data.ProductFilter
import com.app.pos.feature.product.data.ProductSort

internal data class ActiveFilter(val text: String, val without: ProductFilter)

internal fun ProductFilter.labels(categories: List<Category>, fallback: Pair<Long,String>?): List<ActiveFilter> =
    buildList {
        categoryId?.let { id ->
            val title = categories.firstOrNull { it.id == id }?.name
                ?: fallback?.takeIf { it.first == id }?.second ?: "Kategori #$id"
            add(ActiveFilter(title, copy(categoryId = null)))
        }
        active?.let { add(ActiveFilter(if (it) "Aktif" else "Nonaktif", copy(active = null))) }
        if (lowOnly) add(ActiveFilter("Stok menipis", copy(lowOnly = false)))
        if (sort != ProductSort.NAME) add(ActiveFilter(sort.label, copy(sort = ProductSort.NAME)))
    }

// Bila daftar kategori belum tersedia, jangan hilangkan filter saat status diubah.
internal fun ProductListState.categoryChoices(fallback: Pair<Long,String>?): List<Pair<Long,String>> {
    val rows = categories.map { it.id to it.name }
    val id = filter.categoryId ?: return rows
    if (rows.any { it.first == id }) return rows
    return rows + (fallback?.takeIf { it.first == id } ?: (id to "Kategori #$id"))
}
