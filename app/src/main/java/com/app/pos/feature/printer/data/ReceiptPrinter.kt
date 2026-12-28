package com.app.pos.feature.printer.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import kotlinx.coroutines.*
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PrinterOptions(val address: String = "", val name: String = "",
                          val copies: Int = 1, val automatic: Boolean = false, val cut: Boolean = false)

class PrinterStore(context: Context, userId: Long) {
    private val prefs = context.getSharedPreferences("printer_$userId", Context.MODE_PRIVATE)
    fun read() = PrinterOptions(prefs.getString("address", null).orEmpty(),
        prefs.getString("name", null).orEmpty(), prefs.getInt("copies",1).coerceIn(1,3),
        prefs.getBoolean("auto",false), prefs.getBoolean("cut",false))
    fun save(p: PrinterOptions) {
        prefs.edit().putString("address", p.address).putString("name", p.name)
            .putInt("copies", p.copies).putBoolean("auto", p.automatic)
            .putBoolean("cut", p.cut).apply()
    }
}

// Pemanggil mengecek BLUETOOTH_CONNECT sebelum mengakses perangkat yang sudah dipasangkan.
@SuppressLint("MissingPermission")
object ReceiptPrinter {
    private val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private fun paired(ctx: Context) = ctx.getSystemService(BluetoothManager::class.java)
        ?.adapter?.also { check(it.isEnabled) { "Aktifkan Bluetooth terlebih dahulu." } }
        ?.bondedDevices ?: error("Bluetooth tidak tersedia di perangkat ini.")

    suspend fun devices(ctx: Context) = withContext(Dispatchers.IO) {
        paired(ctx).map { PrinterOptions(it.address, it.name ?: "Bluetooth") }.sortedBy { it.name }
    }

    suspend fun send(ctx: Context, p: PrinterOptions, payload: ByteArray) = withContext(Dispatchers.IO) {
        val device = paired(ctx).firstOrNull { it.address == p.address }
            ?: error("Pilih ulang printer yang sudah dipasangkan.")
        val socket = device.createRfcommSocketToServiceRecord(spp)
        try {
            // close() memutus connect atau write yang masih memblokir saat waktu habis.
            withTimeout(5000L) {
                suspendCancellableCoroutine<Unit> { result ->
                    result.invokeOnCancellation { runCatching { socket.close() } }
                    thread(name = "POSApp-SPP") {
                        try {
                            if (!result.isActive) return@thread
                            socket.connect()
                            if (!result.isActive) return@thread
                            socket.outputStream.apply { write(payload); flush() }
                            result.resume(Unit)
                        } catch (e: Exception) { result.resumeWithException(e) }
                    }
                }
            }
        } finally { runCatching { socket.close() } }
    }
}
