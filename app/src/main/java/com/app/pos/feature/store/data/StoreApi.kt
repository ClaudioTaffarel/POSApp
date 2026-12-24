package com.app.pos.feature.store.data

import com.app.pos.core.network.ApiResponse
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface StoreApi {
    @GET("store")
    suspend fun store(): Response<ApiResponse<StoreInfo>>

    @PUT("store")
    suspend fun update(@Body body: RequestBody): Response<ApiResponse<StoreInfo>>
}
