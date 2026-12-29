package com.app.pos.feature.category.ui

import android.os.Bundle
import androidx.core.os.bundleOf
import com.app.pos.feature.category.data.Category
import com.app.pos.feature.product.data.canBrowseProducts
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentCategoryBinding
import com.app.pos.databinding.SheetCategoryBinding
import com.app.pos.feature.category.data.canManageCategories
import com.app.pos.feature.category.data.matching
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.navigation.bindChildTabs
import com.app.pos.navigation.goRoot
import com.app.pos.navigation.render
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class CategoryFragment : Fragment(R.layout.fragment_category) {
    private val vm: CategoryViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private var sheet: BottomSheetDialog? = null
    private var fields: SheetCategoryBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user
        if (user == null) {
            goRoot(R.id.splash)
            return
        }
        if (!user.canManageCategories()) {
            goRoot(R.id.home)
            return
        }
        val b = FragmentCategoryBinding.bind(view)
        bindChildTabs(b.tabs, home, user, R.id.category)
        fun browse(row: Category) {
            val nav = findNavController()
            if (nav.currentDestination?.id != R.id.category || vm.state.value.busy ||
                home.state.value.user != user || !user.canBrowseProducts()) return
            b.searchCategory.clearFocus()
            androidx.core.view.ViewCompat.getWindowInsetsController(view)
                ?.hide(androidx.core.view.WindowInsetsCompat.Type.ime())
            nav.navigate(R.id.productList, bundleOf("categoryId" to row.id, "categoryName" to row.name))
        }
        val adapter = CategoryAdapter(vm::open, if (user.canBrowseProducts()) ::browse else null)
        adapter.stateRestorationPolicy =
            androidx.recyclerview.widget.RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        b.categoryList.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(requireContext())
        b.categoryList.adapter = adapter
        b.backCategory.setOnClickListener { findNavController().navigateUp() }
        b.addCategory.setOnClickListener { vm.add() }
        b.retryCategory.setOnClickListener { vm.reload() }

        fun showList() {
            val s = vm.state.value
            val rows = s.rows.matching(vm.query, vm.filter)
            adapter.submitList(rows)
            val message = when {
                s.error != null -> s.error
                s.loaded && rows.isEmpty() && s.rows.isEmpty() -> "Belum ada kategori."
                s.loaded && rows.isEmpty() -> "Kategori tidak ditemukan."
                else -> null
            }
            b.categoryMessage.isVisible = message != null
            b.categoryMessage.text = message
            b.retryCategory.isVisible = s.error != null && !s.busy
        }

        b.searchCategory.setText(vm.query)
        b.searchCategory.doAfterTextChanged {
            vm.query = it.toString()
            showList()
        }
        val buttons = listOf(b.filterAll, b.filterActive, b.filterInactive)
        fun paintFilters(id: Int) {
            for (button in buttons) {
                val selected = button.id == id
                val bg = if (selected) R.color.pos_primary else R.color.pos_surface
                val fg = if (selected) R.color.pos_on_primary else R.color.pos_text
                button.setBackgroundColor(ContextCompat.getColor(requireContext(), bg))
                button.setTextColor(ContextCompat.getColor(requireContext(), fg))
            }
        }
        val checked = when (vm.filter) {
            true -> R.id.filterActive
            false -> R.id.filterInactive
            null -> R.id.filterAll
        }
        b.statusGroup.check(checked)
        paintFilters(checked)
        b.statusGroup.addOnButtonCheckedListener { _, id, selected ->
            if (selected) {
                vm.filter = when (id) {
                    R.id.filterActive -> true
                    R.id.filterInactive -> false
                    else -> null
                }
                paintFilters(id)
                showList()
            }
        }

        vm.start(user)
        parentFragmentManager.setFragmentResultListener("categoryCountsChanged", viewLifecycleOwner) { _, _ ->
            vm.reload()
        }
        render(vm.state) { s ->
            if (s.expired || s.denied) {
                val text = if (s.expired) "Silakan masuk kembali." else "Akses kategori ditolak."
                Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()
                if (s.expired) goRoot(R.id.login) else {
                    home.load(force = true)
                    findNavController().navigateUp()
                }
                return@render
            }
            b.loadingCategory.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.addCategory.isEnabled = s.loaded && !s.busy
            if (s.editor == null) {
                dismissSheet()
                showList()
            } else {
                if (sheet == null) openSheet(s.editor)
                updateSheet(s.editor, s.busy)
            }
        }
    }

    private fun openSheet(editor: CategoryEditor) {
        val b = SheetCategoryBinding.inflate(layoutInflater)
        fields = b
        val dialog = BottomSheetDialog(requireContext())
        sheet = dialog
        dialog.setContentView(b.root)
        dialog.setOnCancelListener { vm.close() }
        b.editorTitle.text = if (editor.original == null) "Tambah kategori" else "Edit kategori"
        b.nameInput.setText(editor.name)
        b.descriptionInput.setText(editor.description)
        b.activeSwitch.isChecked = editor.active
        fun changed() = vm.edit(
            b.nameInput.text.toString(), b.descriptionInput.text.toString(), b.activeSwitch.isChecked
        )
        b.nameInput.doAfterTextChanged { changed() }
        b.descriptionInput.doAfterTextChanged { changed() }
        b.activeSwitch.setOnCheckedChangeListener { _, _ -> changed() }
        b.cancelCategory.setOnClickListener { vm.close() }
        b.saveCategory.setOnClickListener { vm.save() }
        b.deleteCategory.setOnClickListener {
            val item = editor.original ?: return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Hapus “${item.name}”?")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ -> vm.delete() }
                .show().untilViewEnds(this)
        }
        b.deactivateCategory.setOnClickListener { vm.deactivate() }
        dialog.show()
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun updateSheet(e: CategoryEditor, busy: Boolean) {
        val b = fields ?: return
        sheet?.setCancelable(!busy)
        b.nameBox.error = e.nameError
        b.editorError.text = e.error
        b.editorError.isVisible = e.error != null
        b.deleteCategory.isVisible = e.original != null && !e.inUse
        b.deactivateCategory.isVisible = e.inUse && e.original?.active == true
        b.saveCategory.text = if (busy) "Memproses…" else "Simpan"
        listOf(b.saveCategory, b.deleteCategory, b.cancelCategory, b.deactivateCategory,
            b.nameInput, b.descriptionInput, b.activeSwitch).forEach { it.isEnabled = !busy }
    }

    private fun dismissSheet() {
        sheet?.dismiss()
        sheet = null
        fields = null
    }

    override fun onDestroyView() {
        dismissSheet()
        super.onDestroyView()
    }
}
