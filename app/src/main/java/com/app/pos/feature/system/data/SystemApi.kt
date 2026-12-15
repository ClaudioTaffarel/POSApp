package com.app.pos.feature.system.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.GET

interface SystemApi {
    @GET("ping")
    suspend fun ping(): Response<ApiResponse<ServerInfo>>
}
