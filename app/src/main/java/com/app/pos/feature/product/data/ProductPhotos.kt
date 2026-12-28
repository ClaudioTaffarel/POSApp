package com.app.pos.feature.product.data

import com.app.pos.core.network.apiJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

// Isi dua nilai publik ini. Jangan masukkan API secret atau token POS.
internal object ProductPhotos {
    const val CLOUD_NAME = "deh7hfc0"
    const val UPLOAD_PRESET = "posapp_products"
    val configured get() = CLOUD_NAME.matches(Regex("[a-zA-Z0-9_-]+")) && UPLOAD_PRESET.isNotBlank()

    // Klien terpisah agar header Authorization POS tidak pernah dikirim ke CDN.
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(35, TimeUnit.SECONDS).build()
    }

    fun allowed(url: String, cloud: String = CLOUD_NAME): Boolean {
        val u = url.toHttpUrlOrNull() ?: return false
        return cloud.isNotBlank() && u.isHttps && u.port == 443 && u.host == "res.cloudinary.com" &&
                u.username.isEmpty() && u.password.isEmpty() &&
                u.pathSegments.take(3) == listOf(cloud, "image", "upload") && u.pathSegments.size >= 4
    }

    suspend fun upload(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        require(configured) { "Isi Cloud name dan Upload preset di ProductPhotos.kt." }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("upload_preset", UPLOAD_PRESET)
            .addFormDataPart("file", "product.webp", bytes.toRequestBody("image/webp".toMediaType()))
            .build()
        val request = Request.Builder().url("https://api.cloudinary.com/v1_1/$CLOUD_NAME/image/upload")
            .post(body).build()
        client.newCall(request).execute().use { res ->
            require(res.isSuccessful) { "Upload gagal (${res.code}). Cek cloud, preset unsigned dan izin WebP." }
            val url = apiJson.fromJson(res.body?.string().orEmpty(), UploadResult::class.java)?.secure_url
            require(!url.isNullOrBlank() && allowed(url)) { "URL foto tidak sesuai. Cek Cloudinary." }
            url
        }
    }
    private data class UploadResult(val secure_url: String?)

    fun download(url: String): ByteArray {
        require(allowed(url))
        return client.newCall(Request.Builder().url(url).build()).execute().use {
            if (!it.isSuccessful) throw IOException()
            (it.body ?: throw IOException()).byteStream().bounded(3_000_000)
        }
    }
}

internal fun InputStream.bounded(max: Int): ByteArray {
    val result = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(result.size() + n <= max) { "File terlalu besar." }
        result.write(buffer, 0, n)
    }
    return result.toByteArray()
}
