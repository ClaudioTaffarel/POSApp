package com.app.pos.feature.product.ui

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentProductListBinding
import com.app.pos.databinding.SheetProductFilterBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.product.data.ProductFilter
import com.app.pos.feature.product.data.ProductSort
import com.app.pos.navigation.goRoot
import com.app.pos.navigation.render
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

class ProductListFragment : Fragment(R.layout.fragment_product_list) {
    private val vm: ProductListViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user
        if (user == null) {
            goRoot(R.id.splash)
            return
        }
        vm.start(user)
        val b = FragmentProductListBinding.bind(view)
        val rows = ProductAdapter()
        val layout = LinearLayoutManager(requireContext())
        b.productListRows.layoutManager = layout
        b.productListRows.adapter = rows
        b.productListRows.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && layout.findLastVisibleItemPosition() >= rows.itemCount - 4) vm.more()
            }
        })
        b.backProducts.setOnClickListener { findNavController().navigateUp() }
        b.refreshProducts.setOnClickListener { vm.refresh() }
        b.productRetry.setOnClickListener { vm.retry() }
        b.productNext.setOnClickListener { vm.more() }
        b.productFilters.setOnClickListener { showFilters(vm.state.value) }
        b.productSearch.setText(vm.state.value.query)
        b.productSearch.doAfterTextChanged { vm.search(it.toString()) }

        render(vm.state) { s ->
            if (s.expired || s.denied) {
                val text = if (s.expired) "Silakan masuk kembali." else "Akses produk ditolak."
                Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()
                if (s.expired) goRoot(R.id.login) else {
                    home.load(force = true)
                    findNavController().navigateUp()
                }
                return@render
            }
            b.productListRows.isVisible = s.items.isNotEmpty()
            rows.submitList(s.items)
            b.refreshProducts.isEnabled = !s.loading
            b.productFilters.text = if (s.filter == ProductFilter()) "Filter" else "Filter •"
            b.productProgress.isVisible = s.loading
            b.productCount.isVisible = s.items.isNotEmpty()
            b.productCount.text = "${s.items.size} dari ${s.total} produk"
            val message = when {
                s.error != null -> s.error
                s.loading || s.items.isNotEmpty() -> null
                s.query.isBlank() && s.filter == ProductFilter() -> "Belum ada produk."
                else -> "Produk tidak ditemukan."
            }
            b.productMessage.text = message
            b.productMessage.isVisible = message != null
            b.productRetry.isVisible = s.failedPage != null
            b.productNext.isVisible = s.next != null
            if (s.loading && s.items.isEmpty()) layout.scrollToPositionWithOffset(0, 0)
        }
    }

    private fun showFilters(s: ProductListState) {
        val dialog = BottomSheetDialog(requireContext())
        val b = SheetProductFilterBinding.inflate(layoutInflater)
        fun Spinner.options(labels: List<String>, selected: Int) {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, labels).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(selected)
        }
        val categories = s.categories
        val statuses = listOf(null, true, false)
        val sorts = ProductSort.entries
        val index = categories.indexOfFirst { it.id == s.filter.categoryId } + 1
        b.pickCategory.options(listOf("Semua kategori") + categories.map { it.name }, index)
        b.pickCategory.isVisible = categories.isNotEmpty()
        b.pickCategoryLabel.isVisible = categories.isNotEmpty()
        b.pickStatus.options(listOf("Semua status", "Aktif", "Nonaktif"), statuses.indexOf(s.filter.active))
        b.pickOrder.options(sorts.map { it.label }, sorts.indexOf(s.filter.sort))
        b.onlyLow.isChecked = s.filter.lowOnly
        b.productReset.setOnClickListener {
            vm.applyFilter(ProductFilter())
            dialog.dismiss()
        }
        b.productApply.setOnClickListener {
            vm.applyFilter(ProductFilter(
                categoryId = categories.getOrNull(b.pickCategory.selectedItemPosition - 1)?.id,
                active = statuses[b.pickStatus.selectedItemPosition],
                lowOnly = b.onlyLow.isChecked,
                sort = sorts[b.pickOrder.selectedItemPosition]
            ))
            dialog.dismiss()
        }
        dialog.setContentView(b.root)
        dialog.untilViewEnds(this)
        dialog.show()
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }
}
