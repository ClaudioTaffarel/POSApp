package com.app.pos.feature.auth.ui

import android.os.Bundle
import com.app.pos.core.app.posFactory
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.app.pos.BuildConfig
import com.app.pos.R
import com.app.pos.databinding.FragmentLoginBinding
import com.app.pos.navigation.*

class LoginFragment : Fragment(R.layout.fragment_login) {
    private val vm: LoginViewModel by viewModels { posFactory() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentLoginBinding.bind(view)
        val version = "v${BuildConfig.VERSION_NAME}"
        b.tvServerStatus.text = if (arguments?.containsKey("status") == true)
            "$version  •  Server online" else version
        fun validate() {
            b.btnLogin.isEnabled = !vm.state.value.busy &&
                    !b.etUsername.text.isNullOrBlank() && !b.etPassword.text.isNullOrBlank()
        }
        b.etUsername.doAfterTextChanged { b.tilUsername.error = null; validate() }
        b.etPassword.doAfterTextChanged { b.tilPassword.error = null; validate() }
        b.btnRecheck.setOnClickListener { goRoot(R.id.splash) }
        b.btnLogin.setOnClickListener {
            WindowCompat.getInsetsController(requireActivity().window, view).hide(WindowInsetsCompat.Type.ime())
            vm.login(b.etUsername.text.toString(), b.etPassword.text.toString())
        }
        b.etPassword.setOnEditorActionListener { _, action, _ ->
            action == EditorInfo.IME_ACTION_DONE && b.btnLogin.isEnabled && b.btnLogin.performClick()
        }
        render(vm.state) { state ->
            b.progressLogin.isVisible = state.busy
            b.btnRecheck.isEnabled = !state.busy
            b.etUsername.isEnabled = !state.busy
            b.etPassword.isEnabled = !state.busy
            b.tvLoginError.isVisible = state.error != null
            b.tvLoginError.text = state.error
            b.tilUsername.error = state.fields["username"]
            b.tilPassword.error = state.fields["password"]
            validate()
            if (state.success) {
                b.etPassword.text?.clear()
                goRoot(R.id.home)
            }
        }
    }
}
