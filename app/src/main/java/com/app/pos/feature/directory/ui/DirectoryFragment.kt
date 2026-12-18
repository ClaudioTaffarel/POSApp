package com.app.pos.feature.directory.ui

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentDirectoryBinding
import com.app.pos.feature.directory.data.*
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class DirectoryFragment : Fragment(R.layout.fragment_directory) {
    private val vm: DirectoryViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private var fields: FragmentDirectoryBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val user = home.state.value.user ?: return goRoot(R.id.splash)
        val destination = findNavController().currentDestination?.id ?: return
        val member = destination == R.id.customers
        val type = if (member) Directory.CUSTOMER else Directory.SUPPLIER
        if (!type.allows(user)) return goRoot(R.id.home)
        val b = FragmentDirectoryBinding.bind(view)
        fields = b
        vm.start(user, type)
        bindChildTabs(b.tabs, home, user, destination)
        val rows = DirectoryAdapter(member, vm::open)
        val footer = DirectoryFooter(vm::more)
        b.entries.layoutManager = LinearLayoutManager(requireContext())
        b.entries.adapter = ConcatAdapter(rows, footer)
        b.search.hint = if (member) "Nama atau nomor HP" else "Cari supplier"
        b.search.setText(vm.state.value.query)
        b.search.doAfterTextChanged {
            val value = it.toString()
            if (value != vm.state.value.query) vm.reload(query = value, wait = true)
        }
        val statuses = listOf(null, true, false)
        b.status.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item,
            listOf("Semua status", "Aktif", "Nonaktif")).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        b.status.setSelection(statuses.indexOf(vm.state.value.active))
        b.status.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, item: View?, index: Int, id: Long) {
                val s = vm.state.value
                if (s.screen == ContactScreen.LIST && statuses[index] != s.active)
                    vm.reload(active = statuses[index])
            }
        }

        fun back() {
            val s = vm.state.value
            if (s.writing) return
            if (s.screen == ContactScreen.FORM && !s.uncertain) {
                MaterialAlertDialogBuilder(requireContext()).setTitle("Batalkan pengisian?")
                    .setNegativeButton("Lanjut isi", null).setPositiveButton("Batalkan") { _, _ -> vm.back() }
                    .show().untilViewEnds(this)
            } else if (!vm.back()) findNavController().navigateUp()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        b.goBack.setOnClickListener { back() }
        b.reload.setOnClickListener { vm.reload() }
        b.findPhone.setOnClickListener { vm.lookup() }
        b.registerPhone.setOnClickListener { vm.state.value.missingPhone?.let { vm.edit(it) } }
        b.addContact.setOnClickListener { vm.edit() }
        b.editContact.setOnClickListener { vm.edit() }
        b.salesButton.setOnClickListener { vm.history() }
        b.saveContact.setOnClickListener { vm.save(input(b)) }
        b.removeContact.setOnClickListener {
            val row = vm.state.value.selected ?: return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext()).setTitle("Hapus pelanggan?")
                .setMessage("${row.name} · ${row.code}")
                .setNegativeButton("Batal", null).setPositiveButton("Hapus") { _, _ -> vm.remove() }
                .show().untilViewEnds(this)
        }

        var previous: ContactScreen? = null
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.login)
            val list = s.screen == ContactScreen.LIST
            val form = s.screen == ContactScreen.FORM
            val detail = s.screen == ContactScreen.DETAIL
            b.title.text = when {
                list -> type.label
                detail -> "Detail ${type.label.lowercase()}"
                s.selected == null -> "Tambah ${type.label.lowercase()}"
                else -> "Edit ${type.label.lowercase()}"
            }
            b.navBar.isVisible = !form && !s.writing
            b.listing.isVisible = list
            b.detailPane.isVisible = detail
            b.formPane.isVisible = form
            b.goBack.isEnabled = !s.writing
            b.busy.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.problem.text = s.error
            b.problem.isVisible = s.error != null
            b.addContact.isVisible = list
            b.addContact.isEnabled = !s.busy
            b.reload.isVisible = list
            b.findPhone.isVisible = member && validMobile(s.query.trim())
            b.registerPhone.isVisible = s.missingPhone != null
            b.count.text = when {
                s.rows.isNotEmpty() -> "${s.rows.size} dari ${s.total} ${type.label.lowercase()}"
                s.busy || s.error != null -> ""
                else -> "${type.label} tidak ditemukan."
            }
            rows.submitList(s.rows)
            footer.show(s.next != null && !s.busy)
            if (list && s.rows.isEmpty()) b.entries.scrollToPosition(0)
            if (form && previous != s.screen) {
                fill(b, vm.draft, member)
                b.formPane.scrollTo(0, 0)
            }
            val enabled = !s.busy && !s.uncertain
            listOf(b.name, b.phone, b.person, b.email, b.address, b.active, b.saveContact,
                b.editContact, b.removeContact, b.salesButton).forEach { it.isEnabled = enabled }
            if (detail && s.selected != null) {
                val row = s.selected
                b.fullName.text = row.name
                b.identifier.text = row.code + if (row.active) "  ·  Aktif" else "  ·  Nonaktif"
                b.contactInfo.text = listOfNotNull(row.contactPerson, row.phone, row.email, row.address)
                    .filter { it.isNotBlank() }.joinToString("\n")
                b.memberInfo.isVisible = member
                b.memberInfo.text = listOf(
                    "Poin  ·  ${row.points ?: "—"}",
                    "Total belanja  ·  ${row.totalSpent?.let(::directoryMoney) ?: "—"}",
                    "Transaksi  ·  ${row.totalTransactions ?: "—"}",
                    "Kunjungan  ·  ${row.lastVisitAt?.take(16)?.replace('T', ' ') ?: "—"}"
                ).joinToString("\n")
                b.removeContact.isVisible = type.canDelete(user) && row.totalTransactions == 0
                b.salesButton.isVisible = member && "SALES_HISTORY" in user.menus
                b.salesText.isVisible = s.sales != null
                b.salesText.text = s.sales?.joinToString("\n\n") {
                    "${it.invoiceNo}  ·  ${directoryMoney(it.grandTotal)}\n" +
                            "${it.saleDate?.take(16)?.replace('T', ' ').orEmpty()}  ·  ${it.statusLabel.orEmpty()}"
                }?.ifBlank { "Tidak ada transaksi yang bisa ditampilkan." }
                if (previous != s.screen) b.detailPane.scrollTo(0, 0)
            }
            previous = s.screen
        }
    }

    private fun fill(b: FragmentDirectoryBinding, draft: ContactDraft, member: Boolean) {
        b.nameBox.hint = if (member) "Nama pelanggan" else "Nama supplier"
        b.personBox.isVisible = !member
        b.phoneBox.hint = if (member) "Nomor HP" else "Telepon (opsional)"
        b.name.setText(draft.name)
        b.phone.setText(draft.phone)
        b.person.setText(draft.contactPerson)
        b.address.setText(draft.address)
        b.email.setText(draft.email)
        b.active.isChecked = draft.active
    }

    private fun input(b: FragmentDirectoryBinding) = ContactDraft(
        b.name.text.toString(), b.phone.text.toString(), b.email.text.toString(),
        b.address.text.toString(), b.active.isChecked, b.person.text.toString()
    )

    override fun onDestroyView() {
        fields?.let { if (it.formPane.isVisible) vm.keep(input(it)) }
        fields = null
        super.onDestroyView()
    }
}
