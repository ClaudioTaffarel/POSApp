package com.app.pos.feature.product.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface ProductApi {
    @GET("products")
    suspend fun list(
        @Query("search") search: String?,
        @Query("categoryId") categoryId: Long?,
        @Query("active") active: Boolean?,
        @Query("lowStock") lowStock: Boolean?,
        @Query("sortBy") sortBy: String,
        @Query("sortDir") sortDir: String,
        @Query("page") page: Int,
        @Query("size") size: Int
    ): Response<ApiResponse<List<Product>>>
}