package com.app.pos.navigation

import android.app.Dialog
import android.content.DialogInterface
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder

fun Dialog.untilViewEnds(fragment: Fragment) {
    val lifecycle = fragment.viewLifecycleOwner.lifecycle
    val observer = object : DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) { dismiss() }
    }
    lifecycle.addObserver(observer)
    setOnDismissListener { lifecycle.removeObserver(observer) }
}

fun Fragment.form(title: String, action: String, view: View, submit: () -> Boolean) {
    val dialog = MaterialAlertDialogBuilder(requireContext())
        .setTitle(title).setView(view).setNegativeButton("Batal", null)
        .setPositiveButton(action, null).show()
    dialog.untilViewEnds(this)
    dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
        if (submit()) dialog.dismiss()
    }
}
