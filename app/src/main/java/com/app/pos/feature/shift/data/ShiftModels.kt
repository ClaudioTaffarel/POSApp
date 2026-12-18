package com.app.pos.feature.shift.data

import com.app.pos.feature.auth.data.StaffProfile
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

data class ShiftCashier(val id: Long, val fullName: String?)
data class ShiftSummary(
    val totalTransactions: Int, val voidTransactions: Int,
    val totalSales: BigDecimal?, val cashSales: BigDecimal?,
    val nonCashSales: BigDecimal?, val expectedCash: BigDecimal?
)
data class ShiftInfo(
    val shiftNo: String, val status: String,
    val id: Long = 0, val cashier: ShiftCashier? = null,
    val openingCash: BigDecimal? = null, val closingCash: BigDecimal? = null,
    val expectedCash: BigDecimal? = null, val cashDifference: BigDecimal? = null,
    val summary: ShiftSummary? = null
) {
    fun expected(): BigDecimal? = summary?.expectedCash ?: expectedCash
}
data class OpenCash(val openingCash: Long, val note: String?)
data class CloseCash(val closingCash: Long, val note: String?)

fun StaffProfile.canRunShift() = role in setOf("ADMIN", "SUPERVISOR", "CASHIER") &&
        "POS" in menus && "SHIFT" in menus

fun shiftMoney(n: BigDecimal?): String = if (n == null) "—" else
    "Rp" + NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).format(n)
