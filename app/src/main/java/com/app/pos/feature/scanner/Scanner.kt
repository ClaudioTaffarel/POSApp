package com.app.pos.feature.scanner

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.app.pos.feature.product.data.validProductCode
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.*

// Simpan sebagai String agar angka nol di depan tetap ada.
internal fun productScan(raw: String?): String? = raw?.trim()?.takeIf(::validProductCode)

internal fun readPixels(width: Int, height: Int, pixels: IntArray): String? {
    val image = RGBLuminanceSource(width, height, pixels)
    val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    fun decode(source: LuminanceSource): String? = try {
        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    } catch (_: NotFoundException) { null }
    decode(image)?.let { return it }
    // Foto barcode satu dimensi bisa tersimpan menyamping.
    val rotated = IntArray(pixels.size)
    for (y in 0 until height) for (x in 0 until width)
        rotated[x * height + height - 1 - y] = pixels[y * width + x]
    return decode(RGBLuminanceSource(height, width, rotated))
}

private fun readPhoto(resolver: ContentResolver, uri: Uri): String? {
    if (uri.scheme != "content") return null
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    if (opts.outWidth < 1 || opts.outHeight < 1) return null
    opts.inJustDecodeBounds = false
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 1800)
        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
    val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: return null
    val w = bmp.width
    val h = bmp.height
    val pixels = IntArray(w * h)
    try { bmp.getPixels(pixels, 0, w, 0, 0, w, h) } finally { bmp.recycle() }
    return readPixels(w, h, pixels)
}

// Buat satu instance sebagai properti Fragment, sebelum onCreate.
class Scanner(private val host: Fragment, private val onCode: (String) -> Unit) {
    private var reading: Job? = null
    private val camera = host.registerForActivityResult(ScanContract()) { result ->
        result.contents?.let { raw -> process { raw } }
    }
    private val photo = host.registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val resolver = host.requireContext().applicationContext.contentResolver
            process { readPhoto(resolver, uri) }
        }
    }

    private fun process(read: () -> String?) {
        if (host.view == null || reading?.isActive == true) return
        val owner = host.viewLifecycleOwner
        reading = owner.lifecycleScope.launch {
            val raw = try { withContext(Dispatchers.IO) { read() } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            owner.lifecycle.withResumed {
                val code = productScan(raw)
                when {
                    raw == null -> notifyUser("Barcode tidak terbaca. Coba gambar yang lebih jelas.")
                    code == null -> notifyUser("Isi barcode bukan kode produk yang valid.")
                    else -> onCode(code)
                }
            }
        }
    }

    private fun notifyUser(message: String) {
        host.context?.let { Toast.makeText(it, message, Toast.LENGTH_SHORT).show() }
    }

    fun open() {
        if (!host.isResumed || reading?.isActive == true) return
        MaterialAlertDialogBuilder(host.requireContext())
            .setTitle("Pindai produk")
            .setItems(arrayOf("Kamera", "Pilih gambar")) { _, index ->
                try {
                    if (index == 0) camera.launch(ScanOptions()
                        .setPrompt("Arahkan kamera ke satu barcode")
                        .setBeepEnabled(false)
                        .setBarcodeImageEnabled(false))
                    else photo.launch("image/*")
                } catch (_: android.content.ActivityNotFoundException) {
                    notifyUser("Pemindai tidak tersedia. Masukkan kode manual.")
                }
            }
            .setNegativeButton("Batal", null)
            .show().untilViewEnds(host)
    }
}