package com.app.pos.feature.stock.data

import com.app.pos.core.network.ApiResponse
import com.app.pos.feature.product.data.Product
import retrofit2.Response
import retrofit2.http.*

interface StockApi {
    @POST("stock/adjustments")
    suspend fun createCount(@Body body: okhttp3.RequestBody): Response<ApiResponse<StockCount>>

    @GET("stock/low")
    suspend fun low(): Response<ApiResponse<List<Product>>>

    @GET("stock/movements")
    suspend fun movements(
        @Query("productId") product: Long, @Query("type") type: String?,
        @Query("referenceNo") reference: String?, @Query("dateFrom") from: String?,
        @Query("dateTo") to: String?, @Query("page") page: Int, @Query("size") size: Int = 50
    ): Response<ApiResponse<List<Movement>>>

    @GET("stock/adjustments")
    suspend fun counts(@Query("dateFrom") from: String?, @Query("dateTo") to: String?,
                       @Query("page") page: Int, @Query("size") size: Int = 20): Response<ApiResponse<List<StockCount>>>

    @GET("stock/adjustments/{id}")
    suspend fun count(@Path("id") id: Long): Response<ApiResponse<StockCount>>
}
