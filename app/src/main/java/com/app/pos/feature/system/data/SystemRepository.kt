package com.app.pos.feature.system.data

import com.app.pos.core.network.required

class SystemRepository(private val api: SystemApi) {
    suspend fun ping(): ServerInfo = api.ping().required()
}
