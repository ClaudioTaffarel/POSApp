package com.app.pos.feature.report.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface ReportApi {
    @GET("reports/dashboard")
    suspend fun dashboard(@Query("date") date: String): Response<ApiResponse<DailyDashboard>>

    @GET("reports/sales-summary")
    suspend fun summary(@Query("dateFrom") from: String, @Query("dateTo") to: String):
            Response<ApiResponse<SalesSummary>>

    @GET("reports/top-products")
    suspend fun products(@Query("dateFrom") from: String, @Query("dateTo") to: String,
                         @Query("sortBy") sort: String, @Query("limit") limit: Int = 10):
            Response<ApiResponse<List<ReportProduct>>>

    @GET("reports/categories")
    suspend fun categories(@Query("dateFrom") from: String, @Query("dateTo") to: String):
            Response<ApiResponse<List<ReportCategory>>>

    @GET("reports/cashiers")
    suspend fun cashiers(@Query("dateFrom") from: String, @Query("dateTo") to: String):
            Response<ApiResponse<List<ReportCashier>>>

    @GET("reports/payment-methods")
    suspend fun payments(@Query("dateFrom") from: String, @Query("dateTo") to: String):
            Response<ApiResponse<List<ReportPayment>>>

    @GET("reports/stock-value")
    suspend fun inventory(): Response<ApiResponse<InventoryValue>>
}
