package com.app.pos

import com.app.pos.core.network.ApiError
import com.app.pos.core.network.RetrofitClient
import com.app.pos.core.session.Session
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import com.google.gson.JsonParser

class ProductDetailTest {
    private val cashier = StaffProfile(4, "demo", "Dio", "CASHIER", "Kasir", listOf("PRODUCT"))
    private val admin = cashier.copy(role = "ADMIN")
    private val item = """{"id":7,"name":"Mi","sku":"A-7","category":{"id":5,"name":"Makanan"},
        "unit":"PCS","stock":2,"minStock":4,"lowStock":true,"active":true,
        "sellingPrice":3500,"costPrice":2000,"margin":1500,"marginPercent":75}"""

    private fun mock(test: suspend (MockWebServer, ProductRepository) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            val store = object : TokenStore {
                override val current = Session("mock", 4, "demo", "mock", 99, 999)
                override suspend fun replaceIfCurrent(previous: Session, next: Session?) = false
            }
            val client = RetrofitClient(server.url("/course/API/").toString(), store)
            val repo = ProductRepository(client.privateApi.create(ProductApi::class.java))
            runBlocking { test(server, repo) }
        }
    }

    private val draft = ProductDraft("A-7", "001234", "Mi", categoryId = 5,
        cost = "5000", price = "8000", minimum = "2", initial = "10")
    private fun success() = MockResponse().setBody("""{"success":true,"data":$item}""")

    @Test fun detailCashier() = mock { server, repo ->
        server.enqueue(success())
        val p = repo.detail(cashier, 7)
        assertNull(p.costPrice)
        assertNull(p.margin)
        assertNull(p.marginPercent)
        assertEquals("/course/API/products/7", server.takeRequest().path)
    }

    @Test fun barcodeKeepsZero() = mock { server, repo ->
        server.enqueue(success())
        repo.byCode(admin, " 001234 ")
        assertEquals("/course/API/products/code/001234", server.takeRequest().path)
    }

    @Test fun createHasStock() = mock { server, repo ->
        server.enqueue(success().setResponseCode(201))
        val body = draft.request(null, setOf(5L))
        repo.save(admin, null, body)
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/course/API/products", r.path)
        val sent = JsonParser.parseString(r.body.readUtf8()).asJsonObject
        assertEquals(10, sent["initialStock"].asInt)
        assertEquals("001234", sent["barcode"].asString)
        assertEquals(5, sent["categoryId"].asInt)
    }

    @Test fun editCannotChangeStock() = mock { server, repo ->
        server.enqueue(success())
        val body = draft.request(null, setOf(5L)).copy(active = false)
        repo.save(admin.copy(role = "SUPERVISOR"), 7, body)
        val r = server.takeRequest()
        assertEquals("PUT", r.method)
        assertEquals("/course/API/products/7", r.path)
        val sent = JsonParser.parseString(r.body.readUtf8()).asJsonObject
        assertFalse(sent.has("initialStock"))
        assertFalse(sent.has("stock"))
        assertFalse(sent["active"].asBoolean)
    }

    @Test fun rejectBeforeSending() = mock { server, repo ->
        for (person in listOf(cashier, cashier.copy(role = "WAREHOUSE"), admin.copy(menus = emptyList()))) {
            val body = draft.request(null, setOf(5L))
            assertTrue(runCatching { repo.save(person, null, body) }.exceptionOrNull() is ApiError)
            assertTrue(runCatching { repo.save(person, 7, body) }.exceptionOrNull() is ApiError)
            assertTrue(runCatching { repo.delete(person, 7) }.exceptionOrNull() is ApiError)
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun invalidForm() {
        for (bad in listOf(draft.copy(sku = "X"), draft.copy(sku = "aa/b"),
            draft.copy(name = " "), draft.copy(categoryId = 77L), draft.copy(barcode = "123"),
            draft.copy(cost = "-1"), draft.copy(price = "8.000"), draft.copy(minimum = "-1"),
            draft.copy(initial = "1.5"), draft.copy(description = "a".repeat(501)))) {
            assertTrue(runCatching { bad.request(null, setOf(5L)) }.isFailure)
        }
    }

    @Test fun marginUsesSellingPrice() {
        val preview = pricePreview(5000.toBigDecimal(), 8000.toBigDecimal())
        assertTrue(preview.contains("37,5%"))
        assertTrue(pricePreview(5000.toBigDecimal(), 0.toBigDecimal()).contains("di bawah"))
        assertFalse(pricePreview(0.toBigDecimal(), 0.toBigDecimal()).contains("%"))
    }

    @Test fun conflictNeverDeletesTwice() = mock { server, repo ->
        server.enqueue(MockResponse().setResponseCode(409).setBody(
            """{"success":false,"errorCode":"DATA_IN_USE","message":"Terpakai"}"""))
        val error = runCatching { repo.delete(admin, 7) }.exceptionOrNull()
        assertEquals("DATA_IN_USE", (error as ApiError).code)
        assertEquals("DELETE", server.takeRequest().method)
        assertEquals(1, server.requestCount)
    }

    @Test fun successfulDeleteWithNoData() = mock { server, repo ->
        server.enqueue(MockResponse().setBody("""{"success":true,"data":null}"""))
        repo.delete(admin, 7)
        assertEquals("/course/API/products/7", server.takeRequest().path)
    }

    @Test fun duplicateIsNotRetried() = mock { server, repo ->
        server.enqueue(MockResponse().setResponseCode(409).setBody(
            """{"success":false,"errorCode":"DUPLICATE_DATA","message":"SKU dipakai"}"""))
        val e = runCatching { repo.save(admin, null, draft.request(null, setOf(5L))) }.exceptionOrNull()
        assertEquals("DUPLICATE_DATA", (e as ApiError).code)
        assertEquals(1, server.requestCount)
    }

    @Test fun notFound() = mock { server, repo ->
        server.enqueue(MockResponse().setResponseCode(404).setBody(
            """{"success":false,"errorCode":"NOT_FOUND","message":"Tidak ada"}"""))
        val e = runCatching { repo.detail(admin, 999999999) }.exceptionOrNull()
        assertEquals("NOT_FOUND", (e as ApiError).code)
    }
}
