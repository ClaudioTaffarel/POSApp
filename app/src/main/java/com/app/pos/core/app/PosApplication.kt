package com.app.pos.core.app

import android.app.Application
import com.app.pos.feature.activitylog.ui.ActivityLogViewModel
import com.app.pos.feature.store.ui.StoreViewModel
import com.app.pos.feature.user.ui.UsersViewModel
import com.app.pos.feature.report.ui.ReportViewModel
import com.app.pos.feature.stock.ui.AdjustmentViewModel
import com.app.pos.feature.stock.ui.StockViewModel
import com.app.pos.feature.purchase.ui.PurchaseViewModel
import com.app.pos.feature.sales.ui.SalesViewModel
import com.app.pos.feature.pos.ui.CartViewModel
import com.app.pos.feature.directory.ui.DirectoryViewModel
import com.app.pos.feature.product.ui.ProductDetailViewModel
import com.app.pos.feature.product.ui.ProductListViewModel
import com.app.pos.feature.category.ui.CategoryViewModel
import androidx.fragment.app.Fragment
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.app.pos.core.di.NetworkModule
import com.app.pos.feature.auth.ui.LoginViewModel
import com.app.pos.feature.auth.ui.SplashViewModel
import com.app.pos.feature.home.ui.HomeViewModel

class PosApplication : Application() {
    // Seluruh layar memakai satu koneksi dan satu penyimpanan sesi.
    private val data by lazy { NetworkModule(this) }

    val factory by lazy {
        viewModelFactory {
            initializer { StoreViewModel(data.stores, data.sessions) }
            initializer { ActivityLogViewModel(data.activityLogs, data.sessions) }
            initializer { UsersViewModel(data.users, data.sessions) }
            initializer { ReportViewModel(data.reports, data.sessions, data.products) }
            initializer { AdjustmentViewModel(data.stock, data.products, data.sessions) }
            initializer { StockViewModel(data.stock, data.products, data.purchases, data.sales, data.sessions) }
            initializer { PurchaseViewModel(data.purchases, data.products, data.directory, data.sessions) }
            initializer { SalesViewModel(data.sales, data.sessions) }
            initializer { CartViewModel(data.sales, data.products, data.directory, data.shifts, data.sessions) }
            initializer { DirectoryViewModel(data.directory, data.sessions) }
            initializer { SplashViewModel(data.system, data.sessions) }
            initializer { CategoryViewModel(data.categories, data.sessions) }
            initializer { ProductDetailViewModel(data.products, data.categories, data.sessions) }
            initializer { ProductListViewModel(data.products, data.categories, data.sessions) }
            initializer { LoginViewModel(data.auth) }
            initializer {
                HomeViewModel(
                    data.sessions, data.auth, data.shifts,
                    data.stores, data.masters, data.users, data.sales
                )
            }
        }
    }
}

fun Fragment.posFactory() = (requireActivity().application as PosApplication).factory
