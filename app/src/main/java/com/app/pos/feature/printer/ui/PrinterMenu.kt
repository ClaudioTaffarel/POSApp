package com.app.pos.feature.printer.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.app.pos.feature.printer.data.*
import com.app.pos.feature.sales.data.Receipt
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*

class PrinterMenu(private val host: Fragment, private val userId: () -> Long?) {
    private var sending = false
    private val permission = host.registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) choose() else toast("Izin ditolak. Aktifkan Perangkat di sekitar di pengaturan aplikasi.")
    }
    private fun allowed() = Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(
        host.requireContext(), Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    private fun toast(text: String) {
        host.context?.let { Toast.makeText(it, text, Toast.LENGTH_LONG).show() }
    }
    private fun store() = userId()?.let { PrinterStore(host.requireContext(),it) }
    private fun dialog() = MaterialAlertDialogBuilder(host.requireContext())

    fun preview(ticket: Receipt, copy: Boolean = false) {
        val ctx = host.requireContext()
        val paper = TextView(ctx).apply {
            typeface = Typeface.MONOSPACE
            textSize = 14f
            setPadding(32,16,32,16)
            text = ReceiptPaper.text(ticket,copy)
        }
        val scroll = ScrollView(ctx).apply { addView(HorizontalScrollView(ctx).apply { addView(paper) }) }
        dialog().setTitle("Struk 58 mm").setView(scroll).setPositiveButton("Tutup",null)
            .show().untilViewEnds(host)
    }

    fun settings() {
        val prefs = store() ?: return
        val p = prefs.read()
        val selected = p.address.isNotBlank()
        val labels = mutableListOf("Pilih printer", "Pratinjau tes")
        if (selected) labels.addAll(listOf("Tes cetak", "Jumlah salinan · ${p.copies}",
            "Cetak otomatis · " + if (p.automatic) "Aktif" else "Nonaktif",
            "Pemotong · " + if (p.cut) "Aktif" else "Nonaktif", "Lupakan printer"))
        dialog().setTitle(if (selected) p.name else "Printer struk")
            .setItems(labels.toTypedArray()) { _, i ->
                when (i) {
                    0 -> if (allowed()) choose() else if (Build.VERSION.SDK_INT >= 31)
                        permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    1 -> preview(ReceiptPaper.sample)
                    2 -> print(ReceiptPaper.sample, false)
                    3 -> dialog().setTitle("Jumlah lembar").setItems(arrayOf("1","2","3")) { _, n ->
                        prefs.save(p.copy(copies = n + 1)); settings()
                    }.show().untilViewEnds(host)
                    4 -> { prefs.save(p.copy(automatic = !p.automatic)); settings() }
                    5 -> { prefs.save(p.copy(cut = !p.cut)); settings() }
                    6 -> { prefs.save(PrinterOptions()); settings() }
                }
            }.setNegativeButton("Tutup",null).show().untilViewEnds(host)
    }

    private fun choose() {
        if (host.view == null) return
        val id = userId() ?: return
        val ctx = host.requireContext().applicationContext
        host.viewLifecycleOwner.lifecycleScope.launch {
            val devices = try { ReceiptPrinter.devices(ctx) }
            catch (e: CancellationException) { throw e }
            catch (e: IllegalStateException) { toast(e.message.orEmpty()); return@launch }
            catch (_: Exception) { toast("Tidak bisa membaca perangkat. Periksa izin Bluetooth."); return@launch }
            if (devices.isEmpty()) { toast("Pasangkan printer di pengaturan Bluetooth Android."); return@launch }
            if (id != userId() || !host.isResumed) return@launch
            dialog().setTitle("Pilih printer")
                .setItems(devices.map { it.name + "\n" + it.address }.toTypedArray()) { _, i ->
                    if (id == userId()) { store()?.save(devices[i]); settings() }
                }.setNegativeButton("Batal",null).show().untilViewEnds(host)
        }
    }

    fun print(ticket: Receipt, reprint: Boolean, auto: Boolean = false) {
        val p = store()?.read() ?: return
        if (auto && !p.automatic) return
        if (sending) { toast("Masih mengirim ke printer."); return }
        if (p.address.isBlank()) { settings(); return }
        if (!allowed()) { toast("Buka Printer struk → Pilih printer untuk memberi izin."); return }
        val ctx = host.requireContext().applicationContext
        sending = true
        host.viewLifecycleOwner.lifecycleScope.launch {
            try {
                val count = if (ticket.status == "TEST") 1 else p.copies
                ReceiptPrinter.send(ctx, p, ReceiptPaper.bytes(ticket, count, p.cut, reprint))
                toast("Data terkirim ke ${p.name}. Periksa hasil cetak.")
            } catch (_: TimeoutCancellationException) {
                toast("Waktu habis. Periksa kertas sebelum mencetak ulang.")
            } catch (e: CancellationException) { throw e }
            catch (e: IllegalStateException) { toast(e.message.orEmpty()) }
            catch (_: Exception) { toast("Periksa koneksi dan kertas sebelum mencoba lagi.") }
            finally { sending = false }
        }
    }
}
