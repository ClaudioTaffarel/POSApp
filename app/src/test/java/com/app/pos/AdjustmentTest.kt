package com.app.pos

import com.app.pos.core.network.*
import com.app.pos.core.session.*
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.stock.data.*
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class AdjustmentTest {
    private val user = StaffProfile(5, "demo", "Staf", "WAREHOUSE", "Gudang",
        listOf("PRODUCT", "STOCK", "STOCK_OPNAME"))
    private val entry = CountEntry(21, "K-21", "Keripik", "PCS", 17, 15, "Kemasan rusak")
    private val draft = CountDraft(listOf(entry), " Rak A ")
    private val ok = """{"success":true,"data":{"id":1,"adjustmentNo":"ADJ-01",
        "itemCount":1,"totalDifference":-2,"createdAt":"2026-12-11T10:00:00",
        "items":[{"productId":21,"productName":"Keripik","systemQty":17,
        "actualQty":15,"difference":-2,"reason":"Kemasan rusak"}]}}"""

    private fun reply() = MockResponse().setResponseCode(201).setBody(ok)
    private fun mock(test: suspend MockWebServer.(StockRepository) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            val store = object : TokenStore {
                override val current = Session("demo", 5, "test", "test", 99, 999)
                override suspend fun replaceIfCurrent(previous: Session, next: Session?) = false
            }
            val retrofit = RetrofitClient(server.url("/course/API/").toString(), store).privateApi
            runBlocking { withTimeout(10000) {
                server.test(StockRepository(retrofit.create(StockApi::class.java)))
            } }
        }
    }
    private suspend fun rejected(code: String, action: suspend () -> Unit) {
        try { action(); fail("Seharusnya ditolak") } catch (e: ApiError) { assertEquals(code, e.code) }
    }
    private fun bad(d: CountDraft) {
        assertTrue(runCatching { d.request() }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun roles() = mock { repo ->
        for (role in listOf("ADMIN","SUPERVISOR","WAREHOUSE"))
            assertTrue(user.copy(role = role).canMakeCount())
        for (u in listOf(user.copy(role = "CASHIER"), user.copy(menus = listOf("PRODUCT")),
            user.copy(menus = listOf("STOCK_OPNAME"))))
            rejected("FORBIDDEN") { repo.saveCount(u,draft) { true } }
        assertEquals(0, requestCount)
    }
    @Test fun difference() {
        assertEquals(-2, entry.delta)
        assertEquals(3, entry.copy(actualQty = 20).delta)
        assertEquals(-2L, draft.difference)
        assertEquals(1, draft.changed)
    }
    @Test fun physicalZero() {
        assertEquals(0, draft.put(entry.copy(actualQty = 0)).request().items.single().actualQty)
    }
    @Test fun noDifference() {
        val d = draft.put(entry.copy(actualQty = 17, reason = " "))
        assertEquals(0, d.changed)
        assertNull(d.request().items.single().reason)
    }
    @Test fun badInput() {
        bad(CountDraft())
        bad(CountDraft(listOf(entry.copy(actualQty = -1))))
        bad(CountDraft(listOf(entry.copy(reason = "  "))))
        bad(CountDraft(listOf(entry.copy(productId = 0))))
    }
    @Test fun duplicateUpdates() {
        bad(CountDraft(listOf(entry,entry)))
        val d = draft.put(entry.copy(actualQty = 16))
        assertEquals(16, d.rows.single().actualQty)
    }
    @Test fun maximum() {
        val d = CountDraft((1L..500L).map { entry.copy(productId = it) })
        assertEquals(500, d.request().items.size)
        assertEquals(500, d.put(entry.copy(actualQty = 5)).rows.size)
        assertTrue(runCatching { d.put(entry.copy(productId = 501)) }.isFailure)
        bad(CountDraft(d.rows + entry.copy(productId = 501)))
    }
    @Test fun sendsPhysicalNumber() = mock { repo ->
        enqueue(reply())
        assertEquals("ADJ-01", repo.saveCount(user,draft) { true }.adjustmentNo)
        val request = takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/course/API/stock/adjustments", request.path)
        val data = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals("Rak A",data["note"].asString)
        val row = data.getAsJsonArray("items")[0].asJsonObject
        assertEquals(setOf("productId","actualQty","reason"),row.keySet())
        assertEquals(15,row["actualQty"].asInt)
        assertEquals(21L,row["productId"].asLong)
    }
    @Test fun staleSession() = mock { repo ->
        rejected("SESSION") { repo.saveCount(user,draft) { false } }
        assertEquals(0,requestCount)
    }
    @Test fun busy() = mock { repo ->
        enqueue(reply().setBodyDelay(250, TimeUnit.MILLISECONDS))
        coroutineScope {
            val first = async(start = CoroutineStart.UNDISPATCHED) { repo.saveCount(user,draft) { true } }
            rejected("BUSY") { repo.saveCount(user,draft) { true } }
            first.await()
        }
        assertEquals(1,requestCount)
    }
    @Test fun rejectedByServer() = mock { repo ->
        enqueue(MockResponse().setResponseCode(422).setBody(
            """{"success":false,"errorCode":"INVALID","message":"Cek data"}"""))
        rejected("INVALID") { repo.saveCount(user,draft) { true } }
        assertEquals(15,draft.rows.single().actualQty)
    }
    @Test fun lostReply() = mock { repo ->
        enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        rejected("COUNT_UNKNOWN") { repo.saveCount(user,draft) { true } }
        assertEquals(1,requestCount)
    }
    @Test fun unexpectedSuccess() = mock { repo ->
        enqueue(MockResponse().setResponseCode(201).setBody(ok.replace("ADJ-01","")))
        rejected("COUNT_UNKNOWN") { repo.saveCount(user,draft) { true } }
        assertEquals(1,requestCount)
    }
    @Test fun serverUnavailable() = mock { repo ->
        enqueue(MockResponse().setResponseCode(503))
        rejected("COUNT_UNKNOWN") { repo.saveCount(user,draft) { true } }
        assertEquals(1,requestCount)
    }
}
