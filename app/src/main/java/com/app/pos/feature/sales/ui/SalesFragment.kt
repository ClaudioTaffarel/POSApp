package com.app.pos.feature.sales.ui

import android.content.Intent
import com.app.pos.feature.printer.ui.PrinterMenu
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentSalesBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.sales.data.*
import com.app.pos.feature.shift.data.canRunShift
import com.app.pos.feature.shift.data.shiftMoney
import com.app.pos.navigation.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.*

class SalesFragment : Fragment(R.layout.fragment_sales) {
    private val vm: SalesViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val printer = PrinterMenu(this) {
        home.state.value.user?.takeIf {
            it.role in setOf("ADMIN", "SUPERVISOR", "CASHIER") && "SALES_HISTORY" in it.menus
        }?.id
    }
    private var initialPrint = true
    private val statuses = listOf(null, "COMPLETED", "VOID")
    private fun money(n: Long) = shiftMoney(n.toBigDecimal())
    private fun date(s: String) = s.take(19).replace('T',' ')

    private fun confirm(text: String, found: Boolean) {
        MaterialAlertDialogBuilder(requireContext()).setTitle("Konfirmasi pemeriksaan")
            .setMessage(text).setNegativeButton("Batal", null)
            .setPositiveButton("Konfirmasi") { _, _ -> vm.resolve(found) }
            .show().untilViewEnds(this)
    }

