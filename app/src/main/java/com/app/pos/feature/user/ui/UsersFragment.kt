package com.app.pos.feature.user.ui

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.core.app.posFactory
import com.app.pos.databinding.FragmentUsersBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.user.data.*
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class UsersFragment : Fragment(R.layout.fragment_users) {
    private val vm: UsersViewModel by viewModels { posFactory() }
    private val home: HomeViewModel by activityViewModels { posFactory() }
    private val roles = staffRoles.keys.toList()
    private val statuses = listOf(null, true, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val actor = home.state.value.user ?: return goRoot(R.id.splash)
        if (!MenuRouter.canCreate(actor)) return goRoot(R.id.home)
        val b = FragmentUsersBinding.bind(view)
        vm.start(actor)
        bindChildTabs(b.tabs, home, actor, R.id.users)
        fun hideInput() {
            view.findFocus()?.clearFocus()
            requireContext().getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
        }
        fun back() {
            hideInput()
            if (!vm.back()) findNavController().navigateUp()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        b.goBack.setOnClickListener { back() }
        b.cancel.setOnClickListener { back() }
        val start = vm.state.value.filter
        b.search.setText(start.search)
        b.filterRole.options(listOf("Semua peran") + staffRoles.values, roles.indexOf(start.role) + 1)
        b.filterActive.options(listOf("Semua status","Aktif","Nonaktif"), statuses.indexOf(start.active))
        b.role.options(staffRoles.values.toList(), 0)
        fun search() {
            hideInput()
            vm.load(StaffFilter(b.search.text.toString().trim(),
                roles.getOrNull(b.filterRole.selectedItemPosition - 1),
                statuses.getOrNull(b.filterActive.selectedItemPosition)), 1)
        }
        b.search.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) { search(); true } else false
        }
        b.find.setOnClickListener { search() }
        b.reload.setOnClickListener {
            val s = vm.state.value
            if (s.screen == StaffScreen.DETAIL) s.account?.let { vm.detail(it.id) } else search()
        }
        b.prev.setOnClickListener { vm.load(page = vm.state.value.page - 1) }
        b.next.setOnClickListener { vm.load(page = vm.state.value.page + 1) }
        b.addStaff.setOnClickListener { hideInput(); vm.form(StaffScreen.NEW) }
        b.edit.setOnClickListener { vm.form(StaffScreen.EDIT) }
        b.reset.setOnClickListener { vm.form(StaffScreen.RESET) }
        b.save.setOnClickListener { hideInput(); confirm(b, vm.state.value) }
        var last: StaffScreen? = null
        var previousPage: StaffPage? = null
        render(vm.state) { s ->
            if (s.expired) return@render goRoot(R.id.splash)
            if (s.denied) {
                Toast.makeText(requireContext(), "Akses staf ditolak.", Toast.LENGTH_SHORT).show()
                home.load(force = true)
                findNavController().navigateUp()
                return@render
            }
            val list = s.screen == StaffScreen.LIST
            val details = s.screen == StaffScreen.DETAIL
            val form = !list && !details
            val self = s.account?.id == actor.id
            if (last != s.screen) {
                val creating = s.screen == StaffScreen.NEW
                b.staffHeader.setBackgroundResource(
                    if (creating) R.drawable.bg_login_sky else R.drawable.bg_pos_bar
                )
                val height = if (creating) 112 else 62
                b.staffHeader.minimumHeight = (height * resources.displayMetrics.density).toInt()
            }
            b.staffTitle.text = when (s.screen) {
                StaffScreen.LIST -> "Kelola staf"
                StaffScreen.NEW -> "Tambah staf"
                StaffScreen.DETAIL -> "Detail staf"
                StaffScreen.EDIT -> "Edit staf"
                StaffScreen.RESET -> "Reset password"
            }
            b.listing.isVisible = list
            b.details.isVisible = details
            b.editor.isVisible = form
            b.navBar.isVisible = !form && !s.busy
            b.addStaff.isVisible = list
            b.reload.isVisible = !form
            b.busy.visibility = if (s.busy) View.VISIBLE else View.INVISIBLE
            b.message.text = s.error ?: s.notice
            b.message.setTextColor(requireContext().getColor(if (s.error == null) R.color.pos_success else R.color.pos_error))
            b.message.isVisible = !form && (s.error != null || s.notice != null)
            b.formError.text = s.error
            b.formError.isVisible = form && s.error != null
            b.cancel.text = if (s.blocked) "Kembali ke daftar" else "Batal"
            b.save.isVisible = !s.blocked
            listOf(b.reload, b.addStaff, b.edit, b.reset, b.cancel, b.find, b.filterRole, b.filterActive,
                b.search, b.goBack).forEach { it.isEnabled = !s.busy }
            val editable = !s.busy && !s.blocked
            listOf(b.fullName,b.phone,b.email,b.secret,b.repeatSecret,b.save).forEach { it.isEnabled = editable }
            b.username.isEnabled = editable && s.screen == StaffScreen.NEW
            b.active.isEnabled = editable && !self
            b.role.isEnabled = editable && !self
            if (last != s.screen) {
                b.scroll.scrollTo(0,0)
                b.secret.text?.clear()
                b.repeatSecret.text?.clear()
                if (form) fillForm(b,s)
                last = s.screen
            }
            if (list) {
                b.total.text = s.result?.let {
                    if (it.rows.isEmpty()) "Staf tidak ditemukan." else "${it.total} akun   ·   Halaman ${s.page}"
                }.orEmpty()
                b.pager.isVisible = s.result != null && (s.page > 1 || s.result.next)
                b.prev.isEnabled = !s.busy && s.page > 1
                b.next.isEnabled = !s.busy && s.result?.next == true
                if (s.result !== previousPage) {
                    previousPage = s.result
                    b.scroll.scrollTo(0,0)
                    b.rows.removeAllViews()
                    s.result?.rows?.forEach { row -> addRow(b,row) }
                }
                b.rows.isVisible = s.result != null
            }
            if (details) s.account?.let { row ->
                b.displayName.text = row.fullName
                b.identity.text = "@${row.username}  ·  ${staffRoles[row.role]}  ·  ${status(row)}"
                b.info.text = listOf("Email   ${row.email ?: "—"}", "HP   ${row.phone ?: "—"}",
                    "Login terakhir   ${row.lastLoginAt?.take(16)?.replace('T',' ') ?: "—"}",
                    "Dibuat   ${row.createdAt?.take(10) ?: "—"}").joinToString("\n")
                b.reset.isVisible = !self
            }
        }
    }

    private fun status(row: StaffAccount) = if (row.active) "Aktif" else "Nonaktif"

    private fun addRow(b: FragmentUsersBinding, row: StaffAccount) {
        val ctx = requireContext()
        val dp = ctx.resources.displayMetrics.density
        b.rows.addView(TextView(ctx, null, 0, R.style.PosMenuRow).apply {
            text = "${row.fullName}   ·   ${status(row)}\n@${row.username}   ·   ${staffRoles[row.role]}"
            setLineSpacing(4 * dp, 1f)
            setTextColor(ctx.getColor(if (row.active) R.color.pos_text else R.color.pos_muted))
            setOnClickListener { vm.detail(row.id) }
        }, -1, -2)
        b.rows.addView(View(ctx).apply { setBackgroundColor(ctx.getColor(R.color.pos_divider)) },-1,1)
    }

    private fun Spinner.options(names: List<String>, index: Int) {
        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, names).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        setSelection(index.coerceAtLeast(0))
    }

    private fun fillForm(b: FragmentUsersBinding, s: UsersState) {
        val row = s.account
        val reset = s.screen == StaffScreen.RESET
        b.subject.isVisible = reset
        b.subject.text = row?.let { "${it.fullName}  ·  @${it.username}" }
        b.common.isVisible = !reset
        b.username.setText(row?.username.orEmpty())
        b.fullName.setText(row?.fullName.orEmpty())
        b.email.setText(row?.email.orEmpty())
        b.phone.setText(row?.phone.orEmpty())
        b.role.setSelection(roles.indexOf(row?.role).coerceAtLeast(0))
        b.active.isChecked = row?.active ?: true
        b.secretBox.isVisible = s.screen != StaffScreen.EDIT
        b.repeatSecretBox.isVisible = b.secretBox.isVisible
        b.save.text = when (s.screen) {
            StaffScreen.NEW -> "Buat akun"
            StaffScreen.RESET -> "Reset password"
            else -> "Simpan perubahan"
        }
    }

    private fun confirm(b: FragmentUsersBinding, s: UsersState) {
        if (s.busy || s.blocked) return
        val reset = s.screen == StaffScreen.RESET
        val username = b.username.text.toString().trim()
        val password = b.secret.text.toString()
        val fields = StaffEdit(b.fullName.text.toString().trim(), b.email.text.toString().trim().ifBlank { null },
            b.phone.text.toString().trim().ifBlank { null }, roles[b.role.selectedItemPosition], b.active.isChecked)
        try {
            if (s.screen != StaffScreen.EDIT) {
                validateStaffPassword(password)
                require(password == b.repeatSecret.text.toString()) { "Kedua password harus sama." }
            }
            if (s.screen == StaffScreen.NEW) fields.create(username,password)
            if (s.screen == StaffScreen.EDIT) fields.validate()
        } catch (e: IllegalArgumentException) {
            b.formError.text = e.message
            b.formError.isVisible = true
            return
        }
        val prompt = if (reset) "Reset password @$username? Sesi aktif akun ini dapat berakhir."
        else "${fields.fullName} (@$username)\n${staffRoles[fields.role]}  ·  " +
                if (fields.active) "Aktif" else "Nonaktif"
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(b.save.text).setMessage(prompt)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Konfirmasi") { _, _ ->
                b.secret.text?.clear()
                b.repeatSecret.text?.clear()
                if (reset) vm.reset(password) else vm.save(username, fields, password)
            }.show().untilViewEnds(this)
    }
}
