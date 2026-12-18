package com.app.pos.feature.shift.ui

import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.app.pos.databinding.DialogShiftCashBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.shift.data.*
import com.app.pos.navigation.form
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.dialog.MaterialAlertDialogBuilder

fun Fragment.showShiftCash(vm: HomeViewModel, shift: ShiftInfo?) {
    val d = DialogShiftCashBinding.inflate(layoutInflater)
    val closing = shift != null
    val expected = shift?.expected()
    if (closing && expected == null) return
    val action = if (closing) "Tutup shift" else "Buka shift"
    d.amountBox.hint = if (closing) "Uang fisik di laci" else "Modal awal"
    d.presets.isVisible = !closing
    d.cash100.setOnClickListener { d.cashAmount.setText("100000") }
    d.cash200.setOnClickListener { d.cashAmount.setText("200000") }
    d.cash300.setOnClickListener { d.cashAmount.setText("300000") }
    d.cashAmount.doAfterTextChanged {
        d.amountBox.error = null
        val n = it.toString().toLongOrNull()?.toBigDecimal()
        d.cashPreview.text = when {
            n == null -> ""
            expected != null -> "Selisih  ${shiftMoney(n - expected)}"
            else -> shiftMoney(n)
        }
    }
    form(action, "Lanjut", d.root) {
        val amount = d.cashAmount.text.toString().toLongOrNull()
        val note = d.cashNote.text.toString().trim()
        if (amount == null || amount < 0) {
            d.amountBox.error = "Masukkan nominal minimal 0."
            false
        } else {
            val cash = amount.toBigDecimal()
            val text = if (shift == null || expected == null) "Modal awal  ${shiftMoney(cash)}"
            else "${shift.shiftNo}\nKas seharusnya  ${shiftMoney(expected)}\n" +
                    "Uang fisik  ${shiftMoney(cash)}\nSelisih  ${shiftMoney(cash - expected)}"
            MaterialAlertDialogBuilder(requireContext()).setTitle("$action?")
                .setMessage(text).setNegativeButton("Batal", null)
                .setPositiveButton(action) { _, _ -> vm.submitShift(shift, amount, note) }
                .show().untilViewEnds(this)
            true
        }
    }
}
