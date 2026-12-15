package com.app.pos.feature.auth.data

import com.app.pos.core.network.ApiResponse
import com.google.gson.JsonElement
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.*

// Hanya dipakai pada client publik, tanpa Authenticator.
interface PublicAuthApi {
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): Response<ApiResponse<LoginDto>>

    @POST("auth/refresh")
    fun refresh(@Body body: RefreshRequest): Call<ApiResponse<LoginDto>>
}

interface AuthApi {
    @GET("auth/me")
    suspend fun me(): Response<ApiResponse<StaffProfile>>

    @PUT("auth/change-password")
    suspend fun changePassword(@Body body: PasswordRequest): Response<ApiResponse<JsonElement>>

    @POST("auth/logout")
    suspend fun logout(): Response<ApiResponse<JsonElement>>
}
