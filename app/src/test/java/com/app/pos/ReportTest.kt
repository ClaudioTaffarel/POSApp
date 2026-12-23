package com.app.pos

import com.app.pos.core.network.*
import com.app.pos.core.session.Session
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.report.data.*
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class ReportTest {
    private val admin = StaffProfile(1, "test", "Admin", "ADMIN", "Admin", listOf("DASHBOARD","REPORT"))
    private val day = "2026-12-11"
    private val filter = ReportRange("2026-12-01", day)
    private val dashboard = ReportQuery(ReportKind.DASHBOARD, ReportRange(day))
    private fun mock(test: suspend MockWebServer.(ReportRepository) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            val store = object : TokenStore {
                override val current = Session("session",1,"test","test",99,999)
                override suspend fun replaceIfCurrent(previous: Session, next: Session?) = false
            }
            val client = RetrofitClient(server.url("/course/API/").toString(), store).privateApi
            val repo = ReportRepository(client.create(ReportApi::class.java))
            runBlocking { withTimeout(8000) { server.test(repo) } }
        }
    }
    private fun MockWebServer.answer(data: String) {
        enqueue(MockResponse().setBody("""{"success":true,"data":$data}"""))
    }

    @Test fun roles() {
        for (kind in ReportKind.entries) {
            assertTrue(admin.allowsReport(kind))
            assertTrue(admin.copy(role = "SUPERVISOR").allowsReport(kind))
            assertFalse(admin.copy(role = "WAREHOUSE").allowsReport(kind))
            assertFalse(admin.copy(role = "CASHIER").allowsReport(kind))
            assertFalse(admin.copy(menus = emptyList()).allowsReport(kind))
        }
    }

    @Test fun menuPerScreen() {
        val limited = admin.copy(menus = listOf("DASHBOARD"))
        assertTrue(limited.allowsReport(ReportKind.DASHBOARD))
        assertFalse(limited.allowsReport(ReportKind.PAYMENTS))
        assertFalse(admin.copy(menus = listOf("REPORT")).allowsReport(ReportKind.DASHBOARD))
    }

    @Test fun forbiddenBeforeNetwork() = mock { repo ->
        for (u in listOf(admin.copy(role = "CASHIER"), admin.copy(menus = emptyList()))) {
            val e = runCatching { repo.load(u, dashboard) }.exceptionOrNull()
            assertEquals("FORBIDDEN", (e as ApiError).code)
        }
        assertEquals(0, requestCount)
    }
    @Test fun wib() {
        assertEquals("1970-01-01", ReportDates.today(Date(16*3600000L)))
        assertEquals("1970-01-02", ReportDates.today(Date(17*3600000L)))
    }
    @Test fun presets() {
        assertEquals(ReportRange(day), ReportDates.range(0,day))
        assertEquals(ReportRange("2026-12-05",day), ReportDates.range(1,day))
        assertEquals(filter, ReportDates.range(2,day))
        assertEquals(ReportRange("2025-12-01","2025-12-31"),ReportDates.range(3,"2026-01-10"))
        assertEquals(ReportRange("2024-02-01","2024-02-29"),ReportDates.range(3,"2024-03-01"))
    }
    @Test fun daysInclusive() {
        ReportRange("2024-01-01","2024-12-31").validate()
        assertTrue(runCatching { ReportRange("2024-01-01","2025-01-01").validate() }.isFailure)
    }
    @Test fun badDates() {
        for (bad in listOf(ReportRange("2026-02-29"), ReportRange("2026-1-2"),
            ReportRange(day,"2026-12-10"))) assertTrue(runCatching { bad.validate() }.isFailure)
        assertTrue(runCatching { dashboard.copy(dates = filter).validate() }.isFailure)
    }
    @Test fun dashboardQuery() = mock { repo ->
        answer("""{"date":"$day","totals":{"transactions":1,"grandTotal":24975,"netSales":22500},
            "hourlySales":[{"hour":10,"transactions":1,"grandTotal":24975}]}""")
        val result = repo.load(admin,dashboard) as DailyDashboard
        val req = takeRequest()
        assertEquals("GET", req.method)
        assertEquals("Bearer test", req.getHeader("Authorization"))
        assertEquals("/course/API/reports/dashboard?date=$day",req.path)
        assertEquals(24975,result.totals.grandTotal!!.toInt())
        assertEquals(22500,result.totals.netSales!!.toInt())
        assertEquals(10,result.hourlySales!!.single().hour)
    }
    @Test fun wrongDay() = mock { repo ->
        answer("""{"date":"2026-12-10","totals":{"grandTotal":1}}""")
        val e = runCatching { repo.load(admin,dashboard) }.exceptionOrNull()
        assertEquals("REPORT_DATA", (e as ApiError).code)
    }
    @Test fun zeroDay() = mock { repo ->
        answer("""{"dateFrom":"$day","dateTo":"$day","totals":{"grandTotal":0},
            "daily":[{"date":"$day","transactions":0,"grandTotal":0}]}""")
        val data = repo.load(admin, ReportQuery(ReportKind.SUMMARY,ReportRange(day))) as SalesSummary
        assertEquals(0, data.daily.single().transactions)
        assertEquals("/course/API/reports/sales-summary?dateFrom=$day&dateTo=$day",takeRequest().path)
    }
    @Test fun ranks() = mock { repo ->
        for (sort in ProductRank.entries) {
            answer("[]")
            val results = repo.load(admin,ReportQuery(ReportKind.PRODUCTS,filter,sort)) as ProductRanking
            assertTrue(results.rows.isEmpty())
            val url = requireNotNull(takeRequest().requestUrl)
            assertEquals("/course/API/reports/top-products",url.encodedPath)
            assertEquals(sort.field,url.queryParameter("sortBy"))
            assertEquals("10",url.queryParameter("limit"))
            assertEquals(filter.from,url.queryParameter("dateFrom"))
            assertEquals(filter.to,url.queryParameter("dateTo"))
        }
    }
    @Test fun otherReports() = mock { repo ->
        for ((kind, path) in mapOf(ReportKind.CATEGORIES to "categories", ReportKind.CASHIERS to "cashiers",
            ReportKind.PAYMENTS to "payment-methods")) {
            answer("[]")
            repo.load(admin.copy(role = "SUPERVISOR"),ReportQuery(kind,filter))
            assertEquals("/course/API/reports/$path?dateFrom=${filter.from}&dateTo=$day",takeRequest().path)
        }
    }
    @Test fun stockIsCurrent() = mock { repo ->
        answer("""{"totalStockQty":1146,"totalCostValue":6025700,"categories":[]}""")
        val data = repo.load(admin,ReportQuery(ReportKind.STOCK,filter)) as InventoryValue
        assertEquals(1146L,data.totalStockQty)
        assertEquals("/course/API/reports/stock-value",takeRequest().path)
    }
    @Test fun serverDenies() = mock { repo ->
        enqueue(MockResponse().setResponseCode(403).setBody("""{"success":false,"errorCode":"FORBIDDEN"}"""))
        val e = runCatching { repo.load(admin,dashboard) }.exceptionOrNull()
        assertEquals("FORBIDDEN",(e as ApiError).code)
    }
}
