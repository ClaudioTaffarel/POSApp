package com.app.pos.feature.pos.ui

import com.app.pos.feature.scanner.Scanner
import android.os.Bundle
import androidx.navigation.NavOptions
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentCartBinding
import com.app.pos.feature.directory.data.Directory
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.product.data.ProductFilter
import com.app.pos.feature.product.ui.ProductListViewModel
import com.app.pos.feature.shift.data.canRunShift
import com.app.pos.feature.shift.data.shiftMoney
import com.app.pos.navigation.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun rupiah(value: Long) = shiftMoney(value.toBigDecimal())

class CartFragment : Fragment(R.layout.fragment_cart) {
    private val vm: CartViewModel by viewModels { posFactory() }
    private val catalog: ProductListViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val scanner = Scanner(this) { code ->
        val cart = vm.state.value
        if (cart.ready && !cart.working && cart.page == CartPage.CATALOG) vm.scan(code)
    }

    private fun confirm(title: String, action: String, block: () -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title)
            .setNegativeButton("Batal", null).setPositiveButton(action) { _, _ -> block() }
            .show().untilViewEnds(this)
    }

    private fun leave(key: String = "POS") {
        val s = vm.state.value
        if (s.working) return
        fun pop() {
            val nav = findNavController()
            if (nav.currentDestination?.id != R.id.cart) return
            home.refreshOnReturn = true
            home.tab = if (key == "PRODUCT") "POS" else key
            nav.popBackStack(R.id.home, false)
            if (key == "PRODUCT" && nav.currentDestination?.id == R.id.home) nav.navigate(R.id.productList)
        }
        if (s.basket != Basket()) confirm("Keluar dan buang keranjang?", "Keluar") { pop() }
        else pop()
    }

    private fun back() {
        val s = vm.state.value
        if (s.working) return
        if (!s.ready || s.page == CartPage.CATALOG) return leave()
        when (s.page) {
            CartPage.PAYMENT -> if (s.payments.isEmpty()) vm.show(CartPage.BASKET)
            else confirm("Hapus rincian pembayaran?", "Kembali") { vm.show(CartPage.BASKET) }
            CartPage.MEMBER -> vm.show(CartPage.BASKET)
            else -> vm.show(CartPage.CATALOG)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val session = home.state.value
        val user = session.user ?: return goRoot(R.id.splash)
        val shift = session.shift
        if (!user.canRunShift() || shift?.status != "OPEN" || shift.cashier?.id != user.id) {
            findNavController().navigateUp()
            return
        }
        val b = FragmentCartBinding.bind(view)
        vm.start(user, shift.id)
        catalog.start(user)
        if (catalog.state.value.filter.active != true)
            catalog.applyFilter(catalog.state.value.filter.copy(active = true))
        b.shiftLabel.text = shift.shiftNo
        b.tabs.showTabs(MenuRouter.menuFor(user), "POS") { key ->
            if (key != "POS") leave(key)
            false
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        b.backCart.setOnClickListener { back() }
        b.resetCart.setOnClickListener {
            confirm("Kosongkan keranjang dan lepas member?", "Kosongkan") { vm.edit { Basket() } }
        }
        val adapter = CartAdapter({ p, delta ->
            vm.edit { basket ->
                if (delta > 0) basket.add(p) else {
                    val line = basket.rows.find { it.product.id == p.id }
                    if (line == null) basket else basket.set(p, line.qty - 1, line.discount)
                }
            }
        }, {
            if (catalog.state.value.failedPage != null) catalog.retry() else catalog.more()
        })
        val cfg = resources.configuration
        val spans = if (cfg.fontScale > 1.15f || cfg.screenWidthDp < 360) 1 else 2
        val grid = GridLayoutManager(requireContext(), spans)
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = if (adapter.getItemViewType(position) == 1) spans else 1
        }
        b.productsGrid.layoutManager = grid
        b.productsGrid.adapter = adapter
        fun drawGrid() {
            val state = catalog.state.value
            val s = vm.state.value
            val items = state.items.filter { it.active }
            val short = b.productQuery.text.toString().trim().length == 1
            adapter.update(if (short) emptyList() else items, s.basket, s.ready && !s.working, when {
                short || state.loading -> null
                state.failedPage != null -> "Coba lagi"
                state.next != null -> "Muat lagi"
                else -> null
            })
            val hint = when {
                short -> "Ketik minimal dua karakter."
                state.loading -> "Memuat produk…"
                state.error != null -> state.error
                items.isEmpty() -> "Produk tidak ditemukan."
                else -> null
            }
            b.catalogInfo.text = hint
            b.catalogInfo.isVisible = hint != null
        }
        b.productQuery.setText(catalog.state.value.query)
        b.productQuery.doAfterTextChanged {
            val text = it.toString().trim()
            if (text.length != 1) catalog.search(text)
            drawGrid()
        }
        fun code() {
            if (!vm.state.value.ready || vm.state.value.working) return
            val value = b.productQuery.text.toString().trim()
            if (value.isEmpty()) { b.productQuery.error = "Masukkan SKU atau barcode"; return }
            vm.scan(value)
            b.productQuery.setText("")
        }
        b.scanCart.setOnClickListener { scanner.open() }
        b.useCode.setOnClickListener { code() }
        b.productQuery.setOnEditorActionListener { _, action, event ->
            if (event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) code()
                true
            } else if (action == EditorInfo.IME_ACTION_SEARCH) {
                b.productQuery.clearFocus()
                hideKeys(view)
                true
            } else false
        }
        var ids: List<Long>? = null
        render(catalog.state) { state ->
            if (state.expired) return@render goRoot(R.id.login)
            if (state.denied) { findNavController().navigateUp(); return@render }
            val cats = state.categories.filter { it.active }
            if (ids != cats.map { it.id }) {
                ids = cats.map { it.id }
                b.groupFilter.adapter = ArrayAdapter(requireContext(),
                    android.R.layout.simple_spinner_dropdown_item, listOf("Semua kategori") + cats.map { it.name })
                b.groupFilter.setSelection(cats.indexOfFirst { it.id == state.filter.categoryId } + 1)
                b.groupFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    override fun onItemSelected(parent: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                        catalog.applyFilter(ProductFilter(categoryId = cats.getOrNull(pos - 1)?.id, active = true))
                    }
                }
            }
            drawGrid()
        }
        b.memberQuery.doAfterTextChanged { vm.changeQuery(it.toString()) }
        b.memberQuery.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                b.findMember.performClick()
                true
            } else false
        }
        b.findMember.setOnClickListener {
            hideKeys(view)
            vm.find(b.memberQuery.text.toString())
        }
        b.nextPage.setOnClickListener {
            when (vm.state.value.page) {
                CartPage.CATALOG -> vm.show(CartPage.BASKET)
                CartPage.BASKET -> vm.show(CartPage.PAYMENT)
                CartPage.PAYMENT -> {
                    val state = vm.state.value
                    if (state.canSave) confirm("Simpan transaksi ${rupiah(state.bill ?: 0)}?", "Simpan") {
                        vm.submit()
                    }
                }
                else -> back()
            }
        }
        b.retryCart.setOnClickListener {
            if (vm.state.value.pending) {
                val nav = findNavController()
                if (nav.currentDestination?.id == R.id.cart) nav.navigate(R.id.sales)
            } else vm.checkShift()
        }
        var previous: CartPage? = null
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.login)
            val saved = s.saved
            if (saved != null) {
                val nav = findNavController()
                if (nav.currentDestination?.id == R.id.cart) {
                    home.refreshOnReturn = true
                    home.tab = "POS"
                    val args = Bundle().apply {
                        putLong("saleId", saved.id)
                        putString("invoice", saved.invoiceNo)
                        putLong("change", saved.changeAmount)
                    }
                    nav.navigate(R.id.sales, args, NavOptions.Builder().setPopUpTo(R.id.cart, true).build())
                }
                return@render
            }
            val catalogPage = s.page == CartPage.CATALOG
            val pay = s.page == CartPage.PAYMENT
            val member = s.page == CartPage.MEMBER
            if (s.page != previous) {
                hideKeys(view)
                b.panel.scrollTo(0, 0)
                if (member) b.memberQuery.setText(s.query)
                previous = s.page
            }
            b.pageName.text = when (s.page) {
                CartPage.CATALOG -> "Kasir"
                CartPage.BASKET -> "Keranjang"
                CartPage.MEMBER -> "Pilih member"
                CartPage.PAYMENT -> "Pembayaran"
            }
            b.catalog.isVisible = catalogPage
            b.panel.isVisible = !catalogPage
            b.lookup.isVisible = member
            b.cartNav.isVisible = catalogPage
            b.checkoutBar.isVisible = !member
            b.scanCart.isEnabled = catalogPage && s.ready && !s.working
            b.memberQuery.isEnabled = !s.working
            b.findMember.isEnabled = !s.working
            b.resetCart.isVisible = s.page == CartPage.BASKET && s.basket != Basket()
            b.resetCart.isEnabled = !s.working
            b.errorCart.text = s.message
            b.errorCart.isVisible = !s.message.isNullOrBlank()
            b.retryCart.text = when {
                s.pending -> "Periksa riwayat"
                !s.ready -> "Periksa shift"
                else -> "Hitung ulang"
            }
            b.retryCart.isVisible = !s.working && !s.pricing && (!s.ready ||
                    (!member && s.quote == null && s.basket.rows.isNotEmpty()))
            b.waitCart.visibility = if (s.working || s.pricing) View.VISIBLE else View.INVISIBLE
            b.countLabel.text = "${s.basket.rows.sumOf { it.qty }} barang"
            b.totalLabel.text = when {
                s.basket.rows.isEmpty() -> "Rp0"
                s.pricing -> "Menghitung…"
                s.quote == null -> "—"
                else -> rupiah(s.quote.grandTotal)
            }
            b.nextPage.text = when {
                catalogPage -> "Keranjang"
                pay -> "Simpan transaksi"
                else -> "Bayar"
            }
            b.nextPage.isEnabled = when {
                pay -> s.canSave
                s.page == CartPage.BASKET -> s.payable
                else -> s.ready && !s.working
            }
            drawGrid()
            if (!catalogPage) drawPanel(b.lines, s, Directory.CUSTOMER.allows(user))
        }
    }

    private fun hideKeys(view: View) {
        requireContext().getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun drawPanel(container: LinearLayout, s: CartState, members: Boolean) {
        container.removeAllViews()
        val ctx = requireContext()
        val cart = s.basket
        val q = s.quote
        fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
        fun text(value: String, size: Int = 15, tint: Int = R.color.pos_text) {
            container.addView(TextView(ctx).apply {
                text = value
                textSize = size.toFloat()
                setTextColor(ContextCompat.getColor(ctx, tint))
                setPadding(0, dp(6), 0, dp(6))
                if (size >= 17) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, -1, -2)
        }
        fun actions(vararg buttons: Pair<String, () -> Unit>) {
            val row = LinearLayout(ctx)
            for ((label, click) in buttons) {
                row.addView(MaterialButton(ctx).apply {
                    backgroundTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.pos_selected))
                    setTextColor(ContextCompat.getColor(ctx, R.color.pos_on_mint))
                    strokeWidth = dp(1)
                    strokeColor = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.pos_divider))
                    text = label
                    isAllCaps = false
                    cornerRadius = dp(14)
                    isEnabled = s.ready && !s.working
                    minimumHeight = dp(48)
                    setOnClickListener { click() }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
            }
            container.addView(row, -1, -2)
        }
        fun rule() {
            container.addView(View(ctx).apply {
                setBackgroundColor(ContextCompat.getColor(ctx, R.color.pos_divider))
            }, -1, dp(1))
        }
        when (s.page) {
            CartPage.MEMBER -> {
                s.missing?.let { phone ->
                    actions("Daftarkan $phone" to { addMember(phone, vm::register) })
                }
                for (c in s.matches) {
                    text(c.name, 17)
                    text(listOfNotNull(c.code, c.phone, c.points?.let { "$it poin" }).joinToString("   ·   "))
                    if (c.active) actions("Pilih" to { vm.select(c) }) else text("Member nonaktif")
                    rule()
                }
                s.moreMembers?.let { page -> actions("Muat lagi" to { vm.find(s.query, page) }) }
            }
            CartPage.BASKET -> {
                if (members) {
                    val c = cart.member
                    if (c == null) actions("Tambah member" to { vm.show(CartPage.MEMBER) })
                    else {
                        text("${c.name}  ·  ${c.code}", 17)
                        actions("Ganti" to { vm.show(CartPage.MEMBER) }, "Lepas" to { vm.select(null) })
                    }
                }
                if (cart.rows.isEmpty()) text("Keranjang kosong.")
                cart.rows.forEach { line ->
                    val p = line.product
                    val item = q?.items?.find { it.productId == p.id }
                    val unit = item?.unitPrice?.let(::rupiah) ?: com.app.pos.feature.product.data.productMoney(p.sellingPrice)
                    text(p.name, 17)
                    text("${line.qty} × $unit" + if (line.discount > 0) "   ·   Diskon ${rupiah(line.discount)}/unit" else "")
                    item?.let { text(rupiah(it.subtotal), 16, R.color.pos_primary) }
                    actions("Ubah" to { editLine(line) { n, d -> vm.edit { it.set(p, n, d) } } },
                        "Hapus" to { vm.edit { it.set(p, 0, 0) } })
                    rule()
                }
                if (cart.rows.isNotEmpty()) {
                    actions("Diskon nota dan catatan" to {
                        editReceipt(cart) { amount, note -> vm.edit { it.copy(discount = amount, note = note) } }
                    })
                    if (cart.note.isNotBlank()) text(cart.note)
                    if (cart.discount > 0) text("Diskon nota    ${rupiah(cart.discount)}")
                    if (q != null) {
                        text("Subtotal    ${rupiah(q.subtotal)}")
                        text("Total diskon    ${rupiah(q.totalDiscount)}")
                        text("PPN ${q.taxPercent}%    ${rupiah(q.taxAmount)}")
                        if (cart.member != null) text("Estimasi poin    ${q.pointsEarned}", 16, R.color.pos_primary)
                    }
                }
            }
            CartPage.PAYMENT -> {
                val methods = home.state.value.methods
                text("Total tagihan")
                text(rupiah(s.bill ?: 0), 30, R.color.pos_on_mint)
                cart.member?.let { text(it.name) }
                s.payments.forEachIndexed { i, t ->
                    val name = methods.firstOrNull { it.code == t.method }?.label ?: t.method
                    text("$name    ${rupiah(t.amount)}", 17)
                    t.referenceNo?.let { text(it) }
                    actions("Ubah" to { editTender(methods, s, i, vm::pay) },
                        "Hapus" to { vm.pay(s.payments.filterIndexed { k, _ -> k != i }) })
                    rule()
                }
                if (methods.isEmpty()) text("Metode pembayaran tidak tersedia.")
                else if (s.payments.size < 5)
                    actions("Tambah pembayaran" to { editTender(methods, s, null, vm::pay) })
                if (q != null) {
                    text("Dibayar    ${rupiah(q.totalPaid)}")
                    text("Sisa    ${rupiah(q.remainingAmount)}", 17)
                    text("Kembalian    ${rupiah(q.changeAmount)}", 19, R.color.pos_primary)
                }
            }
            else -> Unit
        }
    }
}
