package com.app.pos.feature.report.ui

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentReportsBinding
import com.app.pos.feature.auth.data.StaffProfile
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.report.data.*
import com.app.pos.feature.stock.data.canSeeStock
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

class ReportsFragment : Fragment(R.layout.fragment_reports) {
    companion object {
        fun page(dashboard: Boolean) = ReportsFragment().apply {
            arguments = Bundle().apply { putBoolean("dashboard", dashboard) }
        }
    }

    private val dashboard get() = arguments?.getBoolean("dashboard") == true
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val vm: ReportViewModel by viewModels { posFactory() }

    fun reload() {
        if (view != null && home.state.value.user != null) vm.load()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentReportsBinding.bind(view)
        val rows = ReportViews(b.reportContent)
        val board = DashboardViews(b.reportContent, viewLifecycleOwner, vm)
        var active: StaffProfile? = null
        b.reportStrip.isVisible = !dashboard
        val tabs = ReportKind.entries.drop(1).associateWith { kind ->
            rows.tab(kind.title).also { tab ->
                b.reportKinds.addView(tab)
                tab.setOnClickListener { vm.load(vm.state.value.query.copy(kind = kind)) }
            }
        }
        b.reportRetry.setOnClickListener { reload() }
        b.reportPeriod.setOnClickListener {
            val q = vm.state.value.query
            if (dashboard) pick(q.dates.from) { applyRange(q, ReportRange(it)) }
            else if (q.kind != ReportKind.STOCK) period(q)
        }
        b.reportSort.setOnClickListener {
            val q = vm.state.value.query
            choice("Urutkan produk", ProductRank.entries.map { it.label }) {
                vm.load(q.copy(sort = ProductRank.entries[it]))
            }
        }
        render(home.state) { h ->
            val user = h.user
            val kind = if (dashboard) ReportKind.DASHBOARD else ReportKind.SUMMARY
            if (user == null || !user.allowsReport(kind)) {
                board.cancelPhotos()
                active = null
                view.isVisible = false
                b.reportContent.removeAllViews()
            } else if (active != user) {
                active = user
                vm.start(user, dashboard)
                view.isVisible = true
            }
        }
        render(vm.state) { state ->
            val user = active ?: return@render
            if (state.expired) {
                view.isVisible = false
                if (home.state.value.user != null) goRoot(R.id.splash)
                return@render
            }
            val q = state.query
            if (dashboard != (q.kind == ReportKind.DASHBOARD) || !user.allowsReport(q.kind)) return@render
            val stock = q.kind == ReportKind.STOCK
            tabs.forEach { (kind, tab) -> rows.select(tab, kind == q.kind) }
            b.reportPeriod.isVisible = !stock && state.data !is DailyDashboard
            board.cancelPhotos()
            b.reportPeriod.text = q.dates.label()
            b.reportSort.isVisible = q.kind == ReportKind.PRODUCTS
            b.reportSort.text = "Urutkan · " + q.sort.label
            b.reportLoading.isVisible = state.busy
            b.reportError.isVisible = state.error != null
            b.reportError.text = state.error
            b.reportRetry.isVisible = state.error != null
            b.reportContent.removeAllViews()
            state.data?.let { data ->
                val openStock: () -> Unit = {
                    requireParentFragment().requireView().findViewById<View>(R.id.btnStock)?.performClick()
                }
                if (data is DailyDashboard) {
                    board.show(data, user.canSeeStock(), openStock) {
                        pick(q.dates.from) { applyRange(q, ReportRange(it)) }
                    }
                } else rows.show(data, user.canSeeStock(), openStock)
            }
        }
    }

    private fun choice(title: String, items: List<String>, chosen: (Int) -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title)
            .setItems(items.toTypedArray()) { _, i -> chosen(i) }
            .setNegativeButton("Batal", null).show().untilViewEnds(this)
    }

    private fun pick(value: String, chosen: (String) -> Unit) {
        val (year, month, day) = value.split("-").map(String::toInt)
        DatePickerDialog(requireContext(), { _, y, m, d ->
            chosen(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d))
        }, year, month - 1, day).also { it.show(); it.untilViewEnds(this) }
    }

    private fun period(q: ReportQuery) {
        choice("Periode", listOf("Hari ini", "7 hari terakhir", "Bulan ini", "Bulan lalu", "Pilih tanggal")) { i ->
            if (i < 4) applyRange(q, ReportDates.range(i))
            else pick(q.dates.from) { start ->
                pick(maxOf(start, q.dates.to)) { end -> applyRange(q, ReportRange(start, end)) }
            }
        }
    }

    private fun applyRange(q: ReportQuery, range: ReportRange) {
        try {
            range.validate()
            vm.load(q.copy(dates = range))
        } catch (e: IllegalArgumentException) {
            Toast.makeText(requireContext(), e.message, Toast.LENGTH_SHORT).show()
        }
    }
}
