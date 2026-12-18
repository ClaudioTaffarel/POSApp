package com.app.pos.feature.sales.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface SaleApi {
    @POST("sales/calculate")
    suspend fun calculate(@Body body: SaleDraft): Response<ApiResponse<SalePreview>>
}
