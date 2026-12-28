package com.app.pos.feature.product.ui

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentProductDetailBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.product.data.*
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ProductDetailFragment : Fragment(R.layout.fragment_product_detail) {
    private val vm: ProductDetailViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private var fields: FragmentProductDetailBinding? = null

    private var readingPhoto = false
    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val b = fields ?: return@registerForActivityResult
        if (uri == null || !vm.state.value.editing || readingPhoto) return@registerForActivityResult
        readingPhoto = true
        enableForm(b.editor, false)
        b.backDetail.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                vm.selectPhoto(preparePhoto(requireContext().contentResolver, uri))
                showSelection(b)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(b.root.context, "Pilih gambar yang valid, maksimal 12 MB.", Toast.LENGTH_LONG).show()
            } finally {
                if (fields === b) {
                    readingPhoto = false
                    enableForm(b.editor, !vm.state.value.busy && !vm.state.value.uncertain)
                    b.backDetail.isEnabled = !vm.state.value.writing
                }
            }
        }
    }

    private fun showSelection(b: FragmentProductDetailBinding) {
        val url = vm.state.value.product?.imageUrl
        b.editPhoto.showProductPhoto(viewLifecycleOwner, url, vm.photo)
        b.choosePhoto.text = if (vm.photo != null || !url.isNullOrBlank()) "Ganti foto" else "Pilih foto"
        b.undoPhoto.isVisible = vm.photo != null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user ?: return goRoot(R.id.splash)
        val args = arguments
        val create = args?.getBoolean("create") == true
        if (!user.canBrowseProducts() || (create && !user.canEditProducts())) {
            findNavController().navigateUp()
            return
        }
        val b = FragmentProductDetailBinding.bind(view)
        fields = b
        vm.start(user, args?.getLong("id") ?: 0L, args?.getString("code"), create)
        val keys = MenuRouter.menuFor(user)
        b.tabs.showTabs(keys, if ("PRODUCT" in keys) "PRODUCT" else "MORE") { key ->
            val nav = findNavController()
            if (nav.currentDestination?.id == R.id.productDetail && !vm.state.value.busy) {
                if (key == "PRODUCT") nav.navigateUp() else {
                    home.tab = key
                    if (!nav.popBackStack(R.id.home, false)) goRoot(R.id.home)
                }
            }
            false
        }

        fun back() {
            val s = vm.state.value
            if (s.writing || readingPhoto) return
            if (!s.editing || s.uncertain) {
                findNavController().navigateUp()
                return
            }
            fun discard() {
                if (s.product == null) findNavController().navigateUp() else vm.cancelEdit()
            }
            val original = s.product?.let(ProductDraft::from) ?: ProductDraft()
            if (vm.photo == null && readForm(b) == original) discard() else {
                MaterialAlertDialogBuilder(requireContext()).setTitle("Buang perubahan?")
                    .setNegativeButton("Lanjut edit", null)
                    .setPositiveButton("Buang") { _, _ -> discard() }
                    .show().untilViewEnds(this)
            }
        }
        b.backDetail.setOnClickListener { back() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = back()
            })
        b.choosePhoto.setOnClickListener { picker.launch("image/*") }
        b.undoPhoto.setOnClickListener { vm.selectPhoto(null); showSelection(b) }
        b.editProduct.setOnClickListener { vm.edit() }
        b.retryDetail.setOnClickListener { vm.reload() }
        b.deleteProduct.setOnClickListener {
            val item = vm.state.value.product ?: return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Hapus produk?")
                .setMessage("${item.name} · ${item.sku}")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ -> vm.remove() }
                .show().untilViewEnds(this)
        }
        b.costField.doAfterTextChanged { preview(b) }
        b.saleField.doAfterTextChanged { preview(b) }
        b.saveProduct.setOnClickListener {
            vm.draft = readForm(b)
            vm.save()
        }
        var formShown = false
        render(vm.state) { s ->
            if (s.expired) {
                goRoot(R.id.login)
                return@render
            }
            if (s.changed) parentFragmentManager.setFragmentResult("productChanged", Bundle())
            if (s.deleted) {
                Toast.makeText(requireContext(), "Produk dihapus.", Toast.LENGTH_SHORT).show()
                findNavController().navigateUp()
                return@render
            }
            val p = s.product
            b.pageTitle.text = when {
                create && p == null -> "Tambah produk"
                s.editing -> "Edit produk"
                else -> "Detail produk"
            }
            b.detailProgress.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.navBar.isVisible = !s.editing && !s.writing && p != null
            b.detailError.text = s.error
            b.detailError.isVisible = s.error != null
            b.retryDetail.isVisible = !s.busy && !s.editing && s.error != null && !s.inUse
            b.details.isVisible = !s.editing && p != null
            b.editor.isVisible = s.editing
            b.backDetail.isEnabled = !s.writing
            if (s.editing && !formShown) fillForm(b, s)
            if (s.error != null || formShown != s.editing) b.bodyScroll.scrollTo(0, 0)
            formShown = s.editing
            enableForm(b.editor, !s.busy && !s.uncertain)
            if (p != null && !s.editing) {
                display(b, p)
                b.editProduct.isVisible = user.canEditProducts() && !s.uncertain
                b.deleteProduct.isVisible = b.editProduct.isVisible && !s.inUse
                b.editProduct.isEnabled = !s.busy
                b.deleteProduct.isEnabled = !s.busy
            }
        }
    }

    private fun display(b: FragmentProductDetailBinding, p: Product) {
        b.detailPhoto.showProductPhoto(viewLifecycleOwner, p.imageUrl)
        b.nameValue.text = p.name
        b.identity.text = listOfNotNull(p.sku, p.category?.name, p.barcode).joinToString("  ·  ")
        b.saleValue.text = productMoney(p.sellingPrice)
        val costs = listOfNotNull(
            p.costPrice?.let { "HPP  ${productMoney(it)}" },
            p.margin?.let { "Margin  ${productMoney(it)}" }
        )
        b.costValue.isVisible = costs.isNotEmpty()
        b.costValue.text = costs.joinToString("\n")
        val status = if (p.active) "Aktif" else "Nonaktif"
        b.stockValue.text = "Stok  ${p.stock} ${p.unit}\nMinimum  ${p.minStock} ${p.unit}\n$status"
        b.descriptionValue.isVisible = !p.description.isNullOrBlank()
        b.descriptionValue.text = p.description
    }

    private fun enableForm(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) for (i in 0 until view.childCount) enableForm(view.getChildAt(i), enabled)
    }

    private fun fillForm(b: FragmentProductDetailBinding, s: ProductDetailState) {
        showSelection(b)
        val d = vm.draft
        b.skuField.setText(d.sku)
        b.barcodeField.setText(d.barcode)
        b.nameField.setText(d.name)
        b.descField.setText(d.description)
        val names = listOf("Pilih kategori") + s.categories.map { it.name }
        b.categoryField.adapter = ArrayAdapter(requireContext(),
            android.R.layout.simple_spinner_item, names).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        b.categoryField.setSelection(s.categories.indexOfFirst { it.id == d.categoryId } + 1)
        b.unitField.setText(d.unit)
        b.costField.setText(d.cost)
        b.saleField.setText(d.price)
        b.minimumField.setText(d.minimum)
        b.initialBox.isVisible = s.product == null
        b.initialField.setText(d.initial)
        b.currentStock.isVisible = s.product != null
        b.currentStock.text = s.product?.let { "Stok saat ini  ·  ${it.stock} ${it.unit}" }
        b.activeField.isChecked = d.active
        preview(b)
    }

    private fun readForm(b: FragmentProductDetailBinding) = ProductDraft(
        b.skuField.text.toString(), b.barcodeField.text.toString(),
        b.nameField.text.toString(), b.descField.text.toString(),
        vm.state.value.categories.getOrNull(b.categoryField.selectedItemPosition - 1)?.id,
        b.unitField.text.toString(), b.costField.text.toString(), b.saleField.text.toString(),
        b.minimumField.text.toString(), b.initialField.text.toString(), b.activeField.isChecked
    )

    private fun preview(b: FragmentProductDetailBinding) {
        val cost = productPrice(b.costField.text.toString())
        val sale = productPrice(b.saleField.text.toString())
        b.priceHint.isVisible = cost != null && sale != null
        if (cost == null || sale == null) return
        b.priceHint.text = pricePreview(cost, sale)
        val color = if (sale < cost) R.color.pos_error else R.color.pos_on_mint
        b.priceHint.setTextColor(ContextCompat.getColor(requireContext(), color))
    }

    override fun onDestroyView() {
        fields?.let { if (it.editor.isVisible && vm.state.value.editing) vm.draft = readForm(it) }
        readingPhoto = false
        fields = null
        super.onDestroyView()
    }
}
