package com.app.pos.feature.product.ui

import android.content.ContentResolver
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import android.widget.ImageView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.app.pos.R
import com.app.pos.feature.product.data.ProductPhotos
import com.app.pos.feature.product.data.bounded
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}
private val slots = Semaphore(3)
private data class PhotoTask(val key: String, var job: Job? = null)

internal fun ImageView.showProductPhoto(owner: LifecycleOwner, url: String?, preview: ByteArray? = null) {
    val old = tag as? PhotoTask
    val key = url.orEmpty()
    if (preview == null && old?.key == key && old.job?.isActive == true) return
    old?.job?.cancel()
    val task = PhotoTask(if (preview == null) key else "local-preview")
    tag = task
    if (!clipToOutline) {
        background = GradientDrawable().apply {
            setColor(context.getColor(R.color.pos_surface_soft))
            cornerRadius = 14f * resources.displayMetrics.density
        }
        clipToOutline = true
    }
    scaleType = ImageView.ScaleType.FIT_CENTER
    setImageResource(R.drawable.ic_photo_empty)
    if (preview == null) {
        if (!ProductPhotos.allowed(key)) return
        cache.get(key)?.let { setImageBitmap(it); return }
    }
    task.job = owner.lifecycleScope.launch {
        try {
            val bitmap = withContext(Dispatchers.IO) {
                slots.withPermit {
                    val bytes = preview ?: ProductPhotos.download(key)
                    decodeSmall(bytes)
                }
            }
            if (tag === task) {
                if (preview == null) cache.put(key, bitmap)
                setImageBitmap(bitmap)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Biarkan ikon jika jaringan atau gambar bermasalah. */ }
    }
}

private fun decodeSmall(bytes: ByteArray): Bitmap {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    val side = maxOf(opts.outWidth, opts.outHeight)
    require(side in 1..16000 && minOf(opts.outWidth, opts.outHeight) > 0)
    opts.inJustDecodeBounds = false
    opts.inSampleSize = 1
    while (side / opts.inSampleSize > 1024) opts.inSampleSize *= 2
    return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts))
}

// Hanya piksel yang dikirim, tanpa metadata lokasi dari galeri.
@Suppress("DEPRECATION")
internal suspend fun preparePhoto(resolver: ContentResolver, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val data = requireNotNull(resolver.openInputStream(uri)).use { it.bounded(12_000_000) }
    val photo = decodeSmall(data)
    val orientation = runCatching {
        ExifInterface(data.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
    }.getOrDefault(1)
    val matrix = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
        }
    }
    val upright = Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, matrix, true)
    val factor = minOf(1f, 640f / maxOf(upright.width, upright.height))
    val scaled = Bitmap.createScaledBitmap(upright, (upright.width * factor).roundToInt().coerceAtLeast(1),
        (upright.height * factor).roundToInt().coerceAtLeast(1), true)
    ByteArrayOutputStream().use { out ->
        check(scaled.compress(Bitmap.CompressFormat.WEBP, 85, out))
        out.toByteArray()
    }
}
