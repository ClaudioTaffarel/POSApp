package com.app.pos.feature.directory.data

import com.app.pos.core.network.*
import com.app.pos.feature.auth.data.StaffProfile

class DirectoryRepository(private val api: DirectoryApi) {
    private fun permit(ok: Boolean) {
        if (!ok) throw ApiError("FORBIDDEN", "Akses ditolak.")
    }

    suspend fun list(user: StaffProfile, type: Directory, query: String, active: Boolean?, page: Int): ContactPage {
        permit(type.allows(user))
        require(page > 0)
        val q = query.trim().ifEmpty { null }
        val result = when (type) {
            Directory.CUSTOMER -> api.customers(q, active, page)
            Directory.SUPPLIER -> api.suppliers(q, active, page)
        }.checked()
        val items = result.data ?: throw ApiError("EMPTY", "Daftar tidak tersedia.")
        val meta = result.meta ?: throw ApiError("META", "Halaman tidak tersedia.")
        if (meta.page != page || (meta.hasNext && items.isEmpty())) {
            throw ApiError("PAGE", "Urutan halaman berubah. Muat ulang.")
        }
        return ContactPage(items, meta.totalItems, if (meta.hasNext) page + 1 else null)
    }

    suspend fun findPhone(user: StaffProfile, number: String): Contact {
        permit(Directory.CUSTOMER.allows(user))
        require(validMobile(number)) { "Nomor HP harus 8–20 digit." }
        return api.phone(number).required()
    }

    suspend fun detail(user: StaffProfile, type: Directory, id: Long): Contact {
        permit(type.allows(user))
        return when (type) {
            Directory.CUSTOMER -> api.customer(id)
            Directory.SUPPLIER -> api.supplier(id)
        }.required()
    }

    suspend fun save(user: StaffProfile, type: Directory, id: Long?, draft: ContactDraft): Contact {
        permit(type.allows(user))
        val body = draft.checkedFor(type)
        return when (type) {
            Directory.CUSTOMER -> if (id == null) api.addCustomer(body) else api.editCustomer(id, body)
            Directory.SUPPLIER -> if (id == null) api.addSupplier(body) else api.editSupplier(id, body)
        }.required()
    }

    suspend fun remove(user: StaffProfile, type: Directory, row: Contact) {
        permit(type.canDelete(user))
        if (row.totalTransactions != 0) throw ApiError("DATA_IN_USE", "Riwayat belanja harus kosong.")
        val response = api.deleteCustomer(row.id)
        if (response.code() != 204) response.checked()
    }

    suspend fun history(user: StaffProfile, id: Long): List<MemberSale> {
        permit(Directory.CUSTOMER.allows(user) && "SALES_HISTORY" in user.menus)
        val own = user.id.takeIf { user.role == "CASHIER" }
        return api.sales(id, own).required().filter {
            it.customer?.id == id && (own == null || it.cashier?.id == own)
        }
    }
}
