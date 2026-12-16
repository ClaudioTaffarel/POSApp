package com.app.pos.feature.home.ui

import android.os.Bundle
import com.app.pos.feature.product.data.canBrowseProducts
import com.app.pos.core.app.posFactory
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.feature.category.data.canManageCategories
import com.app.pos.databinding.FragmentHomeBinding
import com.app.pos.feature.auth.ui.confirmLogout
import com.app.pos.feature.user.ui.showCashierForm
import com.app.pos.feature.auth.ui.leaveAccount
import com.app.pos.navigation.*

class HomeFragment : Fragment(R.layout.fragment_home) {
    private val vm: HomeViewModel by activityViewModels { posFactory() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentHomeBinding.bind(view)
        vm.load()
        b.btnReload.setOnClickListener { vm.load(force = true) }
        b.btnExit.setOnClickListener { confirmLogout(vm) }
        b.btnProducts.setOnClickListener {
            val allowed = vm.state.value.user?.canBrowseProducts() == true
            if (allowed && !vm.state.value.busy && findNavController().currentDestination?.id == R.id.home) {
                findNavController().navigate(R.id.productList)
            }
        }
        b.btnCategories.setOnClickListener {
            val allowed = vm.state.value.user?.canManageCategories() == true
            if (allowed && !vm.state.value.busy && findNavController().currentDestination?.id == R.id.home) {
                findNavController().navigate(R.id.category)
            }
        }
        b.btnAccount.setOnClickListener {
            if (findNavController().currentDestination?.id == R.id.home)
                findNavController().navigate(R.id.account)
        }
        b.btnDetails.setOnClickListener { b.tvDetails.isVisible = !b.tvDetails.isVisible }
        b.btnCalculator.setOnClickListener { showCalculator() }
        b.btnCreate.setOnClickListener { showCashierForm(vm) }
        b.tvDetails.isVisible = false
        render(vm.state) { state ->
            if (state.restoreSession) {
                goRoot(R.id.splash)
                return@render
            }
            if (state.leave != null) {
                leaveAccount(state.leave)
                return@render
            }
            b.progressHome.isVisible = state.busy
            b.tvHomeMessage.text = state.warning
            b.tvHomeMessage.isVisible = state.warning != null
            b.panel.isVisible = state.user != null
            b.tabs.isVisible = state.user != null
            b.btnReload.isEnabled = !state.busy
            b.btnExit.isEnabled = !state.busy
            b.btnCreate.isEnabled = !state.busy
            b.subHome.text = if (state.busy) "Mohon tunggu…" else "Belum dapat memuat akun."
            val user = state.user ?: return@render
            b.subHome.text = "${user.fullName}  •  ${user.roleLabel}"
            b.btnCreate.isVisible = MenuRouter.canCreate(user)
            b.btnCalculator.isVisible = "POS" in user.menus
            b.tvDetails.text = buildString {
                state.store?.let {
                    appendLine("Mata uang  •  ${it.currency ?: "—"}")
                    appendLine("Pajak  •  ${it.taxPercent ?: "—"}%")
                    appendLine("Kontak  •  ${it.phone ?: "—"}")
                }
                append("Pembayaran  •  " + state.methods.joinToString { it.label })
            }
            val keys = MenuRouter.menuFor(user)
            fun select(key: String) {
                vm.tab = key
                val closed = key == "POS" && "SHIFT" in user.menus && state.shift?.status != "OPEN"
                b.tvDestination.text = when {
                    closed -> "Buka shift"
                    key == "STOCK" -> "Stok menipis"
                    else -> MenuRouter.labels[key] ?: key
                }
                b.btnProducts.isVisible = user.canBrowseProducts() &&
                        (key == "PRODUCT" || (key == "MORE" && "PRODUCT" !in keys))
                b.btnProducts.isEnabled = !state.busy
                b.btnCategories.isVisible = key == "MORE" && user.canManageCategories()
                b.btnCategories.isEnabled = !state.busy
                val activeShift = state.shift?.takeIf { it.status == "OPEN" }
                b.tvSummary.isVisible = key == "POS" && activeShift != null
                b.tvSummary.text = activeShift?.let { "Shift ${it.shiftNo}" }
            }
            val active = vm.tab?.takeIf { it in keys } ?: keys.first()
            b.tabs.setOnItemSelectedListener(null)
            b.tabs.menu.clear()
            keys.forEachIndexed { index, key ->
                val icon = when (key) {
                    "DASHBOARD" -> R.drawable.ic_dashboard
                    "ACCOUNT", "CUSTOMER" -> R.drawable.ic_account
                    "POS", "PURCHASE" -> R.drawable.ic_bag
                    "STOCK_OPNAME" -> R.drawable.ic_check
                    "SALES_HISTORY" -> R.drawable.ic_history
                    "REPORT" -> R.drawable.ic_report
                    "MORE" -> R.drawable.ic_more
                    else -> R.drawable.ic_stock
                }
                b.tabs.menu.add(0, index + 1, index, MenuRouter.labels.getValue(key)).setIcon(icon)
            }
            b.tabs.selectedItemId = keys.indexOf(active) + 1
            select(active)
            b.tabs.setOnItemSelectedListener { item ->
                val key = keys[item.itemId - 1]
                if (key == "PRODUCT") {
                    b.btnProducts.performClick()
                    false
                } else if (key == "ACCOUNT") {
                    b.btnAccount.performClick()
                    false
                } else {
                    select(key)
                    true
                }
            }
        }
    }
}
