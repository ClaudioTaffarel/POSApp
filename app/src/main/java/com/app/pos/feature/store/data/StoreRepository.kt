package com.app.pos.feature.store.data

import com.app.pos.core.network.*

class StoreRepository(private val api: StoreApi) {
    suspend fun store(): StoreInfo =
        api.store().required()
}
