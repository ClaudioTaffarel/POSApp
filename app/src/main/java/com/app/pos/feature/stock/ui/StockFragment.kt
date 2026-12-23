package com.app.pos.feature.stock.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentStockBinding
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.product.data.canBrowseProducts
import com.app.pos.feature.purchase.data.canPurchase
import com.app.pos.feature.stock.data.*
import com.app.pos.navigation.*
import com.google.android.material.button.MaterialButton

// Home menyediakan header dan navbar. Fragment ini hanya mengisi area di antaranya.
class StockFragment : Fragment(R.layout.fragment_stock) {
    companion object {
        fun page(key: String) = StockFragment().apply {
            arguments = bundleOf("page" to key)
        }
    }
    private val vm: StockViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val counts get() = arguments?.getString("page") == "STOCK_OPNAME"
    fun reload() {
        if (view != null && !vm.state.value.busy && home.state.value.user != null) vm.refresh()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentStockBinding.bind(view)
        val adapter = StockAdapter()
        b.stockRows.layoutManager = LinearLayoutManager(requireContext())
        b.stockRows.adapter = adapter
        var profile: StaffProfile? = null
        var lastQuery: String? = null
        var wasList = false
        val callback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                val s = vm.state.value
                if (s.document != null || s.screen == StockScreen.CARD) vm.back()
                else {
                    val user = profile ?: return
                    val keys = MenuRouter.menuFor(user)
                    val index = keys.indexOfFirst { it == "MORE" || it == "ACCOUNT" }
                    if (index >= 0) requireParentFragment().requireView()
                        .findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.tabs)
                        .selectedItemId = index + 1
                }
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)
        b.stockBack.setOnClickListener { callback.handleOnBackPressed() }
        fun hideKeyboard() {
            b.stockSearch.clearFocus()
            requireContext().getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
        }
        fun search(all: Boolean) {
            hideKeyboard()
            vm.browse(all, b.stockSearch.text.toString())
        }
        b.stockFind.setOnClickListener { search(vm.state.value.screen == StockScreen.PRODUCTS) }
        b.stockSearch.setOnEditorActionListener { _, action, _ ->
            action == EditorInfo.IME_ACTION_SEARCH && b.stockFind.performClick()
        }
        b.stockLow.setOnClickListener { search(false) }
        b.stockAll.setOnClickListener { search(true) }
        b.stockFilter.setOnClickListener { filters(vm.state.value) }
        b.stockPrev.setOnClickListener { vm.refresh((vm.state.value.page - 1).coerceAtLeast(1)) }
        b.stockNext.setOnClickListener { vm.state.value.next?.let { vm.refresh(it) } }
        b.stockOrder.setOnClickListener {
            val nav = findNavController()
            if (nav.currentDestination?.id != R.id.home || vm.state.value.busy) return@setOnClickListener
            val user = home.state.value.user ?: return@setOnClickListener
            if (counts && user.canMakeCount()) {
                nav.navigate(R.id.adjustment)
            } else if (!counts && user.canPurchase()) {
                hideKeyboard()
                nav.navigate(R.id.purchase, bundleOf("newDraft" to true))
            }
        }
        render(home.state) { h ->
            val user = h.user
            if (user == null || !(if (counts) user.canSeeCounts() else user.canSeeStock())) {
                view.isVisible = false
                callback.isEnabled = false
                profile = null
                return@render
            }
            view.isVisible = true
            if (profile != user) {
                profile = user
                vm.start(user, counts)
            }
        }
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.login)
            val user = profile ?: return@render
            val list = s.screen == StockScreen.LOW || s.screen == StockScreen.PRODUCTS
            val doc = s.document != null
            val inProfile = tag.orEmpty() !in MenuRouter.menuFor(user)
            callback.isEnabled = doc || s.screen == StockScreen.CARD || inProfile
            b.stockBack.isVisible = callback.isEnabled
            b.stockTools.isVisible = !list || inProfile || doc
            b.stockFilter.isVisible = !list && !doc
            b.stockFilter.text = if (s.filter == StockFilter()) "Filter" else "Ubah filter"
            b.stockSubtitle.text = when {
                doc -> "Detail"
                list -> "Produk"
                counts -> "Riwayat"
                else -> "Kartu stok"
            }
            b.stockModes.isVisible = list && user.canBrowseProducts()
            b.stockSearchBar.isVisible = list
            if (list && (!wasList || lastQuery != s.query)) {
                b.stockSearch.setText(s.query)
                lastQuery = s.query
            }
            wasList = list
            tint(b.stockLow, s.screen == StockScreen.LOW)
            tint(b.stockAll, s.screen == StockScreen.PRODUCTS)
            b.stockBusy.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.stockOrder.text = if (counts) "Opname baru" else "Buat pembelian"
            b.stockOrder.isEnabled = !s.busy
            b.stockOrder.isVisible = if (counts) {
                s.screen == StockScreen.COUNTS && !doc && user.canMakeCount()
            } else list && user.canPurchase() && "SUPPLIER" in user.menus && user.canBrowseProducts()
            b.stockPager.isVisible = !doc && (s.page > 1 || s.next != null)
            b.stockPage.text = s.page.toString()
            b.stockPrev.isEnabled = s.page > 1 && !s.busy
            b.stockNext.isEnabled = s.next != null && !s.busy
            b.stockFilter.isEnabled = !s.busy
            b.stockSummary.text = summary(s)
            b.stockSummary.isVisible = !doc && !b.stockSummary.text.isNullOrBlank()
            val rows = displayRows(s, user)
            val message = when {
                s.error != null -> s.error
                s.busy || rows.isNotEmpty() -> null
                s.query.isNotBlank() -> "Produk tidak ditemukan."
                s.screen == StockScreen.LOW -> "Tidak ada stok menipis."
                s.screen == StockScreen.PRODUCTS -> "Belum ada produk."
                counts -> "Tidak ada opname pada periode ini."
                else -> "Tidak ada mutasi untuk filter ini."
            }
            b.stockMessage.isVisible = message != null
            b.stockMessage.text = message
            adapter.replace(rows)
            if (!s.busy) b.stockRows.scrollToPosition(0)
        }
    }

    private fun tint(button: MaterialButton, active: Boolean) {
        fun color(res: Int) = ContextCompat.getColor(requireContext(), res)
        button.backgroundTintList = ColorStateList.valueOf(color(if (active) R.color.pos_primary else R.color.pos_surface_soft))
        button.setTextColor(color(if (active) R.color.pos_on_primary else R.color.pos_muted))
        button.isSelected = active
    }

    private fun summary(s: StockState) = listOfNotNull(
        s.selected?.let { "${it.name}  ·  ${it.sku}\nStok kini ${it.stock} ${it.unit}  ·  Minimum ${it.minStock}" },
        s.filter.type?.let { movementTypes[it] },
        s.filter.reference.ifBlank { null },
        if (s.filter.from.isNotEmpty() || s.filter.to.isNotEmpty())
            "${s.filter.from.ifBlank { "Awal" }} – ${s.filter.to.ifBlank { "Akhir" }}" else null
    ).joinToString("  ·  ")

    private fun displayRows(s: StockState, user: StaffProfile): List<StockRow> {
        if (s.document != null) return s.document.split("\n\n").map { block ->
            StockRow(block.substringBefore('\n'), "", block.substringAfter('\n', ""))
        }
        if (s.busy) return emptyList()
        return when (s.screen) {
            StockScreen.LOW, StockScreen.PRODUCTS -> s.items.map { p ->
                val low = p.stock <= p.minStock
                StockRow(p.name, "${p.stock} ${p.unit}",
                    "${p.sku}  ·  Minimum ${p.minStock}" + if (!p.active) "  ·  Nonaktif" else "",
                    "Kartu stok  ›", if (low) R.color.pos_error else R.color.pos_on_mint,
                    if (low) R.color.pos_error_bg else R.color.pos_mint) { vm.card(p) }
            }
            StockScreen.COUNTS -> s.counts.map { row ->
                StockRow(row.adjustmentNo, row.totalDifference.signedQty(),
                    listOfNotNull(row.createdAt.take(16).replace('T',' '), row.createdBy?.fullName,
                        "${row.itemCount} produk", row.note).joinToString("  ·  "), "Detail  ›") { vm.detail(row) }
            }
            StockScreen.CARD -> s.moves.map { m ->
                val open = m.canOpen(user)
                val label = m.typeLabel ?: movementTypes[m.type] ?: m.type
                val info = listOfNotNull("${m.stockBefore} → ${m.stockAfter}" + if (m.balanced()) "" else "  ·  Cek selisih",
                    m.createdAt.take(16).replace('T',' ') + (m.createdBy?.fullName?.let { "  ·  $it" } ?: ""),
                    m.note, m.referenceNo?.takeUnless { open }).joinToString("\n")
                StockRow(label, m.qtyChange.signedQty(), info,
                    if (open) "${m.referenceNo}  ›" else "",
                    if (m.qtyChange < 0) R.color.pos_warning else R.color.pos_on_mint,
                    if (m.qtyChange < 0) R.color.pos_warning_bg else R.color.pos_mint,
                    if (open) ({ vm.reference(m) }) else null)
            }
        }
    }

    private fun filters(s: StockState) {
        val ctx = requireContext()
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(pad,0,pad,0) }
        val scroll = ScrollView(ctx).apply { addView(box) }
        fun field(label: String, value: String) = EditText(ctx).apply {
            hint = label
            setText(value)
            isSingleLine = true
            box.addView(this, -1, -2)
        }
        val list = listOf<String?>(null) + movementTypes.keys
        val type = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item,
                list.map { movementTypes[it] ?: "Semua jenis" })
            setSelection(list.indexOf(s.filter.type).coerceAtLeast(0))
            if (!counts) box.addView(this, -1, (48 * resources.displayMetrics.density).toInt())
        }
        val reference = if (!counts) field("Nomor referensi", s.filter.reference) else null
        val from = field("Dari (yyyy-MM-dd)", s.filter.from)
        val to = field("Sampai (yyyy-MM-dd)", s.filter.to)
        box.addView(Button(ctx).apply {
            text = "Reset filter"
            isAllCaps = false
            setOnClickListener {
                type.setSelection(0)
                listOfNotNull(from,to,reference).forEach { it.setText("") }
            }
        })
        form("Filter", "Terapkan", scroll) {
            val f = StockFilter(from.text.toString().trim(), to.text.toString().trim(),
                if (counts) null else list[type.selectedItemPosition.coerceAtLeast(0)],
                reference?.text?.toString()?.trim().orEmpty())
            val error = runCatching { f.validate() }.exceptionOrNull()
            if (error != null) { to.error = error.message; false }
            else { vm.refresh(1, f); true }
        }
    }
}
