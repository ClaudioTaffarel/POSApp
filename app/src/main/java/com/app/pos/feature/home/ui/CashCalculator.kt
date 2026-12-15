package com.app.pos.feature.home.ui

import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.app.pos.databinding.DialogChangeBinding
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.NumberFormat
import java.util.Locale

fun cashResult(total: Long, paid: Long): String {
    val rupiah = NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID"))
    if (total <= 0 || paid < 0) return "Periksa nominal."
    return when {
        paid < total -> "Kurang Rp${rupiah.format(total - paid)}"
        paid == total -> "Uang pas"
        else -> "Kembalian Rp${rupiah.format(paid - total)}"
    }
}

fun Fragment.showCalculator() {
    val b = DialogChangeBinding.inflate(layoutInflater)
    fun calculate() {
        val total = b.etTotal.text.toString().toLongOrNull()
        val paid = b.etPaid.text.toString().toLongOrNull()
        b.tvResult.text = if (total == null || paid == null) "" else cashResult(total, paid)
    }
    b.etTotal.doAfterTextChanged { calculate() }
    b.etPaid.doAfterTextChanged { calculate() }
    b.btnExact.setOnClickListener { b.etPaid.setText(b.etTotal.text.toString()) }
    MaterialAlertDialogBuilder(requireContext()).setTitle("Hitung kembalian")
        .setView(b.root).setPositiveButton("Tutup", null).show().untilViewEnds(this)
}
