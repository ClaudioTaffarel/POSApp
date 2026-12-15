package com.app.pos.feature.store.data

data class StoreInfo(
    val storeName: String, val currency: String? = null,
    val phone: String? = null, val taxPercent: Double? = null,
    val cashierMaxDiscountPercent: Double? = null
)
