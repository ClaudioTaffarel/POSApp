package com.app.pos.feature.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.BuildConfig
import com.app.pos.core.network.userMessage
import com.app.pos.core.session.SessionStore
import com.app.pos.feature.system.data.SystemRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class SplashUiState(
    val message: String = "Memeriksa server…",
    val checking: Boolean = true,
    val connected: Boolean = false,
    val signedIn: Boolean = false
)

class SplashViewModel(
    private val system: SystemRepository,
    private val sessions: SessionStore
) : ViewModel() {
    private val current = MutableStateFlow(SplashUiState())
    val state = current.asStateFlow()
    private var job: Job? = null
    init { checkServer() }

    fun checkServer() {
        if (job?.isActive == true) return
        current.value = SplashUiState()
        job = viewModelScope.launch {
            if (BuildConfig.BASE_URL.contains("example.invalid")) {
                current.value = SplashUiState("Isi alamat server di pos-url.txt lalu Sync dan Run lagi.", false)
                return@launch
            }
            try {
                val data = system.ping()
                sessions.restore()
                current.value = SplashUiState(
                    "Server terhubung  •  v${data.version}\n${data.serverTime}",
                    checking = false, connected = true, signedIn = sessions.current != null
                )
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { current.value = SplashUiState(e.userMessage(), false) }
        }
    }
}
