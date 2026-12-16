package com.app.pos.feature.category.data

import com.app.pos.core.network.checked
import com.app.pos.core.network.required

class CategoryRepository(private val api: CategoryApi) {
    suspend fun all(): List<Category> = api.list().required()
    suspend fun detail(id: Long): Category = api.detail(id).required()

    suspend fun save(id: Long?, body: CategoryRequest): Category =
        if (id == null) api.create(body).required() else api.update(id, body).required()

    suspend fun delete(id: Long) {
        api.delete(id).checked()
    }
}