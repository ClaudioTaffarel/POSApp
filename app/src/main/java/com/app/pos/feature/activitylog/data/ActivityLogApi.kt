package com.app.pos.feature.activitylog.data

import com.app.pos.core.network.ApiResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface ActivityLogApi {
    @GET("activity-logs")
    suspend fun list(@Query("action") action: String?, @Query("userId") userId: Long?,
                     @Query("dateFrom") from: String?, @Query("dateTo") to: String?,
                     @Query("page") page: Int, @Query("size") size: Int = 20): Response<ApiResponse<List<LogEntry>>>
}
