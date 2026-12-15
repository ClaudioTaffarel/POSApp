package com.app.pos.feature.master.data

import com.app.pos.core.network.*

class MasterRepository(private val api: MasterApi) {
    suspend fun master(): MasterInfo =
        api.master().required()
}
