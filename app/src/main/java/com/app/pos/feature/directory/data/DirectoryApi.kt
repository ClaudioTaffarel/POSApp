package com.app.pos.feature.directory.data

import com.app.pos.core.network.ApiResponse
import com.google.gson.JsonElement
import retrofit2.Response
import retrofit2.http.*

interface DirectoryApi {
    @GET("customers")
    suspend fun customers(@Query("search") search: String?, @Query("active") active: Boolean?,
                          @Query("page") page: Int, @Query("size") size: Int = 20): Response<ApiResponse<List<Contact>>>

    @GET("customers/phone/{phone}")
    suspend fun phone(@Path("phone") phone: String): Response<ApiResponse<Contact>>

    @GET("customers/{id}")
    suspend fun customer(@Path("id") id: Long): Response<ApiResponse<Contact>>

    @POST("customers")
    suspend fun addCustomer(@Body body: ContactDraft): Response<ApiResponse<Contact>>

    @PUT("customers/{id}")
    suspend fun editCustomer(@Path("id") id: Long, @Body body: ContactDraft): Response<ApiResponse<Contact>>

    @DELETE("customers/{id}")
    suspend fun deleteCustomer(@Path("id") id: Long): Response<ApiResponse<JsonElement>>

    @GET("sales")
    suspend fun sales(@Query("customerId") customerId: Long, @Query("cashierId") cashierId: Long?,
                      @Query("page") page: Int = 1, @Query("size") size: Int = 10): Response<ApiResponse<List<MemberSale>>>

    @GET("suppliers")
    suspend fun suppliers(@Query("search") search: String?, @Query("active") active: Boolean?,
                          @Query("page") page: Int, @Query("size") size: Int = 20): Response<ApiResponse<List<Contact>>>

    @GET("suppliers/{id}")
    suspend fun supplier(@Path("id") id: Long): Response<ApiResponse<Contact>>

    @POST("suppliers")
    suspend fun addSupplier(@Body body: ContactDraft): Response<ApiResponse<Contact>>

    @PUT("suppliers/{id}")
    suspend fun editSupplier(@Path("id") id: Long, @Body body: ContactDraft): Response<ApiResponse<Contact>>
}
