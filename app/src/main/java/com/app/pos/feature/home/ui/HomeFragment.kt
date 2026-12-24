package com.app.pos.feature.home.ui

import android.os.Bundle
import com.app.pos.feature.activitylog.data.canReadLogs
import com.app.pos.feature.store.data.canEditStore
import com.app.pos.feature.report.ui.ReportsFragment
import com.app.pos.feature.report.data.ReportKind
import com.app.pos.feature.report.data.allowsReport
import com.app.pos.feature.stock.data.canSeeStock
import com.app.pos.feature.stock.data.canSeeCounts
import com.app.pos.feature.stock.ui.StockFragment
import com.app.pos.feature.purchase.data.canPurchase
import com.app.pos.feature.directory.data.Directory
import com.app.pos.feature.shift.ui.showShiftCash
import com.app.pos.feature.shift.data.canRunShift
import com.app.pos.feature.shift.data.shiftMoney
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentHomeBinding
import com.app.pos.feature.auth.ui.confirmLogout
import com.app.pos.feature.auth.ui.leaveAccount
import com.app.pos.feature.category.data.canManageCategories
import com.app.pos.feature.product.data.canBrowseProducts
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HomeFragment : Fragment(R.layout.fragment_home) {
    private val vm: HomeViewModel by activityViewModels { posFactory() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentHomeBinding.bind(view)
        vm.load(force = vm.refreshOnReturn)
        vm.refreshOnReturn = false
        b.btnReload.setOnClickListener {
            val stock = childFragmentManager.findFragmentById(R.id.stockHost) as? StockFragment
            val report = childFragmentManager.findFragmentById(R.id.reportHost) as? ReportsFragment
            when {
                b.stockHost.isVisible && stock != null -> stock.reload()
                b.reportHost.isVisible && report != null -> report.reload()
                else -> vm.load(force = true)
            }
        }
        b.btnExit.setOnClickListener { confirmLogout(vm) }
        b.exitOnError.setOnClickListener { confirmLogout(vm) }
        b.btnDetails.setOnClickListener { showShop(vm.state.value) }
        b.openInfo.setOnClickListener { showShop(vm.state.value) }

        fun open(id: Int) {
            val user = vm.state.value.user ?: return
            val nav = findNavController()
            if (vm.state.value.busy || nav.currentDestination?.id != R.id.home) return
            if (id == R.id.category && !user.canManageCategories()) return
            if (id == R.id.productList && !user.canBrowseProducts()) return
            if (id == R.id.customers && !Directory.CUSTOMER.allows(user)) return
            if (id == R.id.suppliers && !Directory.SUPPLIER.allows(user)) return
            if (id == R.id.purchase && !user.canPurchase()) return
            if (id == R.id.users && !MenuRouter.canCreate(user)) return
            if (id == R.id.storeSettings && !user.canEditStore()) return
            if (id == R.id.activityLog && !user.canReadLogs()) return
            nav.navigate(id)
        }
        b.btnStoreSettings.setOnClickListener { open(R.id.storeSettings) }
        b.btnActivityLog.setOnClickListener { open(R.id.activityLog) }
        b.btnCreate.setOnClickListener { open(R.id.users) }
        b.btnMembers.setOnClickListener { open(R.id.customers) }
        b.btnPurchases.setOnClickListener { open(R.id.purchase) }
        b.btnVendors.setOnClickListener { open(R.id.suppliers) }
        b.saleHistory.setOnClickListener {
            if (vm.state.value.user?.menus?.contains("SALES_HISTORY") == true) open(R.id.sales)
        }
        b.startSale.setOnClickListener {
            val state = vm.state.value
            if (state.shift?.status == "OPEN" && !state.shiftCheckRequired &&
                state.user?.canRunShift() == true && state.shift.cashier?.id == state.user.id) open(R.id.cart)
        }
        b.shiftAction.setOnClickListener {
            val s = vm.state.value
            if (!s.busy) when {
                s.shiftCheckRequired -> vm.load(force = true)
                s.shift == null -> showShiftCash(vm, null)
                s.reviewed -> showShiftCash(vm, s.shift)
                else -> vm.reviewShift()
            }
        }
        b.btnAccount.setOnClickListener { open(R.id.account) }
        listOf(b.openGroups, b.btnCategories).forEach {
            it.setOnClickListener { open(R.id.category) }
        }
        listOf(b.openGoods, b.btnProducts, b.checkStock).forEach {
            it.setOnClickListener { open(R.id.productList) }
        }

        render(vm.state) { s ->
            if (s.restoreSession) {
                goRoot(R.id.splash)
                return@render
            }
            if (s.leave != null) {
                leaveAccount(s.leave)
                return@render
            }
            b.progressHome.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.btnReload.isEnabled = !s.busy
            b.btnExit.isEnabled = !s.busy
            b.btnCreate.isEnabled = !s.busy
            b.tvHomeMessage.text = s.warning
            b.tvHomeMessage.isVisible = !s.warning.isNullOrBlank()
            val user = s.user
            if (user == null) {
                b.reportHost.isVisible = false
                if (s.busy && b.tabs.menu.size() > 0) return@render
                if (vm.tab == null || !s.busy) b.pageTitle.text = "POSApp"
                b.stockHost.isVisible = false
                b.bodyScroll.isVisible = true
                b.navBar.isVisible = false
                listOf(b.dashboard, b.profile, b.cash, b.other).forEach { it.isVisible = false }
                b.exitOnError.isVisible = !s.busy
                return@render
            }
            b.exitOnError.isVisible = false
            b.navBar.isVisible = true
            val keys = MenuRouter.menuFor(user)
            val profileKey = keys.first { it == "MORE" || it == "ACCOUNT" }
            b.btnStock.isVisible = user.canSeeStock() && "STOCK" !in keys
            b.btnCounts.isVisible = user.canSeeCounts() && "STOCK_OPNAME" !in keys
            val canBrowse = user.canBrowseProducts()
            val canGroup = user.canManageCategories()
            b.fullName.text = user.fullName
            b.initials.text = user.fullName.trim().split(Regex("\\s+")).take(2)
                .joinToString("") { it.take(1) }.uppercase()
            b.role.text = user.roleLabel
            b.btnMembers.isVisible = Directory.CUSTOMER.allows(user) && "CUSTOMER" !in keys
            b.btnPurchases.isVisible = user.canPurchase() && "PURCHASE" !in keys
            b.btnVendors.isVisible = Directory.SUPPLIER.allows(user)
            b.btnStoreSettings.isVisible = user.canEditStore()
            b.btnActivityLog.isVisible = user.canReadLogs()
            b.btnCreate.isVisible = MenuRouter.canCreate(user)
            b.btnProducts.isVisible = canBrowse && "PRODUCT" !in keys
            b.btnCategories.isVisible = canGroup
            b.saleHistory.isVisible = "SALES_HISTORY" in user.menus
            b.openGoods.isVisible = canBrowse
            b.openGroups.isVisible = canGroup
            b.openCash.isVisible = "POS" in keys
            b.quick.isVisible = canGroup || canBrowse || "POS" in keys
            b.shopName.text = s.store?.storeName ?: "Toko"
            b.shopPhone.text = s.store?.phone
            b.shopPhone.isVisible = !s.store?.phone.isNullOrBlank()
            b.tax.text = s.store?.taxPercent?.let { percent(it) } ?: "—"
            b.wayCount.text = s.methods.size.toString()
            b.shiftLine.isVisible = "SHIFT" in user.menus
            b.shiftStatus.text = s.shift?.takeIf { it.status == "OPEN" }
                ?.let { "Shift aktif  ·  ${it.shiftNo}" } ?: "Shift belum dibuka"
            b.startSale.isVisible = user.canRunShift() && s.shift?.status == "OPEN" &&
                    s.shift.cashier?.id == user.id && !s.shiftCheckRequired
            b.startSale.isEnabled = !s.busy && !s.needsCheck
            b.shiftAction.isVisible = user.canRunShift()
            b.shiftAction.isEnabled = !s.busy && !s.needsCheck
            b.shiftAction.text = when {
                s.shiftCheckRequired -> "Muat ulang"
                s.shift == null -> "Buka shift"
                s.reviewed -> "Tutup shift"
                else -> "Lihat rekap"
            }
            b.shiftRecap.isVisible = s.shift?.summary != null || s.reviewed
            b.shiftRecap.text = s.shift?.takeIf { it.summary != null || s.reviewed }?.let { info ->
                val summary = info.summary
                listOf("Modal awal  ·  ${shiftMoney(info.openingCash)}",
                    "Transaksi  ·  ${summary?.totalTransactions ?: "—"}",
                    "Void  ·  ${summary?.voidTransactions ?: "—"}",
                    "Penjualan  ·  ${shiftMoney(summary?.totalSales)}",
                    "Tunai  ·  ${shiftMoney(summary?.cashSales)}",
                    "Nontunai  ·  ${shiftMoney(summary?.nonCashSales)}",
                    "Kas seharusnya  ·  ${shiftMoney(info.expected())}").joinToString("\n")
            }
            fun select(key: String) {
                if (key != vm.tab) {
                    view.findFocus()?.clearFocus()
                    requireContext().getSystemService(InputMethodManager::class.java)
                        ?.hideSoftInputFromWindow(view.windowToken, 0)
                    b.bodyScroll.scrollTo(0, 0)
                }
                val stockPage = (key == "STOCK" && user.canSeeStock()) ||
                        (key == "STOCK_OPNAME" && user.canSeeCounts())
                val manager = childFragmentManager
                if (manager.isStateSaved) return
                val showReport = (key == "DASHBOARD" && user.allowsReport(ReportKind.DASHBOARD)) ||
                        (key == "REPORT" && user.allowsReport(ReportKind.SUMMARY))
                val report = manager.findFragmentById(R.id.reportHost)
                if (showReport && report?.tag != key) {
                    manager.beginTransaction().replace(R.id.reportHost,
                        ReportsFragment.page(key == "DASHBOARD"), key).commitNow()
                } else if (!showReport && report != null) {
                    manager.beginTransaction().remove(report).commitNow()
                }
                b.reportHost.isVisible = showReport
                val old = manager.findFragmentById(R.id.stockHost)
                if (stockPage && old?.tag != key) {
                    manager.beginTransaction().replace(R.id.stockHost, StockFragment.page(key), key).commitNow()
                } else if (!stockPage && old != null) {
                    manager.beginTransaction().remove(old).commitNow()
                }
                b.stockHost.isVisible = stockPage
                b.bodyScroll.isVisible = !stockPage
                vm.tab = key
                b.pageTitle.text = key.tabTitle()
                b.dashboard.isVisible = key == "DASHBOARD"
                b.profile.isVisible = key == profileKey
                b.cash.isVisible = key == "POS"
                b.other.isVisible = !stockPage && !showReport && key !in listOf("DASHBOARD", profileKey, "POS")
                b.emptyIcon.setImageResource(key.tabIcon())
                b.emptyTitle.text = when (key) {
                    "REPORT" -> "Akses laporan ditolak"
                    else -> key.tabTitle()
                }
                b.checkStock.isVisible = canBrowse && key in listOf("STOCK", "PURCHASE", "STOCK_OPNAME")
            }
            b.btnStock.setOnClickListener {
                if (user.canSeeStock()) {
                    select("STOCK")
                    if ("STOCK" !in keys) b.tabs.menu.findItem(keys.indexOf(profileKey) + 1)?.isChecked = true
                }
            }
            b.btnCounts.setOnClickListener { if (user.canSeeCounts()) select("STOCK_OPNAME") }
            val returnToPurchase = vm.tab == "PURCHASE" && user.canPurchase()
            val returnToHistory = vm.tab == "SALES_HISTORY" && "SALES_HISTORY" in user.menus
            val returnToMember = vm.tab == "CUSTOMER" && "CUSTOMER" in keys
            val current = vm.tab?.takeIf {
                (it == "STOCK" && user.canSeeStock()) || (it == "STOCK_OPNAME" && user.canSeeCounts()) ||
                        (it in keys && it !in listOf("PRODUCT","CUSTOMER","SALES_HISTORY","PURCHASE","STOCK","STOCK_OPNAME"))
            }
                ?: keys.first { it !in listOf("PRODUCT","CUSTOMER","SALES_HISTORY","PURCHASE") }
            select(current)
            if (returnToPurchase) open(R.id.purchase)
            if (returnToHistory) open(R.id.sales)
            if (returnToMember) open(R.id.customers)
            b.tabs.showTabs(keys, current.takeIf { it in keys } ?: profileKey) { key ->
                when {
                    s.busy -> false
                    key == "PURCHASE" -> { open(R.id.purchase); false }
                    key == "SALES_HISTORY" -> {
                        open(R.id.sales)
                        false
                    }
                    key == "CUSTOMER" -> {
                        open(R.id.customers)
                        false
                    }
                    key == "PRODUCT" -> {
                        open(R.id.productList)
                        false
                    }
                    else -> {
                        select(key)
                        true
                    }
                }
            }
            b.openProfile.setOnClickListener { b.tabs.selectedItemId = keys.indexOf(profileKey) + 1 }
            b.openCash.setOnClickListener { b.tabs.selectedItemId = keys.indexOf("POS") + 1 }
        }
    }

    private fun percent(value: Double) = value.toString().removeSuffix(".0").replace('.', ',') + "%"

    private fun showShop(s: HomeState) {
        val info = buildList {
            s.store?.let { shop ->
                add(shop.storeName)
                shop.phone?.takeIf { it.isNotBlank() }?.let { add(it) }
                shop.currency?.let { add("Mata uang  ·  $it") }
                shop.taxPercent?.let { add("Pajak  ·  ${percent(it)}") }
            }
            if (s.methods.isNotEmpty()) {
                add("\nMetode pembayaran")
                addAll(s.methods.map { it.label })
            }
        }
        MaterialAlertDialogBuilder(requireContext()).setTitle("Info toko")
            .setMessage(info.joinToString("\n")).setPositiveButton("Tutup", null)
            .show().untilViewEnds(this)
    }
}
