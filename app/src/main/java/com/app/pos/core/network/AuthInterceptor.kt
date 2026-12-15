package com.app.pos.core.network

import com.app.pos.core.session.TokenStore
import okhttp3.*
import java.io.IOException

// Khusus client privat. Jangan kirim token ke host lain.
class AuthInterceptor(private val store: TokenStore, private val base: HttpUrl) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val url = req.url
        if (url.scheme != base.scheme || url.host != base.host || url.port != base.port ||
            !url.encodedPath.startsWith(base.encodedPath)) throw IOException("Tujuan API tidak sesuai.")
        val s = store.current ?: throw IOException("Sesi tidak tersedia.")
        return chain.proceed(req.newBuilder().header("Authorization", "Bearer ${s.access}")
            .tag(SessionTag::class.java, SessionTag(s.id)).build())
    }
}

class SessionTag(val id: String)
