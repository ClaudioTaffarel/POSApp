package com.app.pos.feature.user.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.*

interface UserApi {
    @POST("users")
    suspend fun create(@Body body: CreateUser): Response<ApiResponse<CreatedUser>>
}