    private fun askVoid(row: Invoice) {
        val ctx = requireContext()
        val margin = (24 * resources.displayMetrics.density).toInt()
        val reason = EditText(ctx).apply {
            hint = "Alasan void"
            minLines = 2
            maxLines = 5
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val box = LinearLayout(ctx).apply {
            setPadding(margin, 0, margin, 0)
            addView(reason, -1, -2)
        }
        form("Void transaksi", "Lanjut", box) {
            val text = reason.text.toString().trim()
            if (!text.validVoidReason()) {
                reason.error = "Isi alasan 5–255 karakter."
                false
            } else {
                val dialog = MaterialAlertDialogBuilder(ctx)
                    .setTitle("Batalkan transaksi ini?")
                    .setMessage("${row.invoiceNo}\n${row.cashier?.fullName.orEmpty()}  ·  ${money(row.grandTotal)}\n\n$text")
                    .setNegativeButton("Kembali", null)
                    .setPositiveButton("Ya, void") { _, _ -> vm.voidSale(row, text) }
                    .show()
                dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                    .setTextColor(ContextCompat.getColor(ctx, R.color.pos_error))
                dialog.untilViewEnds(this)
                true
            }
        }
    }

    private fun back() {
        val s = vm.state.value
        if (s.busy) return
        if (s.detail != null && s.opened) vm.backToList()
        else findNavController().navigateUp()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (savedInstanceState != null) initialPrint = false
        val h = home.state.value
        val user = h.user ?: return goRoot(R.id.splash)
        if ("SALES_HISTORY" !in user.menus) { findNavController().navigateUp(); return }
        val b = FragmentSalesBinding.bind(view)
        val nav = findNavController()
        val fromCart = nav.previousBackStackEntry?.destination?.id == R.id.cart
        home.refreshOnReturn = true
        vm.start(user, h.shift?.id, arguments?.getLong("saleId") ?: 0)
        b.backSales.setOnClickListener { back() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        b.salesStatus.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item,
            listOf("Semua status", "Selesai", "Void"))
        b.salesQuery.setText(vm.state.value.query)
        b.salesStatus.setSelection(statuses.indexOf(vm.state.value.status).coerceAtLeast(0))
        b.currentShiftOnly.isChecked = vm.state.value.shift != null
        b.searchSales.setOnClickListener {
            requireContext().getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            vm.history(b.salesQuery.text.toString(), statuses.getOrNull(b.salesStatus.selectedItemPosition),
                vm.activeShift.takeIf { b.currentShiftOnly.isChecked })
        }
        b.salesQuery.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) { b.searchSales.performClick(); true } else false
        }
        b.reloadSales.setOnClickListener {
            val s = vm.state.value
            val id = s.detail?.id ?: s.createdId
            if (id > 0) vm.open(id, s.ticket != null || s.detail == null) else vm.history(s.query, s.status, s.shift, s.page)
        }
        val keys = MenuRouter.menuFor(user)
        b.tabs.showTabs(keys, if ("SALES_HISTORY" in keys) "SALES_HISTORY" else "POS") { key ->
            if (!vm.state.value.busy && key != "SALES_HISTORY" && nav.currentDestination?.id == R.id.sales) {
                home.tab = if (key == "PRODUCT") "POS" else key
                nav.popBackStack(R.id.home, false)
                if (key == "PRODUCT" && nav.currentDestination?.id == R.id.home) nav.navigate(R.id.productList)
            }
            false
        }
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.login)
            if (nav.currentDestination?.id != R.id.sales) return@render
            val resolved = s.resolvedId
            if (resolved != null && !s.busy) {
                if (resolved == 0L) nav.navigateUp()
                else {
                    home.tab = "POS"
                    nav.navigate(R.id.sales, Bundle().apply { putLong("saleId", resolved) },
                        NavOptions.Builder().setPopUpTo(R.id.home, false).build())
                }
                return@render
            }
            val list = s.detail == null && s.createdId == 0L
            b.salesTitle.text = when {
                list -> "Riwayat transaksi"
                s.ticket != null -> "Struk"
                else -> "Detail transaksi"
            }
            b.salesFilters.isVisible = list
            b.currentShiftOnly.isVisible = vm.activeShift != null && s.pending == null
            b.salesNav.isVisible = list && !fromCart && s.pending == null
            b.salesLoading.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.searchSales.isEnabled = !s.busy
            b.reloadSales.isEnabled = !s.busy
            b.salesStatus.isEnabled = !s.busy
            b.salesQuery.isEnabled = !s.busy
            b.currentShiftOnly.isEnabled = !s.busy
            b.salesError.text = s.error
            b.salesError.isVisible = s.error != null
            val pending = s.pending
            val message = when {
                pending != null -> {
                    val time = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date(pending.startedAt))
                    "Periksa penjualan $time\nShift #${pending.shiftId}  ·  ${money(pending.total)}\n" +
                            pending.draft.items.joinToString("  ·  ") { "Produk #${it.productId} × ${it.qty}" } +
                            "\n" + pending.draft.payments.orEmpty().joinToString("  ·  ") { "${it.method} ${money(it.amount)}" }
                }
                s.createdId > 0 && s.detail?.status == "COMPLETED" && arguments?.getString("invoice") != null ->
                    "Transaksi tersimpan  ·  ${arguments?.getString("invoice")}\nKembalian  ${money(requireArguments().getLong("change"))}"
                else -> null
            }
            b.salesMessage.text = message
            b.salesMessage.isVisible = message != null
            val canSell = user.canRunShift() && h.shift?.status == "OPEN" && h.shift.cashier?.id == user.id
            draw(b, s, canSell)
            // Hanya navigasi dari transaksi baru yang membawa invoice dan saleId.
            if (initialPrint && !s.busy && s.createdId > 0L) {
                initialPrint = false
                val ticket = s.ticket
                if (ticket != null && ticket.status == "COMPLETED" && s.detail?.id == s.createdId &&
                    ticket.invoiceNo == arguments?.getString("invoice") && s.pending == null) {
                    printer.print(ticket, reprint = false, auto = true)
                }
            }
            if (!s.busy) b.salesScroll.scrollTo(0, 0)
        }
    }

    private fun draw(b: FragmentSalesBinding, s: SalesState, canSell: Boolean) {
        val body = b.salesBody
        val ctx = requireContext()
        body.removeAllViews()
        b.salesActions.removeAllViews()
        fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
        fun color(id: Int) = ContextCompat.getColor(ctx, id)
        fun line(value: String, size: Int = 15, ink: Int = R.color.pos_text) {
            body.addView(TextView(ctx).apply {
                text = value
                textSize = size.toFloat()
                setTextColor(color(ink))
                if (size >= 17) setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(6), 0, dp(6))
            }, -1, -2)
        }
        fun button(label: String, bottom: Boolean = false, danger: Boolean = false, action: () -> Unit) {
            val v = MaterialButton(ctx).apply {
                text = label
                isEnabled = !s.busy
                isAllCaps = false
                minHeight = dp(48)
                cornerRadius = dp(14)
                if (!bottom) {
                    backgroundTintList = ColorStateList.valueOf(color(if (danger) R.color.pos_error_bg else R.color.pos_selected))
                    setTextColor(color(if (danger) R.color.pos_error else R.color.pos_on_mint))
                }
                setOnClickListener { action() }
            }
            if (bottom) b.salesActions.addView(v, LinearLayout.LayoutParams(0,-2,1f).apply {
                marginStart = dp(3); marginEnd = dp(3)
            }) else body.addView(v, -1, -2)
        }
        val row = s.detail
        val pending = s.pending
        if (row == null && s.createdId == 0L) {
            if (pending == null) button("Printer struk") { printer.settings() }
            if (s.query.isNotEmpty() && s.pending == null && s.shift == null && s.status == null)
                button("Buka invoice persis") { vm.exact(s.query) }
            if (s.rows.isEmpty() && !s.busy && s.error == null) line("Belum ada transaksi.")
            for (sale in s.rows) {
                val info = listOfNotNull(date(sale.saleDate), sale.cashier?.fullName,
                    sale.statusLabel ?: sale.status).joinToString("  ·  ")
                val item = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    minimumHeight = dp(72)
                    setPadding(dp(4), dp(13), dp(4), dp(13))
                    isFocusable = true
                    setOnClickListener { vm.open(sale.id) }
                    isEnabled = !s.busy
                }
                item.addView(TextView(ctx).apply {
                    text = "${sale.invoiceNo}    ${money(sale.grandTotal)}"
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(color(R.color.pos_on_mint))
                })
                item.addView(TextView(ctx).apply {
                    text = info
                    textSize = 14f
                    setPadding(0, dp(5), 0, 0)
                    setTextColor(color(R.color.pos_muted))
                })
                body.addView(item,-1,-2)
                body.addView(View(ctx).apply { setBackgroundColor(color(R.color.pos_divider)) }, -1, dp(1))
            }
            if (s.page > 1 || s.next != null) line("Halaman ${s.page}", 14, R.color.pos_muted)
            if (s.page > 1) button("Sebelumnya",true) { vm.history(s.query,s.status,s.shift,s.page-1) }
            s.next?.let { next -> button("Berikutnya",true) { vm.history(s.query,s.status,s.shift,next) } }
            if (pending != null && s.opened && s.next == null && s.query.isBlank() && s.status == null && s.error == null)
                button("Tidak tercatat") {
                    confirm("Sudah cek semua halaman, waktu dan nominal bersama supervisor? " +
                            "Lanjutkan hanya jika dipastikan belum tersimpan. Tidak ada pengiriman otomatis.", false)
                }
        } else if (row != null) {
            val receipt = s.ticket
            if (receipt == null) {
                line(row.invoiceNo,19)
                line("${date(row.saleDate)}  ·  ${row.statusLabel ?: row.status}",14,R.color.pos_muted)
                line(listOfNotNull(row.cashier?.fullName, row.shift?.name, row.customer?.name).joinToString("  ·  "))
                for (it in row.items.orEmpty()) {
                    line(it.productName,17)
                    line("${it.qty} × ${money(it.unitPrice)}    ·    ${money(it.subtotal)}")
                }
                line("Subtotal   ${money(row.subtotal)}\nDiskon   ${money(row.totalDiscount)}\nPPN   ${money(row.taxAmount)}")
                line("Total   ${money(row.grandTotal)}",22,R.color.pos_primary)
                for (p in row.payments.orEmpty()) line("${p.method}    ${money(p.amount)}")
                line("Kembalian   ${money(row.changeAmount)}",17)
                if (row.customer != null) line("Poin    ${row.pointsEarned}")
                row.note?.takeIf { it.isNotBlank() }?.let { line(it) }
                if (row.status == "VOID") {
                    line("VOID", 17, R.color.pos_error)
                    row.voidReason?.let { line(it) }
                    val who = listOfNotNull(row.voidedBy?.fullName, row.voidedAt?.let { date(it) })
                    if (who.isNotEmpty()) line(who.joinToString("  ·  "), 14, R.color.pos_muted)
                }
                if (s.reviewAllowed) {
                    // Nilai invoice asli. Jangan menjumlahkan laba dari transaksi VOID.
                    if (row.status == "COMPLETED") {
                        row.totalCost?.let { line("Total HPP   ${money(it)}") }
                        row.grossProfit?.let { line("Laba kotor   ${money(it)}") }
                    }
                    val shift = s.audit
                    if (shift != null) {
                        val status = if (shift.status == "OPEN") "Terbuka" else "Ditutup"
                        line("Shift ${shift.shiftNo}  ·  $status", 16, R.color.pos_on_mint)
                        shift.summary?.let {
                            line("Void   ${it.voidTransactions}     Kas seharusnya   ${shiftMoney(shift.expected())}", 14)
                        }
                        if (row.status == "COMPLETED" && shift.status == "OPEN")
                            button("Void transaksi", danger = true) { askVoid(row) }
                    } else if (!s.busy) {
                        button("Periksa status") { vm.open(row.id) }
                    }
                }
                if (pending != null) {
                    if (pending.matches(row)) button("Konfirmasi invoice cocok") {
                        confirm("Cocokkan waktu dan barang dengan pembeli. Ini transaksi yang sama dengan ${row.invoiceNo}?", true)
                    } else line("Rincian berbeda dari transaksi yang diperiksa.",15,R.color.pos_error)
                }
                button("Lihat struk",true) { vm.open(row.id,true) }
            } else {
                val printText = if (row.status == "VOID" && !receipt.receiptText.contains("VOID", ignoreCase = true))
                    "VOID\n" + receipt.receiptText else receipt.receiptText
                val paper = TextView(ctx).apply {
                    typeface = Typeface.MONOSPACE
                    textSize = 14f
                    text = printText
                    setTextColor(color(R.color.pos_text))
                    setPadding(0,dp(16),0,dp(16))
                    setTextIsSelectable(true)
                }
                body.addView(HorizontalScrollView(ctx).apply { addView(paper) }, -1,-2)
                val copy = s.createdId != row.id || arguments?.getString("invoice") != row.invoiceNo
                button("Pratinjau 58 mm") { printer.preview(receipt, copy) }
                if (pending == null) {
                    button(if (copy) "Cetak ulang" else "Cetak struk") { printer.print(receipt, copy) }
                    button("Printer struk") { printer.settings() }
                }
                button("Bagikan",true) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT,printText)
                    }
                    startActivity(Intent.createChooser(send,"Bagikan struk"))
                }
                if (pending == null && canSell) button("Transaksi baru",true) {
                    val nav = findNavController()
                    if (nav.currentDestination?.id == R.id.sales)
                        nav.navigate(R.id.cart,null,NavOptions.Builder().setPopUpTo(R.id.home,false).build())
                }
                button("Detail transaksi") { vm.open(row.id) }
            }
            if (s.createdId > 0) button("Riwayat transaksi") { vm.history() }
        } else if (!s.busy) {
            button("Muat ulang struk") { vm.open(s.createdId,true) }
            button("Riwayat transaksi") { vm.history() }
        }
        b.salesActions.isVisible = b.salesActions.childCount > 0
    }
}
