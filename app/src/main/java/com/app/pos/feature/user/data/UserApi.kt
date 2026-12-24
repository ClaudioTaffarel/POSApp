package com.app.pos.feature.user.data

import com.app.pos.core.network.ApiResponse
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface UserApi {
    @GET("users")
    suspend fun list(@Query("search") search: String?, @Query("role") role: String?,
                     @Query("active") active: Boolean?, @Query("page") page: Int, @Query("size") size: Int = 20):
            Response<ApiResponse<List<StaffAccount>>>

    @GET("users/{id}")
    suspend fun detail(@Path("id") id: Long): Response<ApiResponse<StaffAccount>>

    @POST("users")
    suspend fun create(@Body body: RequestBody): Response<ApiResponse<StaffAccount>>

    @PUT("users/{id}")
    suspend fun update(@Path("id") id: Long, @Body body: RequestBody): Response<ApiResponse<StaffAccount>>

    @PUT("users/{id}/reset-password")
    suspend fun reset(@Path("id") id: Long, @Body body: RequestBody): Response<ApiResponse<StaffAccount>>
}
