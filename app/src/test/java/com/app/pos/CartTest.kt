package com.app.pos

import com.app.pos.core.network.*
import com.app.pos.core.session.*
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.product.data.Product
import com.app.pos.feature.pos.ui.*
import com.app.pos.feature.sales.data.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class CartTest {
    private val p = Product(21, "Keripik", "K-21", null, null, "PCS", 8000.toBigDecimal(),
        3, 1, false, true, null, null, null)
    private val user = StaffProfile(3, "demo", "Dio", "CASHIER", "Kasir", listOf("POS", "SHIFT"))
    private val draft = SaleDraft(4, listOf(SaleItem(21, 3, 500)), 0, listOf(Tender("CASH",50000)), null)
    private val sample = """{"success":true,"data":{"customer":{"id":4},
        "items":[{"productId":21,"qty":3,"unitPrice":8000,"discount":500,"subtotal":22500}],
        "totalQty":3,"subtotal":24000,"totalDiscount":1500,"taxPercent":11,"taxAmount":2475,
        "grandTotal":24975,"totalPaid":50000,"changeAmount":25025,"remainingAmount":0,"pointsEarned":2}}"""

    private fun mock(block: suspend MockWebServer.(SaleRepository) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            val store = object : TokenStore {
                override val current = Session("mock", 3, "demo", "mock", 99, 999)
                override suspend fun replaceIfCurrent(previous: Session, next: Session?) = false
            }
            val api = RetrofitClient(server.url("/course/API/").toString(), store).privateApi
            runBlocking { server.block(SaleRepository(api.create(SaleApi::class.java))) }
        }
    }

    @Test fun sameProductInOneLine() {
        val cart = Basket().add(p).add(p).add(p)
        assertEquals(3, cart.rows.single().qty)
        assertTrue(runCatching { cart.add(p) }.isFailure)
    }
    @Test fun noInactiveOrEmptyStock() {
        assertTrue(runCatching { Basket().add(p.copy(stock = 0)) }.isFailure)
        assertTrue(runCatching { Basket().add(p.copy(active = false)) }.isFailure)
    }
    @Test fun zeroRemovesLineAndResetsDiscount() {
        val cart = Basket(discount = 500).add(p).set(p, 0, 0)
        assertEquals(Basket(), cart)
    }
    @Test fun unitDiscountUnchangedWhenAdding() {
        val cart = Basket().set(p,2,500).add(p)
        assertEquals(SaleItem(21,3,500), cart.request(emptyList()).items.single())
        assertNull(cart.request(emptyList()).payments)
    }
    @Test fun rejectExcessDiscount() {
        assertTrue(runCatching { Basket().set(p, 1, 8001) }.isFailure)
        val cart = Basket(discount = 7501).set(p,1,500)
        assertTrue(runCatching { cart.request(emptyList()) }.isFailure)
    }
    @Test fun roundedCash() {
        assertEquals(25000L, roundCash(24975,5000))
        assertEquals(50000L, roundCash(50000,50000))
        assertEquals(100000L, roundCash(24975,100000))
    }
    @Test fun cashCanCoverChange() {
        validatePayments(listOf(Tender("QRIS",20000,"Q1"),Tender("CASH",20000)),30525)
    }
    @Test fun rejectExcessNonCash() {
        val methods = listOf(Tender("QRIS",20000,"Q1"), Tender("DEBIT_CARD",10000,"D1"))
        assertTrue(runCatching { validatePayments(methods,24975) }.isFailure)
    }
    @Test fun rejectSixthOrEmptyPayment() {
        assertTrue(runCatching { validatePayments(List(6) { Tender("CASH",10) },60) }.isFailure)
        assertTrue(runCatching { validatePayments(listOf(Tender("CASH",0)),60) }.isFailure)
    }
    @Test fun onlyCalculates() = mock { repo ->
        enqueue(MockResponse().setBody(sample))
        val quote = repo.calculate(user,draft)
        assertEquals(24975L, quote.grandTotal)
        assertEquals(25025L, quote.changeAmount)
        assertEquals(2,quote.pointsEarned)
        val req = takeRequest()
        assertEquals("POST",req.method)
        assertEquals("/course/API/sales/calculate",req.path)
        assertEquals(draft, apiJson.fromJson(req.body.readUtf8(),SaleDraft::class.java))
        assertEquals(1,requestCount)
    }
    @Test fun cashierMustHaveShiftMenu() = mock { repo ->
        assertTrue(runCatching { repo.calculate(user.copy(menus = listOf("POS")),draft) }.isFailure)
        assertEquals(0,requestCount)
    }
    @Test fun rejectWrongMemberOrQuantity() = mock { repo ->
        for (bad in listOf(draft.copy(customerId = null),draft.copy(items = listOf(SaleItem(21,2,500))))) {
            enqueue(MockResponse().setBody(sample))
            assertTrue(runCatching { repo.calculate(user,bad) }.isFailure)
        }
    }
    @Test fun serverRejectionDoesNotCreateSale() = mock { repo ->
        for (code in listOf("INSUFFICIENT_STOCK","DISCOUNT_LIMIT_EXCEEDED","INVALID_PAYMENT")) {
            enqueue(MockResponse().setResponseCode(422).setBody(
                """{"success":false,"message":"Uji","errorCode":"$code"}"""))
            val ex = runCatching { repo.calculate(user,draft) }.exceptionOrNull()
            assertEquals(code,(ex as ApiError).code)
            assertEquals("/course/API/sales/calculate",takeRequest().path)
        }
        assertEquals(3,requestCount)
    }
}
