package com.app.pos.navigation

import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

fun <T> Fragment.render(flow: StateFlow<T>, draw: (T) -> Unit) {
    val owner = viewLifecycleOwner
    owner.lifecycleScope.launch {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            flow.collect { draw(it) }
        }
    }
}

// Buang layar sebelumnya agar tombol Kembali tidak membuka akun lama.
fun Fragment.goRoot(destination: Int, args: Bundle? = null) {
    val nav = findNavController()
    if (nav.currentDestination?.id == destination) return
    val options = NavOptions.Builder().setPopUpTo(nav.graph.id, false).build()
    nav.navigate(destination, args, options)
}
