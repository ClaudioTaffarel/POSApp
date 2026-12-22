package com.app.pos.feature.sales.data

import com.app.pos.core.network.ApiResponse
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface SaleApi {
    @POST("sales/calculate")
    suspend fun calculate(@Body body: SaleDraft): Response<ApiResponse<SalePreview>>

    @POST("sales")
    suspend fun create(@Body body: RequestBody): Response<ApiResponse<Invoice>>

    @GET("sales")
    suspend fun history(
        @Query("search") search: String?, @Query("status") status: String?,
        @Query("cashierId") cashier: Long?, @Query("shiftId") shift: Long?,
        @Query("page") page: Int, @Query("size") size: Int = 20
    ): Response<ApiResponse<List<Invoice>>>

    @GET("sales/{id}")
    suspend fun detail(@Path("id") id: Long): Response<ApiResponse<Invoice>>

    @GET("sales/invoice/{invoiceNo}")
    suspend fun byInvoice(@Path("invoiceNo") code: String): Response<ApiResponse<Invoice>>

    @GET("sales/{id}/receipt")
    suspend fun receipt(@Path("id") id: Long): Response<ApiResponse<Receipt>>

    @POST("sales/{id}/void")
    suspend fun voidSale(@Path("id") id: Long, @Body body: RequestBody): Response<ApiResponse<Invoice>>
}
