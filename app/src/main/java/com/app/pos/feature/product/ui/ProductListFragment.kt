package com.app.pos.feature.product.ui

import com.app.pos.feature.scanner.Scanner
import android.os.Bundle
import com.app.pos.feature.product.data.ProductPhotos
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.LinearLayout
import android.content.res.ColorStateList
import android.text.TextUtils
import android.widget.EditText
import androidx.core.os.bundleOf
import com.app.pos.feature.product.data.canEditProducts
import com.app.pos.feature.product.data.validProductCode
import com.app.pos.navigation.form
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.ConcatAdapter
import com.app.pos.navigation.bindChildTabs
import com.google.android.material.button.MaterialButton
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
    private val origin: Pair<Long,String>?
        get() = arguments?.getLong("categoryId")?.takeIf { it > 0 }?.let { id ->
            id to (arguments?.getString("categoryName") ?: "Kategori #$id")
        }
    private val scanner = Scanner(this) { code ->
        val nav = findNavController()
        if (nav.currentDestination?.id == R.id.productList && home.state.value.user != null) {
            nav.navigate(R.id.productDetail, bundleOf("code" to code))
        }
    }

    private val zipPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && view != null) {
            vm.photoImporter()?.let { inspectPhotos(uri, it, vm::refresh) }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user
        if (user == null) {
            goRoot(R.id.splash)
            return
        }
        vm.start(user, origin?.first)
        val b = FragmentProductListBinding.bind(view)
        bindChildTabs(b.tabs, home, user, R.id.productList)
        fun openProduct(args: Bundle) {
            val nav = findNavController()
            if (nav.currentDestination?.id == R.id.productList) {
                nav.navigate(R.id.productDetail, args)
            }
        }
        val rows = ProductAdapter { id -> openProduct(bundleOf("id" to id)) }
        b.importPhotos.isVisible = false
        b.importPhotos.setOnClickListener {
            if (ProductPhotos.configured) zipPicker.launch("*/*")
            else Toast.makeText(requireContext(), "Isi Cloud name dan Upload preset di ProductPhotos.kt.",
                Toast.LENGTH_LONG).show()
        }
        b.addProduct.isVisible = user.canEditProducts()
        b.addProduct.setOnClickListener { openProduct(bundleOf("create" to true)) }
        b.scanProduct.setOnClickListener { scanner.open() }
        b.lookupCode.setOnClickListener {
            val input = EditText(requireContext()).apply {
                hint = "Barcode atau SKU"
                setSingleLine()
                setText(b.productSearch.text?.toString().orEmpty().trim())
                selectAll()
            }
            form("Cari kode produk", "Cari", input) {
                val code = input.text.toString().trim()
                if (validProductCode(code)) {
                    openProduct(bundleOf("code" to code))
                    true
                } else {
                    input.error = "Periksa barcode atau SKU."
                    false
                }
            }
        }
        parentFragmentManager.setFragmentResultListener("productChanged", viewLifecycleOwner) { _, _ ->
            if (origin != null) parentFragmentManager.setFragmentResult("categoryCountsChanged", Bundle())
            vm.refresh()
        }
        val footer = ProductFooter(vm::more)
        val layout = LinearLayoutManager(requireContext())
        b.productListRows.layoutManager = layout
        rows.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        b.productListRows.adapter = ConcatAdapter(rows, footer)
        b.productListRows.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && layout.findLastVisibleItemPosition() >= rows.itemCount - 4) {
                    // Tunggu RecyclerView selesai menggulir sebelum mengubah jumlah item.
                    rv.post { if (rv.isAttachedToWindow) vm.more() }
                }
            }
        })
        b.backProducts.setOnClickListener { findNavController().navigateUp() }
        b.refreshProducts.setOnClickListener { vm.refresh() }
        b.productRetry.setOnClickListener { vm.retry() }
        b.productFilters.setOnClickListener { showFilters(vm.state.value) }
        b.productSearch.setText(vm.state.value.query)
        b.productSearch.doAfterTextChanged { vm.search(it.toString()) }

        fun reset() {
            vm.clearAll()
            b.productSearch.text?.clear()
            b.productSearch.clearFocus()
            androidx.core.view.ViewCompat.getWindowInsetsController(view)
                ?.hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        b.clearProductSearch.setOnClickListener { reset() }
        var shown = emptyList<ActiveFilter>()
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
            b.productFilters.isSelected = s.filter != ProductFilter()
            b.refreshProducts.isEnabled = !s.loading
            val labels = s.filter.labels(s.categories, origin)
            if (shown != labels) {
                shown = labels
                showTags(b, labels, ::reset)
            }
            b.clearProductSearch.isVisible = !s.loading && s.error == null && s.items.isEmpty() &&
                    (s.query.isNotBlank() || labels.isNotEmpty())
            b.productProgress.visibility = if (s.loading) View.VISIBLE else View.INVISIBLE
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
            footer.show(s.next != null && !s.loading && s.failedPage == null)
            if (s.loading && s.items.isEmpty()) layout.scrollToPositionWithOffset(0, 0)
        }
    }

    private fun showTags(b: FragmentProductListBinding, labels: List<ActiveFilter>, reset: () -> Unit) {
        b.filterStrip.isVisible = labels.isNotEmpty()
        b.filterTags.removeAllViews()
        val ctx = b.root.context
        fun dp(n: Int) = (n * ctx.resources.displayMetrics.density).toInt()
        fun tag(title: String, hint: String, action: () -> Unit) {
            val v = MaterialButton(ctx).apply {
                this.text = title
                contentDescription = hint
                isAllCaps = false
                textSize = 13f
                cornerRadius = dp(18)
                minHeight = dp(48)
                minWidth = dp(48)
                maxWidth = dp(240)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPaddingRelative(dp(13),0,dp(13),0)
                backgroundTintList = ColorStateList.valueOf(ctx.getColor(R.color.pos_mint))
                setTextColor(ctx.getColor(R.color.pos_on_mint))
                setOnClickListener { action() }
            }
            b.filterTags.addView(v, LinearLayout.LayoutParams(-2,-2).apply { marginEnd = dp(6) })
        }
        labels.forEach { item ->
            tag("${item.text}  ×", "Hapus filter ${item.text}") { vm.applyFilter(item.without) }
        }
        tag("Reset semua", "Hapus filter dan pencarian", reset)
        b.filterStrip.scrollTo(0,0)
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
        val categories = s.categoryChoices(origin)
        val statuses = listOf(null, true, false)
        val sorts = ProductSort.entries
        val index = categories.indexOfFirst { it.first == s.filter.categoryId } + 1
        b.pickCategory.options(listOf("Semua kategori") + categories.map { it.second }, index)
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
                categoryId = categories.getOrNull(b.pickCategory.selectedItemPosition - 1)?.first,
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

// Satu item setelah baris produk terakhir, ikut bergulir bersama daftar.
private class ProductFooter(private val load: () -> Unit) :
    RecyclerView.Adapter<ProductFooter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view)
    private var visible = false

    fun show(value: Boolean) {
        if (visible == value) return
        visible = value
        if (value) notifyItemInserted(0) else notifyItemRemoved(0)
    }

    override fun getItemCount() = if (visible) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val context = parent.context
        val frame = FrameLayout(context)
        frame.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val gap = (8 * context.resources.displayMetrics.density).toInt()
        frame.setPadding(2 * gap, gap, 2 * gap, gap)
        val button = MaterialButton(context).apply {
            text = "Muat lagi"
            isAllCaps = false
            cornerRadius = 2 * gap
            setOnClickListener { load() }
        }
        frame.addView(button, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        return Holder(frame)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = Unit
}
