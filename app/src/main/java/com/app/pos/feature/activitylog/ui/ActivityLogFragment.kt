package com.app.pos.feature.activitylog.ui

import android.app.DatePickerDialog
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentActivityLogBinding
import com.app.pos.feature.activitylog.data.*
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.report.data.ReportDates
import com.app.pos.navigation.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

class ActivityLogFragment : Fragment(R.layout.fragment_activity_log) {
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val vm: ActivityLogViewModel by viewModels { posFactory() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user ?: return goRoot(R.id.splash)
        if (!user.canReadLogs()) return goRoot(R.id.home)
        val b = FragmentActivityLogBinding.bind(view)
        vm.start(user)
        bindChildTabs(b.tabs,home,user,R.id.activityLog)
        b.goBack.setOnClickListener { findNavController().navigateUp() }
        b.filters.setOnClickListener { showFilters(vm.state.value.filter) }
        b.clear.setOnClickListener { vm.load(LogFilter()) }
        b.reload.setOnClickListener { vm.load(page = vm.state.value.page) }
        b.prev.setOnClickListener { vm.load(page = vm.state.value.page - 1) }
        b.next.setOnClickListener { vm.load(page = vm.state.value.page + 1) }

        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.splash)
            if (s.denied) {
                Toast.makeText(requireContext(),"Akses log ditolak.",Toast.LENGTH_SHORT).show()
                home.load(force = true)
                findNavController().navigateUp()
                return@render
            }
            b.busy.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            listOf(b.filters,b.clear,b.reload).forEach { it.isEnabled = !s.busy }
            b.message.text = s.error
            b.message.isVisible = s.error != null
            b.filters.text = if (s.filter == LogFilter()) "Filter" else "Filter •"
            val result = s.result
            b.summary.text = listOfNotNull(s.filter.action, s.filter.userId?.let { "ID $it" },
                s.filter.from?.let { "Dari $it" }, s.filter.to?.let { "Sampai $it" },
                result?.let { if (it.entries.isEmpty()) "Tidak ada aktivitas."
                else "${it.total} aktivitas  ·  Halaman ${s.page}" }).joinToString("  ·  ")
            b.rows.removeAllViews()
            result?.entries?.forEach { row -> addEntry(b.rows,row) }
            b.prev.isVisible = !s.busy && s.page > 1
            b.next.isVisible = result?.hasNext == true
            b.scroll.scrollTo(0,0)
        }
    }

    private fun addEntry(container: LinearLayout, entry: LogEntry) {
        val ctx = requireContext()
        val date = entry.createdAt.take(19).replace('T',' ')
        val name = entry.username ?: "Sistem"
        val title = "$name  ·  ${entry.action}"
        val area = TextView(ctx,null,0,R.style.PosMenuRow).apply {
            text = "$title\n$date"
            setLineSpacing(4 * resources.displayMetrics.density,1f)
            setOnClickListener {
                val info = listOfNotNull(date,entry.description,entry.userId?.let { "ID staf   $it" },
                    entry.entityType?.let { "Objek   $it ${entry.entityId ?: ""}" },
                    entry.ipAddress?.let { "IP   $it" }).joinToString("\n")
                val dialog = MaterialAlertDialogBuilder(ctx).setTitle(title).setMessage(info)
                    .setNegativeButton("Tutup",null)
                entry.userId?.takeIf { it > 0 }?.let { id ->
                    dialog.setPositiveButton("Filter staf ini") { _, _ ->
                        vm.load(vm.state.value.filter.copy(userId = id))
                    }
                }
                dialog.show().untilViewEnds(this@ActivityLogFragment)
            }
        }
        container.addView(area,-1,-2)
        container.addView(View(ctx).apply { setBackgroundColor(ctx.getColor(R.color.pos_divider)) },-1,1)
    }

    private fun pick(value: String?, chosen: (String) -> Unit) {
        val (year,month,day) = (value ?: ReportDates.today()).split("-").map(String::toInt)
        DatePickerDialog(requireContext(),{ _, y, m, d ->
            chosen(String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d))
        },year,month-1,day).apply { show(); untilViewEnds(this@ActivityLogFragment) }
    }

    private fun showFilters(old: LogFilter) {
        val ctx = requireContext()
        val padding = (20 * resources.displayMetrics.density).toInt()
        val fields = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding,0,padding,0)
        }
        val action = AutoCompleteTextView(ctx).apply {
            hint = "Aksi, misalnya LOGIN"
            setSingleLine()
            setAdapter(ArrayAdapter(ctx,android.R.layout.simple_dropdown_item_1line,
                listOf("LOGIN","SALE_CREATE","PURCHASE_RECEIVE")))
            setText(old.action.orEmpty(),false)
            setOnClickListener { showDropDown() }
        }
        val staff = EditText(ctx).apply {
            hint = "ID staf"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(old.userId?.toString().orEmpty())
        }
        var from = old.from
        var to = old.to
        val start = MaterialButton(ctx).apply {
            text = from ?: "Dari tanggal"
            setOnClickListener { pick(from) { from = it; text = it } }
        }
        val end = MaterialButton(ctx).apply {
            text = to ?: "Sampai tanggal"
            setOnClickListener { pick(to) { to = it; text = it } }
        }
        val today = MaterialButton(ctx).apply {
            text = "Hari ini"
            setOnClickListener {
                from = ReportDates.today()
                to = from
                start.text = from
                end.text = to
            }
        }
        val error = TextView(ctx).apply { setTextColor(ctx.getColor(R.color.pos_error)) }
        listOf(action,staff,start,end,today,error).forEach { fields.addView(it,-1,-2) }
        form("Filter aktivitas","Terapkan",ScrollView(ctx).apply { addView(fields) }) {
            try {
                vm.load(LogFilter.parse(action.text.toString(),staff.text.toString(),from,to))
                true
            } catch (e: IllegalArgumentException) { error.text = e.message; false }
        }
    }
}
