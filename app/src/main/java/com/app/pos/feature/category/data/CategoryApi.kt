package com.app.pos.feature.category.data

import com.app.pos.core.network.ApiResponse
import com.google.gson.JsonElement
import retrofit2.Response
import retrofit2.http.*

interface CategoryApi {
    @GET("categories")
    suspend fun list(
        @Query("Search") search: String? = null,
        @Query("active") active: Boolean? = null
    ): Response<ApiResponse<List<Category>>>

    @GET("categories/{id}")
    suspend fun detail(@Path("id") id: Long): Response<ApiResponse<Category>>

    @POST("categories")
    suspend fun create(@Body body: CategoryRequest): Response<ApiResponse<Category>>

    @PUT("categories/{id}")
    suspend fun update(
        @Path("id") id: Long, @Body body: CategoryRequest
    ): Response<ApiResponse<Category>>

    @DELETE("categories/{id}")
    suspend fun delete(@Path("id") id: Long): Response<ApiResponse<JsonElement>>
}