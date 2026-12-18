package com.app.pos.navigation

import androidx.fragment.app.Fragment
import com.app.pos.feature.directory.data.Directory
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.product.data.canBrowseProducts
import com.google.android.material.bottomnavigation.BottomNavigationView

internal fun String.tabTitle(): String = when (this) {
    "ACCOUNT", "MORE" -> "Profil"
    else -> MenuRouter.labels[this] ?: this
}

internal fun String.tabIcon(): Int = when (this) {
    "DASHBOARD" -> R.drawable.ic_dashboard
    "ACCOUNT", "MORE", "CUSTOMER" -> R.drawable.ic_account
    "POS", "PURCHASE" -> R.drawable.ic_bag
    "STOCK" -> R.drawable.ic_pos
    "STOCK_OPNAME" -> R.drawable.ic_check
    "SALES_HISTORY" -> R.drawable.ic_history
    "REPORT" -> R.drawable.ic_report
    else -> R.drawable.ic_stock
}

internal fun BottomNavigationView.showTabs(
    keys: List<String>,
    current: String,
    choose: (String) -> Boolean
) {
    setOnItemSelectedListener(null)
    setOnItemReselectedListener(null)
    menu.clear()
    keys.forEachIndexed { index, key ->
        menu.add(0, index + 1, index, key.tabTitle()).setIcon(key.tabIcon())
    }
    val index = keys.indexOf(current)
    if (index >= 0) selectedItemId = index + 1
    setOnItemSelectedListener { choose(keys[it.itemId - 1]) }
    setOnItemReselectedListener { choose(keys[it.itemId - 1]) }
}

// Saat pindah tab, pertahankan satu Home di back stack.
internal fun Fragment.bindChildTabs(
    tabs: BottomNavigationView,
    home: HomeViewModel,
    user: StaffProfile,
    destination: Int
) {
    val keys = MenuRouter.menuFor(user)
    val profile = keys.firstOrNull { it == "MORE" || it == "ACCOUNT" } ?: keys.first()
    val current = when {
        destination == R.id.customers && "CUSTOMER" in keys -> "CUSTOMER"
        destination == R.id.productList && "PRODUCT" in keys -> "PRODUCT"
        else -> profile
    }
    tabs.showTabs(keys, current) { key ->
        val nav = findNavController()
        if (nav.currentDestination?.id == destination && !home.state.value.busy) {
            if (key == "CUSTOMER") {
                if (destination != R.id.customers && Directory.CUSTOMER.allows(user)) {
                    val options = NavOptions.Builder().setPopUpTo(R.id.home, false).build()
                    nav.navigate(R.id.customers, null, options)
                }
            } else if (key == "PRODUCT") {
                if (destination != R.id.productList && user.canBrowseProducts()) {
                    val options = NavOptions.Builder().setPopUpTo(R.id.home, false).build()
                    nav.navigate(R.id.productList, null, options)
                }
            } else {
                home.tab = key
                if (!nav.popBackStack(R.id.home, false)) goRoot(R.id.home)
            }
        }
        false
    }
}
