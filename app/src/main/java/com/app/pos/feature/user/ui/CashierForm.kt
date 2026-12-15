package com.app.pos.feature.user.ui

import android.util.Patterns
import androidx.fragment.app.Fragment
import com.app.pos.databinding.DialogCashierBinding
import com.app.pos.feature.home.ui.HomeViewModel
import com.app.pos.feature.user.data.CreateUser
import com.app.pos.navigation.form

fun Fragment.showCashierForm(vm: HomeViewModel) {
    val d = DialogCashierBinding.inflate(layoutInflater)
    form("Buat akun kasir aktif", "Buat akun", d.root) {
        val username = d.etStaff.text.toString().trim()
        val name = d.etName.text.toString().trim()
        val email = d.etEmail.text.toString().trim()
        val phone = d.etPhone.text.toString().trim()
        val secret = d.etSecret.text.toString()
        d.tilStaff.error = if (!username.matches(Regex("[a-z0-9._]{3,50}")))
            "Gunakan 3–50 huruf kecil, angka, titik atau garis bawah." else null
        d.tilName.error = if (name.isBlank()) "Isi nama kasir." else null
        d.tilEmail.error = if (email.isNotEmpty() && !Patterns.EMAIL_ADDRESS.matcher(email).matches())
            "Periksa alamat email." else null
        d.tilSecret.error = if (secret.isBlank() || secret.length !in 6..64)
            "Gunakan 6 sampai 64 karakter." else null
        val valid = listOf(d.tilStaff, d.tilName, d.tilEmail, d.tilSecret).all { it.error == null }
        if (valid) vm.createCashier(CreateUser(username, name, secret,
            email.ifBlank { null }, phone.ifBlank { null }))
        valid
    }
}
