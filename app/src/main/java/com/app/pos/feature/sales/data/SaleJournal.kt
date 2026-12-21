package com.app.pos.feature.sales.data

import android.content.Context
import com.app.pos.core.network.apiJson
import com.app.pos.core.session.SessionCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface SaleJournal {
    suspend fun read(userId: Long): PendingSale?
    suspend fun begin(attempt: PendingSale)
    suspend fun finish(attempt: PendingSale, invoice: Invoice?)
}

class LocalSaleJournal(context: Context) : SaleJournal {
    private val prefs = context.getSharedPreferences("sale_checks", Context.MODE_PRIVATE)
    private val cipher = SessionCipher()
    private fun key(id: Long) = "pending_$id"

    override suspend fun read(userId: Long): PendingSale? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(key(userId), null) ?: return@withContext null
        apiJson.fromJson(cipher.decrypt(raw), PendingSale::class.java).also {
            check(it.cashierId == userId)
        }
    }

    override suspend fun begin(attempt: PendingSale) = withContext(Dispatchers.IO) {
        val name = key(attempt.cashierId)
        check(!prefs.contains(name))
        val text = cipher.encrypt(apiJson.toJson(attempt))
        check(prefs.edit().putString(name, text).commit())
    }

    override suspend fun finish(attempt: PendingSale, invoice: Invoice?) = withContext(Dispatchers.IO) {
        val id = attempt.cashierId
        check(read(id) == attempt)
        val edit = prefs.edit().remove(key(id))
        if (invoice != null) edit.putString("last_$id",
            cipher.encrypt("${invoice.id}|${invoice.invoiceNo}"))
        check(edit.commit())
    }

}