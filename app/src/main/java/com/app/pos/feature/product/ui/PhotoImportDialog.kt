package com.app.pos.feature.product.ui

import android.graphics.BitmapFactory
import android.net.Uri
import android.view.Gravity
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.app.pos.core.network.ApiError
import com.app.pos.feature.product.data.*
import com.app.pos.navigation.untilViewEnds
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*

private fun Fragment.reportPhotos(title: String, message: String) {
    MaterialAlertDialogBuilder(requireContext()).setTitle(title).setMessage(message)
        .setPositiveButton("Tutup", null).show().untilViewEnds(this)
}

private fun Fragment.photoWork(block: suspend (TextView) -> Unit) {
    val ctx = requireContext()
    val pad = (24 * resources.displayMetrics.density).toInt()
    val label = TextView(ctx).apply { setPadding(pad, pad, pad, pad); textSize = 16f }
    val dialog = MaterialAlertDialogBuilder(ctx).setView(label).setCancelable(false).show()
    dialog.untilViewEnds(this)
    viewLifecycleOwner.lifecycleScope.launch {
        try {
            block(label)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reportPhotos("Impor berhenti", when (e) {
                is IllegalArgumentException, is ApiError -> e.message ?: "Cek data produk."
                else -> "Periksa ZIP, jaringan dan sesi. Muat ulang produk sebelum mencoba lagi."
            })
        } finally {
            dialog.dismiss()
        }
    }
}

internal fun Fragment.inspectPhotos(uri: Uri, importer: PhotoImport, refresh: () -> Unit) {
    if (uri.scheme != "content") return
    val ctx = requireContext()
    photoWork { progress ->
        progress.text = "Membaca ZIP…"
        val archive = withContext(Dispatchers.IO) {
            requireNotNull(ctx.contentResolver.openInputStream(uri)).use { photoArchive(it) }.also {
                for ((sku, bytes) in it) {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    require(opts.outMimeType == "image/webp" && opts.outWidth in 1..1024 &&
                            opts.outHeight in 1..1024) { "Periksa foto $sku." }
                }
            }
        }
        val pairs = mutableListOf<PhotoPair>()
        val skipped = mutableListOf<String>()
        for ((i, entry) in archive.entries.withIndex()) {
            progress.text = "Cek SKU ${i + 1}/${archive.size}  ·  ${entry.key}"
            val match = try { importer.match(entry.key, entry.value) } catch (e: ApiError) {
                if (e.code in setOf("HTTP_404","NOT_FOUND","PRODUCT_NOT_FOUND")) null else throw e
            }
            if (match == null) skipped += entry.key else pairs += match
        }
        val note = if (skipped.isEmpty()) "" else
            "Dilewati (sudah ada foto, SKU tidak cocok atau data kurang)\n" + skipped.joinToString()
        if (pairs.isEmpty()) {
            reportPhotos("Tidak ada foto baru", note)
            return@photoWork
        }
        fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val all = CheckBox(ctx).apply { text = "Pilih semua (${pairs.size})" }
        col.addView(all)
        val checks = pairs.map { pair ->
            val row = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(5), 0, dp(5))
            }
            row.addView(ImageView(ctx).apply {
                showProductPhoto(viewLifecycleOwner, null, pair.bytes)
            }, dp(54), dp(54))
            val check = CheckBox(ctx).apply {
                text = "${pair.product.sku}\n${pair.product.name}"
                minHeight = dp(52)
            }
            row.addView(check, LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(row, -1, -2)
            check
        }
        all.setOnClickListener { checks.forEach { it.isChecked = all.isChecked } }
        checks.forEach { box -> box.setOnClickListener { all.isChecked = checks.all { it.isChecked } } }
        if (note.isNotEmpty()) col.addView(TextView(ctx).apply { text = note })
        val dialog = MaterialAlertDialogBuilder(ctx).setTitle("Cocokkan foto")
            .setView(ScrollView(ctx).apply { addView(col) })
            .setNegativeButton("Batal", null).setPositiveButton("Lanjut", null).show()
        dialog.untilViewEnds(this)
        dialog.getButton(-1).setOnClickListener {
            val chosen = pairs.filterIndexed { i, _ -> checks[i].isChecked }
            if (chosen.isEmpty()) {
                Toast.makeText(ctx, "Pilih minimal satu foto.", Toast.LENGTH_SHORT).show()
            } else {
                MaterialAlertDialogBuilder(ctx).setTitle("Impor ${chosen.size} foto?")
                    .setMessage("Foto akan diunggah ke Cloudinary dengan URL publik. URL disimpan ke produk yang dipilih.")
                    .setNegativeButton("Kembali", null).setPositiveButton("Impor") { _, _ ->
                        dialog.dismiss()
                        importSelected(chosen, importer, refresh)
                    }.show().untilViewEnds(this)
            }
        }
    }
}

private fun Fragment.importSelected(rows: List<PhotoPair>, importer: PhotoImport, refresh: () -> Unit) {
    photoWork { progress ->
        var done = 0
        try {
            for (row in rows) {
                progress.text = "Impor ${done + 1}/${rows.size}  ·  ${row.product.sku}"
                importer.save(row)
                done++
            }
            reportPhotos("Impor selesai", "$done foto berhasil diverifikasi.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = if (e is IllegalArgumentException || e is ApiError) e.message else "Cek jaringan dan sesi."
            reportPhotos("Terverifikasi $done dari ${rows.size}",
                "Berhenti di ${rows[done].product.sku}. $reason\nPeriksa produk dan Cloudinary sebelum mengulang.")
        } finally {
            if (currentCoroutineContext().isActive) refresh()
        }
    }
}
