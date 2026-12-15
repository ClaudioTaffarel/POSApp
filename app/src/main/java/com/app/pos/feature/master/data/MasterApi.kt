package com.app.pos.feature.master.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.*

interface MasterApi {
    @GET("master")
    suspend fun master(): Response<ApiResponse<MasterInfo>>
}
