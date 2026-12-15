package com.app.pos.feature.master.data

data class MasterInfo(val paymentMethods: List<PaymentMethod>)

data class PaymentMethod(val code: String, val label: String, val description: String? = null)
