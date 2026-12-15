package com.app.pos.core.network

import com.app.pos.core.session.Session
import com.app.pos.core.session.TokenStore
import com.app.pos.feature.auth.data.PublicAuthApi
import com.app.pos.feature.auth.data.RefreshRequest
import kotlinx.coroutines.runBlocking
import okhttp3.*
import java.io.IOException

class TokenAuthenticator(
    private val store: TokenStore,
    private val publicApi: PublicAuthApi
) : Authenticator {
    // Semua request memakai satu instance. Client refresh tidak memakai authenticator.
    @Synchronized
    override fun authenticate(route: Route?, response: Response): Request? {
        val previous = response.request
        val session = store.current ?: return null
        if (previous.tag(SessionTag::class.java)?.id != session.id) return null
        val code = parseFailure(response.peekBody(65536).string())?.errorCode
        if (code != "TOKEN_EXPIRED" || response.priorResponse != null) {
            runBlocking { store.replaceIfCurrent(session, null) }
            return null
        }

        if (previous.header("Authorization") == "Bearer ${session.access}") {
            val res = try {
                publicApi.refresh(RefreshRequest(session.refresh)).execute()
            } catch (e: Exception) {
                throw IOException("Gagal memperbarui sesi.", e)
            }
            if (res.code() == 401 || res.code() == 403) {
                res.errorBody()?.close()
                runBlocking { store.replaceIfCurrent(session, null) }
                return null
            }
            res.errorBody()?.close()
            val dto = res.body()?.takeIf { it.success }?.data ?: throw IOException("Refresh tertunda.")
            if (dto.user.id != session.userId || dto.accessToken.isBlank() || dto.refreshToken.isBlank()) {
                runBlocking { store.replaceIfCurrent(session, null) }
                return null
            }
            val updated = Session.from(dto, session.id)
            if (!runBlocking { store.replaceIfCurrent(session, updated) }) return null
        }
        val valid = store.current?.takeIf { it.id == session.id } ?: return null
        return previous.newBuilder().header("Authorization", "Bearer ${valid.access}").build()
    }
}
