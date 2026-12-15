package com.app.pos.feature.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.pos.core.network.ApiError
import com.app.pos.core.network.userMessage
import com.app.pos.feature.auth.data.AuthRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class LoginUiState(
    val busy: Boolean = false,
    val success: Boolean = false,
    val error: String? = null,
    val fields: Map<String, String> = emptyMap()
)

class LoginViewModel(private val auth: AuthRepository) : ViewModel() {
    private val current = MutableStateFlow(LoginUiState())
    val state = current.asStateFlow()

    fun login(username: String, password: String) {
        if (current.value.busy || current.value.success) return
        if (username.isBlank() || password.isBlank()) return
        current.value = LoginUiState(busy = true)
        viewModelScope.launch {
            try {
                auth.login(username, password)
                current.value = LoginUiState(success = true)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                current.value = LoginUiState(
                    error = e.userMessage(),
                    fields = (e as? ApiError)?.fields.orEmpty()
                )
            }
        }
    }
}
