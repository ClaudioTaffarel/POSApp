package com.app.pos.feature.auth.ui

import android.os.Bundle
import com.app.pos.core.app.posFactory
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.app.pos.R
import com.app.pos.databinding.FragmentSplashBinding
import com.app.pos.navigation.*

class SplashFragment : Fragment(R.layout.fragment_splash) {
    private val vm: SplashViewModel by viewModels { posFactory() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentSplashBinding.bind(view)
        b.btnRetry.setOnClickListener { vm.checkServer() }
        b.btnNext.isVisible = false
        render(vm.state) { state ->
            b.tvPing.text = state.message
            b.progressPing.isVisible = state.checking
            b.btnRetry.isVisible = !state.checking && !state.connected
            if (state.connected) {
                if (state.signedIn) goRoot(R.id.home)
                else goRoot(R.id.login, bundleOf("status" to state.message))
            }
        }
    }
}
