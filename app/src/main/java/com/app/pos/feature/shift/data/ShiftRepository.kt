package com.app.pos.feature.shift.data

import com.app.pos.core.network.*

class ShiftRepository(private val api: ShiftApi) {
    suspend fun current(): ShiftInfo? =
        api.current().checked().data
}
