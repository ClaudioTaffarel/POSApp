package com.app.pos.core.session

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.app.pos.core.network.apiJson
import com.app.pos.feature.auth.data.LoginDto
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

private val Context.sessionFile by preferencesDataStore("pos_session")

class Session(
    val id: String, val userId: Long, val access: String, val refresh: String,
    val accessUntil: Long, val refreshUntil: Long
) {
    companion object {
        fun from(dto: LoginDto, id: String = UUID.randomUUID().toString()): Session {
            require(dto.accessToken.isNotBlank() && dto.refreshToken.isNotBlank())
            val now = System.currentTimeMillis()
            return Session(id, dto.user.id, dto.accessToken, dto.refreshToken,
                now + dto.expiresIn * 1000L, now + dto.refreshExpiresIn * 1000L)
        }
    }
}

interface TokenStore {
    val current: Session?
    suspend fun replaceIfCurrent(previous: Session, next: Session?): Boolean
}

class SessionStore(
    private val context: Context,
    private val cipher: SessionCipher
) : TokenStore {
    private val key = stringPreferencesKey("sealed")
    private val lock = Mutex()
    private val value = MutableStateFlow<Session?>(null)
    val changes = value.asStateFlow()
    override val current get() = value.value

    suspend fun restore() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (current != null) return@withLock
            val text = context.sessionFile.data.first()[key] ?: return@withLock
            try {
                value.value = apiJson.fromJson(cipher.decrypt(text), Session::class.java)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                context.sessionFile.edit { it.remove(key) }
            }
        }
    }

    private suspend fun persist(new: Session?) = withContext(NonCancellable + Dispatchers.IO) {
        val encrypted = new?.let { cipher.encrypt(apiJson.toJson(it)) }
        context.sessionFile.edit {
            if (encrypted == null) it.remove(key) else it[key] = encrypted
        }
        value.value = new
    }

    suspend fun login(dto: LoginDto) = lock.withLock { persist(Session.from(dto)) }

    override suspend fun replaceIfCurrent(previous: Session, next: Session?) = lock.withLock {
        if (current !== previous) false else {
            persist(next)
            true
        }
    }

    suspend fun clear(id: String) = lock.withLock {
        if (current?.id == id) persist(null)
    }
}
