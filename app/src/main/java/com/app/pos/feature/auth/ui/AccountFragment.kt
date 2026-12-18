package com.app.pos.feature.auth.ui

import android.os.Bundle
import com.app.pos.core.app.posFactory
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.app.pos.R
import com.app.pos.databinding.*
import com.app.pos.feature.auth.data.PasswordRequest
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.navigation.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AccountFragment : Fragment(R.layout.fragment_account) {
    private val vm: HomeViewModel by activityViewModels { posFactory() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentAccountBinding.bind(view)
        vm.load()
        fun menu() {
            val query = b.etSearch.text.toString().trim()
            val all = vm.state.value.user?.menus.orEmpty()
            b.tvMenu.text = all.filter {
                it.contains(query, true) || MenuRouter.labels[it]?.contains(query, true) == true
            }.joinToString("\n") { "•  ${MenuRouter.labels[it] ?: it}" }.ifBlank { "Tidak ada menu." }
        }
        b.etSearch.doAfterTextChanged { menu() }
        b.btnBack.setOnClickListener { findNavController().popBackStack() }
        b.btnExit.setOnClickListener { confirmLogout(vm) }
        b.btnChange.setOnClickListener { password() }
        render(vm.state) { state ->
            if (state.restoreSession) {
                goRoot(R.id.splash)
                return@render
            }
            if (state.leave != null) {
                leaveAccount(state.leave)
                return@render
            }
            b.progressAccount.visibility = if (state.busy) View.VISIBLE else View.INVISIBLE
            b.navBar.isVisible = state.user != null
            state.user?.let { bindChildTabs(b.tabs, vm, it, R.id.account) }
            b.btnChange.isEnabled = state.user != null && !state.busy
            b.btnExit.isEnabled = !state.busy
            b.tvAccountMessage.text = state.warning
            b.tvAccountMessage.isVisible = state.warning != null
            b.subAccount.text = state.user?.let { "${it.fullName}  •  ${it.roleLabel}\n@${it.username}" }
            menu()
        }
    }

    private fun password() {
        val d = DialogPasswordBinding.inflate(layoutInflater)
        form("Ganti password", "Simpan", d.root) {
            val old = d.etOld.text.toString()
            val next = d.etNew.text.toString()
            val confirm = d.etConfirm.text.toString()
            d.tilOld.error = if (old.isBlank()) "Isi password sekarang." else null
            d.tilNew.error = when {
                next.isBlank() || next.length !in 6..64 -> "Gunakan 6 sampai 64 karakter."
                old == next -> "Gunakan password yang berbeda."
                else -> null
            }
            d.tilConfirm.error = if (next != confirm) "Konfirmasi belum sama." else null
            val valid = listOf(d.tilOld, d.tilNew, d.tilConfirm).all { it.error == null }
            if (valid) vm.changePassword(PasswordRequest(old, next, confirm))
            valid
        }
    }
}

fun Fragment.confirmLogout(vm: HomeViewModel) {
    val state = vm.state.value
    val notice = when {
        state.shift?.status == "OPEN" -> "Shift ${state.shift.shiftNo} masih aktif. Keluar tidak menutup shift."
        state.user == null -> "Status shift belum diketahui. Keluar hanya mengakhiri sesi akun."
        else -> "Kamu perlu masuk lagi untuk menggunakan akun ini."
    }
    MaterialAlertDialogBuilder(requireContext()).setTitle("Keluar dari POSApp?")
        .setMessage(notice).setNegativeButton("Batal", null)
        .setPositiveButton("Keluar") { _, _ -> vm.logout() }.show().untilViewEnds(this)
}

fun Fragment.leaveAccount(message: String) {
    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    goRoot(R.id.login)
}
