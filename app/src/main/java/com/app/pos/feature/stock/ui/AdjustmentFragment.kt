package com.app.pos.feature.stock.ui

import com.app.pos.feature.scanner.Scanner
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentAdjustmentBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.stock.data.*
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AdjustmentFragment : Fragment(R.layout.fragment_adjustment) {
    private val vm: AdjustmentViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val scanner = Scanner(this) { code ->
        if (vm.state.value.step == CountStep.PICK && !vm.state.value.busy) {
            vm.pick(code, byCode = true)
        }
    }

    private fun hideKeyboard() {
        view?.findFocus()?.clearFocus()
        requireContext().getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(view?.windowToken, 0)
    }

    private fun confirm(title: String, message: String, action: String, yes: () -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setMessage(message)
            .setNegativeButton("Kembali", null).setPositiveButton(action) { _, _ -> yes() }
            .show().untilViewEnds(this)
    }

    private fun leave() {
        if (findNavController().currentDestination?.id == R.id.adjustment) findNavController().navigateUp()
    }

    private fun back() {
        val s = vm.state.value
        if (s.busy) return
        hideKeyboard()
        when (s.step) {
            CountStep.EDIT -> if (s.draft.rows.isEmpty() && s.draft.note.isEmpty()) leave()
            else confirm("Buang opname?", "Perubahan belum disimpan.", "Buang") { leave() }
            CountStep.DONE, CountStep.CHECK -> leave()
            else -> vm.back()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val s = vm.state.value
        outState.putBoolean("checkHistory", (s.step == CountStep.REVIEW && s.busy) ||
                s.step == CountStep.CHECK || s.step == CountStep.DONE)
        super.onSaveInstanceState(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user ?: return goRoot(R.id.splash)
        if (!user.canMakeCount()) { leave(); return }
        vm.start(user, savedInstanceState?.getBoolean("checkHistory") == true)
        val b = FragmentAdjustmentBinding.bind(view)
        val adapter = StockAdapter()
        b.countRows.layoutManager = LinearLayoutManager(requireContext())
        b.countRows.adapter = adapter
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        b.countBack.setOnClickListener { back() }
        b.addLine.setOnClickListener { vm.pick() }
        b.noteButton.setOnClickListener {
            val text = EditText(requireContext()).apply {
                hint = "Rak A"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setText(vm.state.value.draft.note)
            }
            form("Catatan opname", "Terapkan", text) { vm.note(text.text.toString()); true }
        }
        fun search(exact: Boolean) {
            hideKeyboard()
            vm.pick(b.countSearch.text.toString(), byCode = exact)
        }
        b.findName.setOnClickListener { search(false) }
        b.scanCount.setOnClickListener { scanner.open() }
        b.findCode.setOnClickListener { search(true) }
        b.countSearch.setOnEditorActionListener { _, action, _ ->
            action == EditorInfo.IME_ACTION_SEARCH && b.findName.performClick()
        }
        b.countPrev.setOnClickListener {
            val s = vm.state.value
            if (s.page > 1) vm.pick(s.query, s.page - 1)
        }
        b.countNext.setOnClickListener {
            val s = vm.state.value
            s.next?.let { vm.pick(s.query, it) }
        }
        var bindingText = false
        fun copyInput() {
            if (!bindingText) vm.input(b.actualQty.text.toString(), b.countReason.text.toString())
        }
        b.actualQty.doAfterTextChanged { copyInput() }
        b.countReason.doAfterTextChanged { copyInput() }
        b.deleteLine.setOnClickListener {
            confirm("Hapus dari daftar?", vm.state.value.product?.name.orEmpty(), "Hapus") {
                hideKeyboard()
                vm.remove()
            }
        }
        b.countAction.setOnClickListener {
            val s = vm.state.value
            if (s.busy) return@setOnClickListener
            hideKeyboard()
            when (s.step) {
                CountStep.INPUT -> vm.applyLine()
                CountStep.EDIT -> vm.review()
                CountStep.REVIEW -> confirm("Simpan opname?",
                    "${s.draft.changed} dari ${s.draft.rows.size} produk berbeda. Stok akan mengikuti jumlah fisik.",
                    "Simpan") { vm.submit() }
                CountStep.DONE, CountStep.CHECK -> leave()
                CountStep.PICK -> Unit
            }
        }

        var lastStep: CountStep? = null
        var lastPage = 0
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.login)
            val input = s.step == CountStep.INPUT
            val pick = s.step == CountStep.PICK
            val edit = s.step == CountStep.EDIT
            val done = s.step == CountStep.DONE
            val check = s.step == CountStep.CHECK
            b.countBusy.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.countBack.isEnabled = !s.busy
            b.countTitle.text = when (s.step) {
                CountStep.EDIT -> "Opname baru"
                CountStep.PICK -> "Pilih produk"
                CountStep.INPUT -> "Hitung fisik"
                CountStep.REVIEW -> "Tinjau opname"
                CountStep.DONE -> "Opname tersimpan"
                CountStep.CHECK -> "Periksa opname"
            }
            b.countSummary.isVisible = !input && !pick && (!check || s.draft.rows.isNotEmpty())
            b.countSummary.text = when {
                done -> s.result?.let { "${it.adjustmentNo}\n${it.itemCount} produk  ·  Selisih ${it.totalDifference.signedQty()}" }
                edit && s.draft.rows.isEmpty() -> "Belum ada produk"
                else -> "${s.draft.rows.size} produk  ·  ${s.draft.changed} berbeda\nSelisih total  ${s.draft.difference}"
            }
            val message = s.message ?: when {
                s.busy && s.step == CountStep.REVIEW -> "Memeriksa dan menyimpan opname…"
                pick && !s.busy && s.options.isEmpty() -> "Produk tidak ditemukan."
                else -> null
            }
            b.countMessage.isVisible = message != null
            b.countMessage.text = message
            val tone = if (s.message != null && !(done && s.message.contains("Mutasi cocok"))) R.color.pos_error else R.color.pos_muted
            b.countMessage.setTextColor(ContextCompat.getColor(requireContext(), tone))
            b.editActions.isVisible = edit
            b.addLine.isEnabled = !s.busy && s.draft.rows.size < 500
            b.noteButton.isEnabled = !s.busy
            b.countNote.text = s.result?.note ?: s.draft.note
            b.countNote.isVisible = !pick && !input && b.countNote.text.isNotBlank()
            b.finder.isVisible = pick
            b.countInput.isVisible = input
            b.countRows.isVisible = !input
            b.countDock.isVisible = !pick
            b.countAction.isEnabled = !s.busy && (!edit || s.draft.rows.isNotEmpty())
            b.countAction.text = when (s.step) {
                CountStep.INPUT -> "Terapkan"
                CountStep.REVIEW -> "Simpan opname"
                CountStep.DONE, CountStep.CHECK -> "Lihat riwayat"
                else -> "Tinjau"
            }
            b.pickerPages.isVisible = pick && (s.page > 1 || s.next != null)
            b.countPrev.isEnabled = !s.busy && s.page > 1
            b.countNext.isEnabled = !s.busy && s.next != null
            b.countPage.text = s.page.toString()
            b.findName.isEnabled = !s.busy
            b.scanCount.isEnabled = !s.busy
            b.findCode.isEnabled = !s.busy
            b.countSearch.isEnabled = !s.busy
            if (pick && (lastStep != s.step || s.busy)) b.countSearch.setText(s.query)
            if (input) {
                val product = s.product ?: return@render
                b.itemName.text = product.name
                b.systemQty.text = "${product.sku}  ·  Sistem ${product.stock} ${product.unit}"
                b.deleteLine.isVisible = s.draft.rows.any { it.productId == product.id }
                if (lastStep != s.step) {
                    bindingText = true
                    b.actualQty.setText(s.qty)
                    b.countReason.setText(s.reason)
                    bindingText = false
                    b.countInput.scrollTo(0, 0)
                }
                val value = s.qty.toIntOrNull()?.takeIf { it >= 0 }
                b.difference.text = if (value == null) "Selisih  —" else "Selisih  ${(value-product.stock).signedQty()}"
            } else {
                adapter.replace(rows(s, user.canSeeStock()))
                if (lastStep != s.step || lastPage != s.page || pick) b.countRows.scrollToPosition(0)
            }
            lastStep = s.step
            lastPage = s.page
        }
    }

    private fun rows(s: AdjustmentState, verify: Boolean): List<StockRow> {
        if (s.step == CountStep.PICK) {
            val used = s.draft.rows.map { it.productId }.toSet()
            return s.options.map { p ->
                StockRow(p.name, "${p.stock} ${p.unit}", p.sku,
                    if (p.id in used) "Ubah hitungan  ›" else "Pilih  ›") {
                    hideKeyboard()
                    vm.select(p.id)
                }
            }
        }
        if (s.step == CountStep.DONE) return s.result?.items.orEmpty().map { line ->
            StockRow(line.productName, line.difference.signedQty(),
                "Sistem ${line.systemQty}  →  Fisik ${line.actualQty}" + (line.reason?.let { "\n$it" } ?: ""),
                if (verify) "Cek mutasi  ›" else "",
                click = if (verify) ({ vm.verify(line) }) else null)
        }
        val edit = s.step == CountStep.EDIT
        return s.draft.rows.map { line ->
            StockRow(line.name, line.delta.signedQty(),
                "${line.sku}  ·  Sistem ${line.systemQty}  →  Fisik ${line.actualQty}" +
                        if (line.reason.isBlank()) "" else "\n${line.reason}",
                if (edit) "Ubah  ›" else "",
                if (line.delta == 0) R.color.pos_on_mint else R.color.pos_warning,
                if (line.delta == 0) R.color.pos_mint else R.color.pos_warning_bg,
                if (edit) ({ vm.select(line.productId) }) else null)
        }
    }
}
