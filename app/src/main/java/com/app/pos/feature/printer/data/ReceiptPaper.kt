package com.app.pos.feature.printer.data

import com.app.pos.feature.sales.data.Receipt
import java.io.ByteArrayOutputStream

object ReceiptPaper {
    val sample = Receipt("TES-001", "TEST",
        "             POSApp\n         TES PRINTER\n12345678901234567890123456789012\n" +
                "--------------------------------\nMi goreng            2 x Rp3.500\nTotal                    Rp7.000\n" +
                "       BUKAN TRANSAKSI")

    fun text(ticket: Receipt, copy: Boolean = false): String {
        require(ticket.receiptText.isNotBlank())
        val raw = buildString {
            if (ticket.status == "VOID") append("***** VOID / DIBATALKAN *****\n")
            if (copy) append("---------- SALINAN ----------\n")
            append(ticket.receiptText)
        }
        // Hanya teks ASCII yang boleh masuk ke badan struk. Perintah ESC/POS dibuat terpisah.
        return raw.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ")
            .map { if (it == '\n' || it in ' '..'~') it else '?' }.joinToString("")
            .split('\n').flatMap { row ->
                row.trimEnd().chunked(32).ifEmpty { listOf("") }
            }.joinToString("\n").trimEnd()
    }

    fun bytes(ticket: Receipt, copies: Int, cut: Boolean, reprint: Boolean): ByteArray {
        require(copies in 1..3)
        val out = ByteArrayOutputStream()
        repeat(copies) { index ->
            out.write(byteArrayOf(27,64))
            out.write(text(ticket, reprint || index > 0).toByteArray(Charsets.US_ASCII))
            out.write(byteArrayOf(10,10,10))
            if (cut) out.write(byteArrayOf(29,86,1))
        }
        return out.toByteArray()
    }
}
