package com.app.pos

import com.app.pos.core.network.*
import com.app.pos.feature.system.data.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class PingTest {
    @Test fun serverFailureAndRetry() {
        MockWebServer().use { server ->
            server.start()
            val api = Retrofit.Builder()
                .baseUrl(server.url("/course/API/"))
                .addConverterFactory(GsonConverterFactory.create(apiJson))
                .build().create(SystemApi::class.java)
            val repo = SystemRepository(api)
            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"success":false,"message":"Sibuk"}"""))
            server.enqueue(MockResponse().setBody("""{"success":true,"data":{"version":"1","serverTime":"now"}}"""))
            runBlocking {
                val problem = runCatching { repo.ping() }.exceptionOrNull()
                assertTrue(problem is ApiError)
                assertEquals("Sibuk", problem?.message)
                assertEquals("1", repo.ping().version)
            }
        }
    }
}
