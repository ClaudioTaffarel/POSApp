package com.app.pos.feature.auth.data

import android.os.Build
import com.app.pos.core.network.*
import com.app.pos.core.session.SessionStore
import kotlinx.coroutines.*

class AuthRepository(
    private val publicApi: PublicAuthApi,
    private val api: AuthApi,
    private val sessions: SessionStore
) {
    suspend fun login(username: String, password: String) {
        val body = LoginRequest(username.trim(), password, "${Build.MANUFACTURER} ${Build.MODEL}")
        sessions.login(publicApi.login(body).required())
    }

    suspend fun profile(): StaffProfile {
        val before = sessions.current ?: throw ApiError("SESSION", "Masuk kembali.")
        val user = api.me().required()
        if (before.userId != user.id || sessions.current?.id != before.id) {
            sessions.clear(before.id)
            throw ApiError("SESSION", "Sesi berubah. Masuk kembali.")
        }
        return user
    }

    suspend fun changePassword(body: PasswordRequest) {
        api.changePassword(body).checked()
    }

    suspend fun logout() = withContext(NonCancellable) {
        val id = sessions.current?.id ?: return@withContext true
        val confirmed = try {
            api.logout().checked()
            true
        } catch (_: Exception) {
            false
        }
        sessions.clear(id)
        confirmed
    }
}
