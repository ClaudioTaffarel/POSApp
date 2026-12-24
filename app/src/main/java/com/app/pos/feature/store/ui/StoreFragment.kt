package com.app.pos.feature.store.ui

import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentStoreBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.store.data.*
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class StoreFragment : Fragment(R.layout.fragment_store) {
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val vm: StoreViewModel by viewModels { posFactory() }
    private var binding: FragmentStoreBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user ?: return goRoot(R.id.splash)
        if (!user.canEditStore()) return goRoot(R.id.home)
        val b = FragmentStoreBinding.bind(view)
        binding = b
        vm.start(user)
        bindChildTabs(b.tabs, home, user, R.id.storeSettings)
        fun keyboardOff() {
            view.findFocus()?.clearFocus()
            requireContext().getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(view.windowToken,0)
        }
        fun leave() {
            val state = vm.state.value
            if (state.busy) return
            keyboardOff()
            when {
                state.blocked || !state.editing -> findNavController().navigateUp()
                state.shop?.form() == read(b) -> vm.cancel()
                else -> MaterialAlertDialogBuilder(requireContext()).setTitle("Buang perubahan?")
                    .setNegativeButton("Lanjut edit",null)
                    .setPositiveButton("Buang") { _, _ -> vm.cancel() }.show().untilViewEnds(this)
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = leave() })
        b.goBack.setOnClickListener { leave() }
        b.cancel.setOnClickListener { leave() }
        b.reload.setOnClickListener { vm.reload() }
        b.action.setOnClickListener {
            val state = vm.state.value
            val shop = state.shop ?: return@setOnClickListener
            when {
                state.blocked -> vm.reload()
                !state.editing -> vm.edit()
                else -> {
                    keyboardOff()
                    val input = read(b)
                    val changes = try { input.differences(shop.form()) }
                    catch (e: IllegalArgumentException) {
                        Toast.makeText(requireContext(),e.message,Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    if (changes.isEmpty()) {
                        Toast.makeText(requireContext(),"Belum ada perubahan.",Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Simpan pengaturan toko?")
                        .setMessage(changes.joinToString("\n\n"))
                        .setNegativeButton("Batal",null)
                        .setPositiveButton("Simpan") { _, _ ->
                            home.refreshOnReturn = true
                            vm.save(input)
                        }.show().untilViewEnds(this)
                }
            }
        }

        val inputs = listOf(b.shopName,b.address,b.phone,b.email,b.tax,b.discount,b.points,b.footer)
        var previous: StoreInfo? = null
        var editing = false
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.splash)
            if (s.denied) {
                Toast.makeText(requireContext(),"Akses pengaturan ditolak.",Toast.LENGTH_SHORT).show()
                home.load(force = true)
                findNavController().navigateUp()
                return@render
            }
            b.busy.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.goBack.isEnabled = !s.busy
            b.reload.isVisible = !s.editing || s.blocked
            b.reload.isEnabled = !s.busy
            b.navBar.isVisible = !s.editing && !s.busy
            b.fields.isVisible = s.shop != null
            b.cancel.isVisible = s.editing && !s.blocked
            b.cancel.isEnabled = !s.busy
            b.action.isEnabled = !s.busy
            b.action.text = when {
                s.blocked -> "Muat ulang"
                s.editing -> "Tinjau perubahan"
                else -> "Edit pengaturan"
            }
            b.message.isVisible = s.error != null || s.saved
            b.message.text = s.error ?: if (s.saved) "Pengaturan tersimpan." else ""
            b.message.setTextColor(requireContext().getColor(if (s.saved) R.color.pos_success else R.color.pos_error))
            inputs.forEach { field ->
                field.isEnabled = s.editing && !s.busy && !s.blocked
                field.setTextColor(requireContext().getColor(R.color.pos_text))
            }
            val shop = s.shop
            if (shop != null && (previous !== shop || editing != s.editing)) {
                val f = s.draft ?: shop.form()
                val values = listOf(f.name,f.address,f.phone,f.email,f.tax,f.discount,f.points,f.footer)
                inputs.zip(values).forEach { (field,value) -> field.setText(value) }
                b.updated.text = listOfNotNull(shop.currency, shop.updatedBy,
                    shop.updatedAt?.take(16)?.replace('T',' ')).joinToString("  ·  ")
                b.scroll.scrollTo(0,0)
            }
            if (s.error != null || s.saved) b.scroll.scrollTo(0,0)
            previous = shop
            editing = s.editing
        }
    }

    private fun read(b: FragmentStoreBinding) = StoreForm(
        b.shopName.text.toString(),b.address.text.toString(),b.phone.text.toString(),b.email.text.toString(),
        b.tax.text.toString(),b.discount.text.toString(),b.points.text.toString(),b.footer.text.toString()
    )

    override fun onDestroyView() {
        binding?.let { vm.keep(read(it)) }
        binding = null
        super.onDestroyView()
    }
}
