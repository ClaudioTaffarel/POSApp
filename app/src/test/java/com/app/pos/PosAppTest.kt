package com.app.pos

import com.app.pos.core.network.*
import com.app.pos.core.session.*
import com.app.pos.feature.auth.data.*
import com.app.pos.feature.home.ui.cashResult
import com.app.pos.feature.shift.data.*
import com.app.pos.feature.user.data.*
import com.app.pos.feature.system.data.*
import com.app.pos.navigation.MenuRouter
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PosAppTest {
    private val staff = """{"id":7,"username":"tester","fullName":"A","role":"CASHIER","roleLabel":"Kasir","menus":["POS","SHIFT"]}"""
    private val login = """{"success":true,"data":{"accessToken":"new","refreshToken":"second","expiresIn":900,"refreshExpiresIn":1200,"user":$staff}}"""
    private val profile = """{"success":true,"data":$staff}"""
    private val expired = """{"success":false,"errorCode":"TOKEN_EXPIRED"}"""

    private class Fake : TokenStore {
        @Volatile override var current: Session? = Session("test", 7, "old", "first", 1, 2)
        override suspend fun replaceIfCurrent(previous: Session, next: Session?): Boolean =
            synchronized(this) {
                if (current !== previous) false else { current = next; true }
            }
    }

    private fun mock(block: suspend (MockWebServer, RetrofitClient, Fake) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            val store = Fake()
            val client = RetrofitClient(server.url("/course/API/").toString(), store)
            runBlocking { block(server, client, store) }
        }
    }

    @Test fun pingAndLoginArePublic() = mock { server, client, _ ->
        server.enqueue(MockResponse().setBody("""{"success":true,"data":{"version":"1","serverTime":"now"}}"""))
        server.enqueue(MockResponse().setBody(login))
        val system = client.publicApi.create(SystemApi::class.java)
        assertEquals("1", SystemRepository(system).ping().version)
        assertEquals(7L, client.access.login(LoginRequest("tester", "fake", "unit")).required().user.id)
        for (path in listOf("ping", "auth/login")) {
            val req = server.takeRequest()
            assertEquals("/course/API/$path", req.path)
            assertNull(req.getHeader("Authorization"))
        }
    }

    @Test fun noShiftAndLogoutAllowNullData() = mock { server, client, _ ->
        repeat(2) { server.enqueue(MockResponse().setBody("""{"success":true,"data":null}""")) }
        assertNull(ShiftRepository(client.privateApi.create(ShiftApi::class.java)).current())
        assertTrue(client.privateApi.create(AuthApi::class.java).logout().checked().success)
        assertEquals("Bearer old", server.takeRequest().getHeader("Authorization"))
        assertEquals("/course/API/auth/logout", server.takeRequest().path)
    }

    @Test fun concurrentRequestsUseOneRefresh() = mock { server, client, store ->
        val waiting = CountDownLatch(2)
        val count = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.endsWith("/auth/refresh") == true) {
                    count.incrementAndGet()
                    if (request.getHeader("Authorization") != null) return MockResponse().setResponseCode(400)
                    return MockResponse().setBody(login)
                }
                if (request.getHeader("Authorization") == "Bearer new") return MockResponse().setBody(profile)
                waiting.countDown()
                waiting.await(4, TimeUnit.SECONDS)
                return MockResponse().setResponseCode(401).setBody(expired)
            }
        }
        val auth = client.privateApi.create(AuthApi::class.java)
        coroutineScope { List(2) { async { auth.me().required() } }.awaitAll() }
        assertEquals(1, count.get())
        assertEquals("second", store.current?.refresh)
        assertEquals(5, server.requestCount)
    }

    @Test fun revokedTokenStopsWithoutRefresh() = mock { server, client, store ->
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errorCode":"SESSION_REVOKED","success":false}"""))
        val res = client.privateApi.create(AuthApi::class.java).me()
        assertEquals(401, res.code())
        res.errorBody()?.close()
        assertNull(store.current)
        assertEquals(1, server.requestCount)
    }

    @Test fun noRetryLoop() = mock { server, client, store ->
        server.enqueue(MockResponse().setResponseCode(401).setBody(expired))
        server.enqueue(MockResponse().setBody(login))
        server.enqueue(MockResponse().setResponseCode(401).setBody(expired))
        client.privateApi.create(AuthApi::class.java).me().errorBody()?.close()
        assertNull(store.current)
        assertEquals(3, server.requestCount)
    }

    @Test fun logoutDuringRefreshCannotRestoreOldSession() = mock { server, client, store ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.endsWith("/auth/refresh") == true) {
                    store.current = null
                    return MockResponse().setBody(login)
                }
                return MockResponse().setResponseCode(401).setBody(expired)
            }
        }
        client.privateApi.create(AuthApi::class.java).me().errorBody()?.close()
        assertEquals(2, server.requestCount)
        assertNull(store.current)
    }

    @Test fun rolesRespectMenu() {
        val user = apiJson.fromJson(staff, StaffProfile::class.java)
        for ((role, target) in mapOf("ADMIN" to "DASHBOARD", "SUPERVISOR" to "DASHBOARD",
                "CASHIER" to "POS", "WAREHOUSE" to "STOCK")) {
            val u = user.copy(role = role, menus = listOf(target, "USER"))
            assertEquals(target, MenuRouter.menuFor(u).first())
            assertFalse("REPORT" in MenuRouter.menuFor(u))
            assertEquals(role == "ADMIN", MenuRouter.canCreate(u))
        }
        val cashier = CreateUser("tester", "A", "fake123", null, null)
        val body = apiJson.toJsonTree(cashier).asJsonObject
        assertEquals("CASHIER", body.get("role").asString)
        assertTrue(body.get("active").asBoolean)
        assertFalse(MenuRouter.canCreate(user.copy(role = "ADMIN")))
        assertEquals(listOf("ACCOUNT"), MenuRouter.menuFor(user.copy(menus = emptyList())))
    }

    @Test fun cashChange() {
        assertEquals("Uang pas", cashResult(12000, 12000))
        assertEquals("Kembalian Rp8.000", cashResult(12000, 20000))
        assertEquals("Kurang Rp2.000", cashResult(12000, 10000))
    }
}
