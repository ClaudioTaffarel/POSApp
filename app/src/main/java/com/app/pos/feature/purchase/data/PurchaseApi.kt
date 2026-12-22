package com.app.pos.feature.purchase.data

import com.app.pos.core.network.ApiResponse
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface PurchaseApi {
    @GET("purchases")
    suspend fun list(
        @Query("search") search: String?, @Query("status") status: String?,
        @Query("supplierId") supplierId: Long?, @Query("dateFrom") from: String?,
        @Query("dateTo") to: String?, @Query("page") page: Int, @Query("size") size: Int = 20
    ): Response<ApiResponse<List<Purchase>>>

    @GET("purchases/{id}")
    suspend fun detail(@Path("id") id: Long): Response<ApiResponse<Purchase>>

    @POST("purchases")
    suspend fun create(@Body body: RequestBody): Response<ApiResponse<Purchase>>

    @PUT("purchases/{id}")
    suspend fun edit(@Path("id") id: Long, @Body body: RequestBody): Response<ApiResponse<Purchase>>

    @POST("purchases/{id}/receive")
    suspend fun receive(@Path("id") id: Long, @Body empty: RequestBody): Response<ApiResponse<Purchase>>

    @POST("purchases/{id}/cancel")
    suspend fun cancel(@Path("id") id: Long, @Body body: RequestBody): Response<ApiResponse<Purchase>>
}
