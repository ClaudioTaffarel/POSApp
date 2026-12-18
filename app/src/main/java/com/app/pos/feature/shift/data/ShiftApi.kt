package com.app.pos.feature.shift.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.*

interface ShiftApi {
    @GET("shifts/current")
    suspend fun current(): Response<ApiResponse<ShiftInfo>>

    @POST("shifts/open")
    suspend fun open(@Body body: OpenCash): Response<ApiResponse<ShiftInfo>>

    @GET("shifts/{id}")
    suspend fun detail(@Path("id") id: Long): Response<ApiResponse<ShiftInfo>>

    @POST("shifts/{id}/close")
    suspend fun close(@Path("id") id: Long, @Body body: CloseCash): Response<ApiResponse<ShiftInfo>>
}
