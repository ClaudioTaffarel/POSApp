package com.app.pos.core.network

import retrofit2.Response

val apiJson = com.google.gson.Gson()

data class FieldError(val field: String, val message: String)

data class PageMeta(
    val page: Int,
    val size: Int,
    val totalItems: Int,
    val totalPages: Int,
    val hasNext: Boolean
)

data class ApiResponse<T>(
    val success: Boolean,
    val data: T? = null,
    val message: String = "",
    val errorCode: String? = null,
    val errors: List<FieldError>? = null,
    val meta: PageMeta? = null
)

class ApiError(
    val code: String,
    override val message: String,
    val fields: Map<String, String> = emptyMap()
) : Exception(message)

fun <T> Response<ApiResponse<T>>.checked(): ApiResponse<T> {
    val result = body()
    if (isSuccessful && result?.success == true) return result
    val raw = errorBody()?.use { it.string() }
    val failure = result ?: raw?.let { parseFailure(it) }
    throw ApiError(
        failure?.errorCode ?: "HTTP_${code()}",
        failure?.message?.takeIf { it.isNotBlank() } ?: "Server memberi respons ${code()}.",
        failure?.errors.orEmpty().associate { it.field to it.message }
    )
}

fun parseFailure(raw: String) = runCatching {
    apiJson.fromJson(raw, ApiResponse::class.java)
}.getOrNull()

fun <T : Any> Response<ApiResponse<T>>.required(): T =
    checked().data ?: throw ApiError("EMPTY", "Server tidak mengirim data yang dibutuhkan.")

fun Exception.userMessage(): String = when (this) {
    is ApiError -> message
    is java.net.SocketTimeoutException -> "Server terlalu lama merespons."
    is java.io.IOException -> "Koneksi terputus. Periksa jaringan."
    is com.google.gson.JsonParseException -> "Data belum bisa dibaca."
    else -> "Ada masalah saat memproses data. Coba lagi."
}
