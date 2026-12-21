package com.app.pos.feature.product.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.*
import com.google.gson.JsonElement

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

    @GET("products/{id}")
    suspend fun detail(@Path("id") id: Long):
            Response<ApiResponse<Product>>

    @GET("products/code/{code}")
    suspend fun byCode(@Path("code") code: String):
            Response<ApiResponse<Product>>

    @POST("products")
    suspend fun create(@Body body: ProductRequest):
            Response<ApiResponse<Product>>

    @PUT("products/{id}")
    suspend fun update(@Path("id") id: Long,
                       @Body body: ProductRequest):
            Response<ApiResponse<Product>>

    @DELETE("products/{id}")
    suspend fun delete(@Path("id") id: Long):
            Response<ApiResponse<JsonElement>>

}
