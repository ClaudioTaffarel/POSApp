package com.app.pos.feature.store.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.*

interface StoreApi {
    @GET("store")
    suspend fun store(): Response<ApiResponse<StoreInfo>>
}
