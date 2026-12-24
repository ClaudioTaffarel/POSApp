package com.app.pos.core.di

import android.content.Context
import com.app.pos.feature.activitylog.data.ActivityLogApi
import com.app.pos.feature.activitylog.data.ActivityLogRepository
import com.app.pos.feature.report.data.ReportApi
import com.app.pos.feature.report.data.ReportRepository
import com.app.pos.feature.stock.data.StockApi
import com.app.pos.feature.stock.data.StockRepository
import com.app.pos.feature.purchase.data.*
import com.app.pos.feature.sales.data.LocalSaleJournal
import com.app.pos.feature.sales.data.SaleApi
import com.app.pos.feature.sales.data.SaleRepository
import com.app.pos.feature.directory.data.DirectoryApi
import com.app.pos.feature.directory.data.DirectoryRepository
import com.app.pos.feature.product.data.ProductApi
import com.app.pos.feature.product.data.ProductRepository
import com.app.pos.BuildConfig
import com.app.pos.feature.category.data.CategoryApi
import com.app.pos.feature.category.data.CategoryRepository
import com.app.pos.core.network.RetrofitClient
import com.app.pos.core.session.SessionCipher
import com.app.pos.core.session.SessionStore
import com.app.pos.feature.auth.data.*
import com.app.pos.feature.master.data.*
import com.app.pos.feature.shift.data.*
import com.app.pos.feature.store.data.*
import com.app.pos.feature.system.data.*
import com.app.pos.feature.user.data.*

// Di sini kita menyambungkan API ke repository secara manual.
class NetworkModule(context: Context) {
    val sessions = SessionStore(context.applicationContext, SessionCipher())
    private val client = RetrofitClient(BuildConfig.BASE_URL, sessions)
    private val privateApi = client.privateApi

    private val shiftApi = privateApi.create(ShiftApi::class.java)
    val reports = ReportRepository(privateApi.create(ReportApi::class.java))
    val stock = StockRepository(privateApi.create(StockApi::class.java))
    val purchases = PurchaseRepository(privateApi.create(PurchaseApi::class.java))
    val sales = SaleRepository(privateApi.create(SaleApi::class.java), LocalSaleJournal(context), shiftApi)
    val directory = DirectoryRepository(privateApi.create(DirectoryApi::class.java))
    val products = ProductRepository(privateApi.create(ProductApi::class.java))
    val categories = CategoryRepository(privateApi.create(CategoryApi::class.java))
    val system = SystemRepository(client.publicApi.create(SystemApi::class.java))
    val auth = AuthRepository(client.access, privateApi.create(AuthApi::class.java), sessions)
    val shifts = ShiftRepository(shiftApi)
    val activityLogs = ActivityLogRepository(privateApi.create(ActivityLogApi::class.java))
    val stores = StoreRepository(privateApi.create(StoreApi::class.java))
    val masters = MasterRepository(privateApi.create(MasterApi::class.java))
    val users = UserRepository(privateApi.create(UserApi::class.java))
}
