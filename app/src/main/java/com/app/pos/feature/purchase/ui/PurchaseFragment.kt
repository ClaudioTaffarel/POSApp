package com.app.pos.feature.purchase.ui

import android.content.res.ColorStateList
import android.graphics.Typeface
import com.app.pos.feature.scanner.Scanner
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentPurchaseBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.product.data.*
import com.app.pos.feature.purchase.data.*
import com.app.pos.navigation.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.math.BigDecimal

class PurchaseFragment : Fragment(R.layout.fragment_purchase) {
    private val vm: PurchaseViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val scanner = Scanner(this) { code ->
        vm.scanProduct(code)
    }
    private val labels = linkedMapOf("DRAFT" to "Draf", "RECEIVED" to "Diterima", "CANCELLED" to "Batal")
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)
    private fun money(n: BigDecimal) = productMoney(n)
    private fun confirm(title: String, info: String, action: String, yes: () -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setMessage(info)
            .setNegativeButton("Kembali", null).setPositiveButton(action) { _, _ -> yes() }
            .show().untilViewEnds(this)
    }

    private fun back() {
        val state = vm.state.value
        if (state.busy) return
        when (state.screen) {
            PoScreen.LIST -> findNavController().navigateUp()
            PoScreen.EDIT -> confirm("Buang perubahan?", "Perubahan belum disimpan.", "Buang") { vm.up() }
            else -> vm.up()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user ?: return goRoot(R.id.splash)
        if (!user.canPurchase()) { findNavController().navigateUp(); return }
        val b = FragmentPurchaseBinding.bind(view)
        home.refreshOnReturn = true
        b.backPo.setOnClickListener { back() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        val keys = MenuRouter.menuFor(user)
        val selected = if ("PURCHASE" in keys) "PURCHASE" else "MORE"
        b.tabs.showTabs(keys, selected) { key ->
            val nav = findNavController()
            if (!vm.state.value.busy && key != "PURCHASE" && nav.currentDestination?.id == R.id.purchase) {
                home.tab = if (key == "PRODUCT") selected.takeUnless { it == "PURCHASE" } ?: "STOCK" else key
                nav.popBackStack(R.id.home, false)
                if (key == "PRODUCT" && nav.currentDestination?.id == R.id.home) nav.navigate(R.id.productList)
            }
            false
        }
        vm.start(user, arguments?.getBoolean("newDraft") == true)
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.login)
            if (findNavController().currentDestination?.id != R.id.purchase) return@render
            b.poBusy.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.poNav.isVisible = s.screen == PoScreen.LIST
            b.reloadPo.isVisible = s.screen in setOf(PoScreen.LIST, PoScreen.DETAIL)
            b.reloadPo.isEnabled = !s.busy
            b.reloadPo.setOnClickListener {
                if (s.screen == PoScreen.DETAIL) s.row?.let { vm.open(it.id) } else vm.list(s.filter,s.page)
            }
            b.poTitle.text = when (s.screen) {
                PoScreen.LIST -> "Pembelian"
                PoScreen.EDIT -> if (s.row == null) "Pembelian baru" else "Ubah draf"
                PoScreen.DETAIL -> "Detail pembelian"
                PoScreen.SUPPLIERS, PoScreen.FILTER_SUPPLIER -> "Pilih supplier"
                PoScreen.PRODUCTS -> "Pilih barang"
                PoScreen.CHECK -> "Periksa pembelian"
            }
            draw(b,s)
            if (!s.busy) b.poScroll.scrollTo(0,0)
        }
    }

    private fun draw(b: FragmentPurchaseBinding, s: PurchaseState) {
        val ctx = requireContext()
        val body = b.poBody
        val dock = b.poActions
        body.removeAllViews()
        dock.removeAllViews()
        fun text(value: String, size: Int = 15, ink: Int = R.color.pos_text) {
            body.addView(TextView(ctx).apply {
                text = value
                textSize = size.toFloat()
                if (size >= 17) setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(ink))
                setPadding(0,dp(5),0,dp(5))
            },-1,-2)
        }
        fun divider() {
            body.addView(View(ctx).apply { setBackgroundColor(color(R.color.pos_divider)) },
                LinearLayout.LayoutParams(-1,dp(1)).apply { setMargins(0,dp(8),0,dp(8)) })
        }
        fun button(label: String, parent: LinearLayout = body, primary: Boolean = false,
                   danger: Boolean = false, action: () -> Unit) {
            val btn = MaterialButton(ctx).apply {
                text = label
                textSize = if (parent !== body && parent !== dock) 13f else 14f
                isAllCaps = false
                letterSpacing = 0f
                isEnabled = !s.busy
                minHeight = dp(48)
                minWidth = 0
                minimumWidth = 0
                cornerRadius = dp(12)
                setPadding(dp(6),dp(8),dp(6),dp(8))
                backgroundTintList = ColorStateList.valueOf(color(when {
                    primary -> R.color.pos_primary
                    danger -> R.color.pos_error_bg
                    else -> R.color.pos_selected
                }))
                setTextColor(color(when {
                    primary -> R.color.pos_on_primary
                    danger -> R.color.pos_error
                    else -> R.color.pos_on_mint
                }))
                setOnClickListener { action() }
            }
            if (parent === body) parent.addView(btn,-1,-2)
            else parent.addView(btn,LinearLayout.LayoutParams(0,-2,1f).apply {
                marginStart = dp(2); marginEnd = dp(2)
            })
        }
        fun horizontal() = LinearLayout(ctx).also { body.addView(it,-1,-2) }
        fun search(hint: String, old: String, apply: (String) -> Unit) {
            val bar = horizontal()
            val box = EditText(ctx).apply {
                this.hint = hint
                setSingleLine()
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                textSize = 15f
                minHeight = dp(48)
                setText(old)
                isEnabled = !s.busy
            }
            fun go() {
                ctx.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(box.windowToken,0)
                apply(box.text.toString().trim())
            }
            box.setOnEditorActionListener { _, a, _ ->
                if (a == EditorInfo.IME_ACTION_SEARCH) { go(); true } else false
            }
            bar.addView(box,LinearLayout.LayoutParams(0,-2,3f))
            button("Cari",bar) { go() }
        }
        fun pager(page: Int, next: Int?, load: (Int) -> Unit) {
            if (page == 1 && next == null) return
            text("Halaman $page",14,R.color.pos_muted)
            val nav = horizontal()
            if (page > 1) button("Sebelumnya",nav) { load(page-1) }
            if (next != null) button("Berikutnya",nav) { load(next) }
        }
        s.message?.let { text(it,15,R.color.pos_error) }
        val row = s.row
        val draft = s.draft
        when (s.screen) {
            PoScreen.LIST -> {
                val filter = s.filter
                val chips = horizontal()
                button("Semua", chips, filter.status == null) { vm.list(filter.copy(status=null)) }
                for ((key,label) in labels) button(label,chips,filter.status == key) {
                    vm.list(filter.copy(status=key))
                }
                search("Nomor PO",filter.search) { vm.list(filter.copy(search=it)) }
                val filters = horizontal()
                button(filter.supplier?.name ?: "Supplier", filters) { vm.pick(PoScreen.FILTER_SUPPLIER) }
                button("Tanggal",filters) { dates(filter) }
                if (filter.from.isNotBlank() || filter.to.isNotBlank())
                    text("${filter.from.ifBlank { "Awal" }}  –  ${filter.to.ifBlank { "Akhir" }}",14)
                if (filter != PoFilter()) button("Reset filter") { vm.list(PoFilter()) }
                if (s.rows.isEmpty() && !s.busy && s.message == null) text("Belum ada pembelian.")
                for (item in s.rows) {
                    divider()
                    text("${item.purchaseDate}   ·   ${labels[item.status] ?: item.status}",14,R.color.pos_muted)
                    text(item.supplier.name,17)
                    text("${item.totalQty} unit   ·   ${money(item.totalAmount)}")
                    button(item.purchaseNo) { vm.open(item.id) }
                }
                pager(s.page,s.next) { vm.list(filter,it) }
                button("Pembelian baru",dock,true) { vm.edit(null) }
            }
            PoScreen.PRODUCTS, PoScreen.SUPPLIERS, PoScreen.FILTER_SUPPLIER -> {
                val goods = s.screen == PoScreen.PRODUCTS
                search(if (goods) "Cari barang" else "Cari supplier",s.query) { vm.pick(s.screen,it) }
                if (goods && draft != null) button("Pindai produk") { scanner.open() }
                if (s.screen == PoScreen.FILTER_SUPPLIER) button("Semua supplier") {
                    vm.list(s.filter.copy(supplier=null))
                }
                if (!s.busy && s.options.isEmpty() && s.suppliers.isEmpty() && s.message == null)
                    text("Tidak ada hasil.")
                for (it in s.suppliers) button("${it.name}   ·   ${it.code}") {
                    val supplier = PoSupplier(it.id,it.name)
                    if (s.screen == PoScreen.FILTER_SUPPLIER) vm.list(s.filter.copy(supplier=supplier))
                    else if (draft != null) vm.update(draft.copy(supplier=supplier))
                }
                if (draft != null) for (it in s.options) {
                    val existing = draft.lines.find { line -> line.productId == it.id }
                    button("${it.name}   ·   ${it.sku}" + if (existing != null) "   ·   Ubah" else "") {
                        lineEditor(draft,existing ?: PoLine(it.id,it.name,it.sku,it.unit,1,it.costPrice ?: BigDecimal.ZERO))
                    }
                }
                pager(s.pickPage,s.pickNext) { vm.pick(s.screen,s.query,it) }
            }
            PoScreen.EDIT -> if (draft != null) {
                button(draft.supplier?.name ?: "Pilih supplier") { vm.pick(PoScreen.SUPPLIERS) }
                button("${draft.date}   ·   ${draft.invoice.ifBlank { "Faktur & catatan" }}") { metadata(draft) }
                if (draft.note.isNotBlank()) text(draft.note)
                divider()
                text("Barang (${draft.lines.size})",18)
                for (line in draft.lines) {
                    text(line.productName,17)
                    text("${line.qty} ${line.unit} × ${money(line.costPrice)}    ${money(line.amount())}")
                    val actions = horizontal()
                    button("Ubah",actions) { lineEditor(draft,line) }
                    button("Hapus",actions,danger=true) { vm.update(draft.copy(lines=draft.lines-line)) }
                }
                button("+ Tambah barang") { vm.pick(PoScreen.PRODUCTS) }
                text("Total   ${money(draft.amount())}",20,R.color.pos_primary)
                button("Simpan draf",dock,true) { vm.save() }
            }
            PoScreen.DETAIL -> if (row != null) {
                text(row.purchaseNo,19)
                text("${row.purchaseDate}   ·   ${labels[row.status] ?: row.status}",15,R.color.pos_primary)
                text(row.supplier.name,17)
                row.supplierInvoiceNo?.let { text("Faktur   $it") }
                row.note?.let { text(it) }
                row.createdBy?.fullName?.let { text("Dibuat oleh $it",14,R.color.pos_muted) }
                divider()
                for (line in row.items.orEmpty()) {
                    text(line.productName,17)
                    text("${line.qty} ${line.unit} × ${money(line.costPrice)}    ${money(line.amount())}")
                    s.stocks.find { it.id == line.productId }?.let {
                        text("Stok kini ${it.stock}   ·   HPP ${it.costPrice?.let(::money) ?: "—"}",14,R.color.pos_on_mint)
                    }
                }
                divider()
                text("Total   ${money(row.totalAmount)}",20,R.color.pos_primary)
                when (row.status) {
                    "DRAFT" -> {
                        button("Batalkan pembelian",danger=true) { cancelPo(row) }
                        button("Ubah draf",dock) { vm.edit(row) }
                        button("Terima barang",dock,true) {
                            confirm("Terima ${row.purchaseNo}?", "${row.supplier.name}\n${row.totalQty} unit   ·   ${money(row.totalAmount)}\n\nStok dan HPP akan diperbarui.", "Terima") { vm.receive(row) }
                        }
                    }
                    "CANCELLED" -> {
                        text(listOfNotNull(row.cancelledBy?.fullName,row.cancelledAt?.take(16)?.replace('T',' ')).joinToString("   ·   "))
                        row.cancelReason?.let { text(it,15,R.color.pos_error) }
                    }
                    "RECEIVED" -> text(listOfNotNull(row.receivedBy?.fullName,
                        row.receivedAt?.take(16)?.replace('T',' ')).joinToString("   ·   "))
                }
            }
            PoScreen.CHECK -> {
                if (row != null) button("Periksa ${row.purchaseNo}",dock,true) { vm.open(row.id) }
                else if (draft != null) {
                    text(draft.supplier?.name.orEmpty(),17)
                    text("${draft.date}   ${draft.invoice}   ·   ${money(draft.amount())}")
                }
                button("Lihat daftar pembelian") { vm.list(PoFilter()) }
            }
        }
        dock.isVisible = dock.childCount > 0
    }

    private inner class Fields : LinearLayout(requireContext()) {
        init { orientation = VERTICAL; setPadding(dp(22),dp(6),dp(22),0) }
        fun input(label: String, value: String, mode: Int = InputType.TYPE_CLASS_TEXT): EditText {
            addView(TextView(context).apply { text = label; setTextColor(color(R.color.pos_muted)) })
            return EditText(context).apply {
                inputType = mode
                setText(value)
                minHeight = dp(48)
                this@Fields.addView(this,-1,-2)
            }
        }
        fun wrap() = ScrollView(context).apply { addView(this@Fields,-1,-2) }
    }

    private fun dates(filter: PoFilter) {
        val f = Fields()
        val from = f.input("Dari (yyyy-MM-dd)",filter.from)
        val to = f.input("Sampai (yyyy-MM-dd)",filter.to)
        form("Tanggal pembelian","Terapkan",f.wrap()) {
            val change = filter.copy(from=from.text.toString().trim(),to=to.text.toString().trim())
            val e = runCatching { change.checkDates() }.exceptionOrNull()
            if (e != null) { to.error = e.message; false } else { vm.list(change); true }
        }
    }

    private fun metadata(d: PoDraft) {
        val f = Fields()
        val date = f.input("Tanggal (yyyy-MM-dd)",d.date)
        val invoice = f.input("Nomor faktur",d.invoice)
        val note = f.input("Catatan",d.note)
        form("Rincian pembelian","Terapkan",f.wrap()) {
            val day = date.text.toString().trim()
            if (!validPoDate(day)) { date.error = "Periksa tanggal."; false }
            else {
                vm.update(d.copy(date=day,invoice=invoice.text.toString().trim(),note=note.text.toString().trim()))
                true
            }
        }
    }

    private fun lineEditor(d: PoDraft, line: PoLine) {
        val f = Fields()
        val qty = f.input("Jumlah (${line.unit})",line.qty.toString(),InputType.TYPE_CLASS_NUMBER)
        val price = f.input("Harga beli per unit",line.costPrice.stripTrailingZeros().toPlainString(),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        form(line.productName,"Terapkan",f.wrap()) {
            val n = qty.text.toString().toIntOrNull()
            val amount = productPrice(price.text.toString())
            when {
                n == null || n < 1 -> { qty.error = "Minimal 1"; false }
                amount == null -> { price.error = "Periksa harga beli."; false }
                else -> {
                    val entry = line.copy(qty=n,costPrice=amount)
                    vm.update(d.copy(lines=d.lines.filterNot { it.productId == line.productId } + entry))
                    true
                }
            }
        }
    }

    private fun cancelPo(row: Purchase) {
        val f = Fields()
        val reason = f.input("Alasan pembatalan","")
        form("Batalkan ${row.purchaseNo}?", "Lanjut",f.wrap()) {
            val why = reason.text.toString().trim()
            if (why.length !in 5..255) { reason.error = "Isi alasan 5–255 karakter."; false }
            else {
                confirm("Batalkan pembelian?", "${row.purchaseNo}\n${row.supplier.name}\n$why", "Ya, batalkan") {
                    vm.cancel(row,why)
                }
                true
            }
        }
    }
}
