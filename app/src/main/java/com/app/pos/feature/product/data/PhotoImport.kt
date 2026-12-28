package com.app.pos.feature.product.data

import com.app.pos.feature.auth.data.StaffProfile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream
import java.util.zip.ZipInputStream

// Baca di memori, tanpa mengekstrak path dari ZIP ke penyimpanan perangkat.
internal fun photoArchive(stream: InputStream): Map<String, ByteArray> {
    val result = linkedMapOf<String, ByteArray>()
    var total = 0
    ZipInputStream(stream.bounded(4_000_000).inputStream()).use { zip ->
        while (true) {
            val file = zip.nextEntry ?: break
            val sku = file.name.removeSuffix(".webp")
            require(file.name == "$sku.webp" && validProductCode(sku) && sku !in result && result.size < 30) {
                "Pilih ZIP WebP tanpa folder atau SKU ganda."
            }
            val bytes = zip.bounded(500_000)
            total += bytes.size
            require(total <= 4_000_000 && bytes.size > 12 &&
                    String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                    String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP") { "Periksa file $sku." }
            result[sku] = bytes
        }
    }
    require(result.isNotEmpty()) { "ZIP tidak berisi foto WebP." }
    return result
}

internal data class PhotoPair(val product: Product, val bytes: ByteArray)

internal fun Product.photoRequest(url: String): ProductRequest {
    require(imageUrl.isNullOrBlank() && id > 0 && url.isNotBlank())
    return ProductRequest(sku, barcode, name, description, requireNotNull(category?.id),
        unit, requireNotNull(costPrice), sellingPrice, minStock, null, active, url)
}

internal class PhotoImport(
    private val products: ProductRepository,
    private val user: StaffProfile,
    private val sessionValid: () -> Boolean,
    private val upload: suspend (ByteArray) -> String = ProductPhotos::upload
) {
    private suspend fun checkAccess() {
        currentCoroutineContext().ensureActive()
        require(user.role == "ADMIN" && user.canEditProducts() && sessionValid()) {
            "Periksa sesi dan izin Admin."
        }
    }

    suspend fun match(sku: String, bytes: ByteArray): PhotoPair? {
        checkAccess()
        val p = products.byCode(user, sku)
        if (p.sku != sku || !p.imageUrl.isNullOrBlank() || p.id <= 0 ||
            p.category == null || p.costPrice == null) return null
        return PhotoPair(p, bytes)
    }

    suspend fun save(pair: PhotoPair) {
        checkAccess()
        val p = pair.product
        val before = products.detail(user, p.id)
        require(before.id == p.id && before.sku == p.sku && before.imageUrl.isNullOrBlank() &&
                before.name == p.name && before.costPrice != null && before.category != null) {
            "Produk berubah atau sudah punya foto."
        }
        checkAccess()
        val url = upload(pair.bytes)
        checkAccess()
        // PUT memakai data terbaru dan tidak pernah membawa stok awal.
        val latest = products.detail(user, p.id)
        require(latest == before) { "Produk berubah saat upload. Periksa ulang." }
        checkAccess()
        val result = products.save(user, p.id, latest.photoRequest(url))
        checkAccess()
        require(result.id == p.id && products.detail(user, p.id).let {
            it.id == p.id && it.sku == p.sku && it.imageUrl == url
        }) { "URL belum terverifikasi. Periksa produk." }
    }
}

