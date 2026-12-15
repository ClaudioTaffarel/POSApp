package com.app.pos.feature.shift.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.*

interface ShiftApi {
    @GET("shifts/current")
    suspend fun current(): Response<ApiResponse<ShiftInfo>>
}
