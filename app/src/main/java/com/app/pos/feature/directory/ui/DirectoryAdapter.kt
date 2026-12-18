package com.app.pos.feature.directory.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.app.pos.R
import com.app.pos.databinding.ItemDirectoryBinding
import com.app.pos.feature.directory.data.Contact
import com.google.android.material.button.MaterialButton

class DirectoryAdapter(private val member: Boolean, private val open: (Long) -> Unit) :
    ListAdapter<Contact, DirectoryAdapter.Row>(Diff) {
    class Row(val b: ItemDirectoryBinding) : RecyclerView.ViewHolder(b.root)

    private object Diff : DiffUtil.ItemCallback<Contact>() {
        override fun areItemsTheSame(oldItem: Contact, newItem: Contact) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Contact, newItem: Contact) = oldItem == newItem
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Row(ItemDirectoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Row, position: Int) {
        val row = getItem(position)
        with(holder.b) {
            contactName.text = row.name
            contactSub.text = listOfNotNull(row.code, row.contactPerson, row.phone)
                .filter { it.isNotBlank() }.joinToString(" · ")
            contactBadge.text = when {
                !row.active -> "Nonaktif"
                member -> "${row.points ?: "—"} poin"
                else -> "Aktif"
            }
            val color = if (row.active) R.color.pos_on_mint else R.color.pos_muted
            contactBadge.setTextColor(ContextCompat.getColor(root.context, color))
            root.setOnClickListener { open(row.id) }
        }
    }
}

class DirectoryFooter(private val more: () -> Unit) : RecyclerView.Adapter<DirectoryFooter.Footer>() {
    private var visible = false
    class Footer(val button: MaterialButton) : RecyclerView.ViewHolder(button)
    fun show(value: Boolean) {
        if (value == visible) return
        visible = value
        if (value) notifyItemInserted(0) else notifyItemRemoved(0)
    }
    override fun getItemCount() = if (visible) 1 else 0
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Footer(MaterialButton(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(-1, -2)
            text = "Muat lagi"
            isAllCaps = false
            setOnClickListener { more() }
        })
    override fun onBindViewHolder(holder: Footer, position: Int) = Unit
}
