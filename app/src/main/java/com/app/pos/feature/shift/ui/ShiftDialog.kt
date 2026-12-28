package com.app.pos.feature.shift.ui

import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.app.pos.R
import com.app.pos.databinding.DialogShiftCashBinding
import com.app.pos.databinding.SheetCloseShiftBinding
import com.app.pos.feature.home.ui.HomeState
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.shift.data.ShiftInfo
import com.app.pos.feature.shift.data.canRunShift
import com.app.pos.feature.shift.data.shiftMoney
import com.app.pos.navigation.form
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.math.BigDecimal

fun Fragment.showShiftCash(vm: HomeViewModel, shift: ShiftInfo?) {
    if (shift != null) {
        showCloseSheet(vm, shift)
        return
    }

    val d = DialogShiftCashBinding.inflate(layoutInflater)
    d.cash100.setOnClickListener { d.cashAmount.setText("100000") }
    d.cash200.setOnClickListener { d.cashAmount.setText("200000") }
    d.cash300.setOnClickListener { d.cashAmount.setText("300000") }
    d.cashAmount.doAfterTextChanged {
        d.amountBox.error = null
        val value = it.toString().toLongOrNull()
        d.cashPreview.text = value?.let { amount -> shiftMoney(amount.toBigDecimal()) }.orEmpty()
    }
    form("Buka shift", "Lanjut", d.root) {
        val amount = d.cashAmount.text.toString().toLongOrNull()
        val note = d.cashNote.text.toString().trim()
        if (amount == null || amount < 0) {
            d.amountBox.error = "Masukkan nominal minimal 0."
            false
        } else {
            MaterialAlertDialogBuilder(requireContext()).setTitle("Buka shift?")
                .setMessage("Modal awal  ${shiftMoney(amount.toBigDecimal())}")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Buka shift") { _, _ -> vm.submitShift(null, amount, note) }
                .show().untilViewEnds(this)
            true
        }
    }
}

internal fun HomeState.canConfirmClose(info: ShiftInfo): Boolean {
    val staff = user ?: return false
    return staff.canRunShift() && reviewed && !busy && !needsCheck &&
            !shiftCheckRequired && !restoreSession && leave == null && shift == info &&
            info.status == "OPEN" && info.id > 0 && info.cashier?.id == staff.id &&
            info.expected() != null
}

internal fun cashDifferenceText(amount: Long, expected: BigDecimal): String {
    val diff = amount.toBigDecimal() - expected
    return when (diff.signum()) {
        -1 -> "Kurang ${shiftMoney(diff.abs())}"
        1 -> "Lebih ${shiftMoney(diff)}"
        else -> "Pas · Selisih Rp0"
    }
}

private fun Fragment.showCloseSheet(vm: HomeViewModel, info: ShiftInfo) {
    if (!vm.state.value.canConfirmClose(info)) return
    val expected = info.expected() ?: return
    val summary = info.summary
    val d = SheetCloseShiftBinding.inflate(layoutInflater)
    val sheet = BottomSheetDialog(requireContext())
    d.closeNumber.text = info.shiftNo
    d.closeSales.text = shiftMoney(summary?.totalSales)
    d.closeCounts.text = summary?.let {
        "${it.totalTransactions} transaksi   ·   ${it.voidTransactions} void"
    } ?: "Rekap transaksi belum tersedia"
    d.closeOpening.text = shiftMoney(info.openingCash)
    d.closeCash.text = shiftMoney(summary?.cashSales)
    d.closeNonCash.text = shiftMoney(summary?.nonCashSales)
    d.closeExpected.text = shiftMoney(expected)

    d.physicalCash.doAfterTextChanged {
        d.physicalBox.error = null
        val amount = it.toString().toLongOrNull()
        val valid = amount != null && amount >= 0
        d.checkCash.isEnabled = valid
        if (amount == null || amount < 0) {
            d.difference.text = ""
            return@doAfterTextChanged
        }
        val color = when (amount.toBigDecimal().compareTo(expected)) {
            -1 -> R.color.pos_error
            1 -> R.color.pos_warning
            else -> R.color.pos_success
        }
        d.difference.setTextColor(ContextCompat.getColor(requireContext(), color))
        d.difference.text = cashDifferenceText(amount, expected)
    }
    d.cancelClose.setOnClickListener { sheet.dismiss() }
    d.checkCash.setOnClickListener {
        val amount = d.physicalCash.text.toString().toLongOrNull()
        if (amount == null || amount < 0) {
            d.physicalBox.error = "Masukkan nominal minimal 0."
            return@setOnClickListener
        }
        val note = d.closeNote.text.toString().trim()
        val message = listOf(
            info.shiftNo,
            "Kas seharusnya  ${shiftMoney(expected)}",
            "Uang fisik  ${shiftMoney(amount.toBigDecimal())}",
            cashDifferenceText(amount, expected)
        ).joinToString("\n")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Tutup shift?")
            .setMessage(message)
            .setNegativeButton("Kembali", null)
            .setPositiveButton("Tutup shift") { _, _ ->
                if (sheet.isShowing && vm.state.value.canConfirmClose(info)) {
                    d.checkCash.isEnabled = false
                    vm.submitShift(info, amount, note)
                    sheet.dismiss()
                } else if (sheet.isShowing) {
                    d.physicalBox.error = "Status shift berubah. Buka ulang rekap."
                }
            }.show().untilViewEnds(this)
    }

    sheet.setContentView(d.root)
    sheet.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    sheet.untilViewEnds(this)
    sheet.show()
    sheet.behavior.skipCollapsed = true
    sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
}
