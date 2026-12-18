package com.app.pos.feature.pos.ui

import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.app.pos.feature.master.data.PaymentMethod
import com.app.pos.feature.sales.data.Tender
import com.app.pos.navigation.form
import com.google.android.material.button.MaterialButton

private class Fields(f: Fragment) : LinearLayout(f.requireContext()) {
    private val pad = (20 * resources.displayMetrics.density).toInt()
    init {
        orientation = VERTICAL
        setPadding(pad, 0, pad, pad)
    }
    fun input(label: String, value: String, number: Boolean = false): EditText {
        val box = EditText(context).apply {
            hint = label
            inputType = if (number) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
            filters = arrayOf(InputFilter.LengthFilter(if (number) 15 else 200))
            setText(value)
            selectAll()
        }
        addView(box, -1, -2)
        return box
    }
    fun wrap() = ScrollView(context).apply { addView(this@Fields, -1, -2) }
}

fun Fragment.editLine(line: CartLine, apply: (Int, Long) -> Unit) {
    val fields = Fields(this)
    val qty = fields.input("Jumlah", line.qty.toString(), true)
    fields.addView(TextView(requireContext()).apply { text = "Diskon per unit (Rp)" })
    val off = fields.input("Diskon per unit", line.discount.toString(), true)
    form(line.product.name, "Terapkan", fields.wrap()) {
        val n = qty.text.toString().toIntOrNull()
        val d = off.text.toString().ifBlank { "0" }.toLongOrNull()
        when {
            n == null || n !in 1..line.product.stock -> {
                qty.error = "Masukkan 1 sampai ${line.product.stock}"; false
            }
            d == null || d.toBigDecimal() > line.product.sellingPrice -> {
                off.error = "Periksa diskon"; false
            }
            else -> { apply(n, d); true }
        }
    }
}

fun Fragment.editReceipt(cart: Basket, apply: (Long, String) -> Unit) {
    val fields = Fields(this)
    val off = fields.input("Diskon nota (Rp)", cart.discount.toString(), true)
    val note = fields.input("Catatan", cart.note)
    form("Diskon nota dan catatan", "Terapkan", fields.wrap()) {
        val amount = off.text.toString().ifBlank { "0" }.toLongOrNull()
        if (amount == null) { off.error = "Periksa nominal"; false }
        else { apply(amount, note.text.toString().trim()); true }
    }
}

fun Fragment.addMember(phone: String, apply: (String) -> Unit) {
    val fields = Fields(this)
    val name = fields.input("Nama member", "")
    form("Daftarkan $phone", "Simpan member", fields.wrap()) {
        if (name.text.isBlank()) { name.error = "Nama wajib diisi"; false }
        else { apply(name.text.toString().trim()); true }
    }
}

fun Fragment.editTender(
    methods: List<PaymentMethod>, state: CartState, index: Int?, apply: (List<Tender>) -> Unit
) {
    val bill = state.bill ?: return
    if (methods.isEmpty()) return
    val old = index?.let { state.payments[it] }
    val rest = state.payments.filterIndexed { i, _ -> i != index }
    val due = (bill - rest.sumOf { it.amount }).coerceAtLeast(0)
    val fields = Fields(this)
    val picker = Spinner(requireContext()).apply {
        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, methods.map { it.label })
        setSelection(methods.indexOfFirst { it.code == (old?.method ?: "CASH") }.coerceAtLeast(0))
    }
    fields.addView(picker, -1, -2)
    val amount = fields.input("Nominal (Rp)", old?.amount?.toString().orEmpty(), true)
    val choices = LinearLayout(requireContext())
    val quick = HorizontalScrollView(requireContext()).apply { addView(choices) }
    fields.addView(quick, -1, -2)
    val ref = fields.input("Nomor referensi", old?.referenceNo.orEmpty())
    fun refresh() {
        val cash = methods[picker.selectedItemPosition].code == "CASH"
        ref.isVisible = !cash
        choices.removeAllViews()
        val steps = if (cash) listOf(5000L, 10000L, 50000L, 100000L) else emptyList()
        (listOf(due) + steps.map { roundCash(due, it) }).distinct().filter { it > 0 }.forEach { n ->
            choices.addView(MaterialButton(requireContext()).apply {
                text = if (n == due) "Uang pas" else rupiah(n)
                isAllCaps = false
                setOnClickListener { amount.setText(n.toString()) }
            })
        }
    }
    picker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) = refresh()
    }
    refresh()
    form("Sisa ${rupiah(due)}", "Terapkan", fields.wrap()) {
        val code = methods[picker.selectedItemPosition].code
        val n = amount.text.toString().toLongOrNull()
        val reference = ref.text.toString().trim()
        when {
            n == null || n <= 0 -> { amount.error = "Isi nominal"; false }
            code != "CASH" && reference.isEmpty() -> { ref.error = "Isi referensi"; false }
            else -> {
                val item = Tender(code, n, reference.takeIf { code != "CASH" })
                val next = state.payments.toMutableList()
                if (index == null) next.add(item) else next[index] = item
                try { apply(next); true }
                catch (e: IllegalArgumentException) { amount.error = e.message; false }
            }
        }
    }
}
