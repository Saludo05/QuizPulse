package com.example.quizpulse.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.quizpulse.data.models.AuthState
import com.example.quizpulse.repository.AuthRepository
import com.example.quizpulse.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class LoginViewModel : ViewModel() {
    private val authRepository = AuthRepository()
    private val userRepository = UserRepository()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState

    fun login(email: String, pass: String) {
        if (email.isBlank() || pass.isBlank()) {
            _authState.value = AuthState.Error("Email and Password are required")
            return
        }

        viewModelScope.launch {
            _authState.value = AuthState.Loading
            authRepository.login(email, pass)
                .onSuccess { user ->
                    userRepository.fetchUserProfile(user.uid)
                        .onSuccess { _authState.value = AuthState.Authenticated(it) }
                        .onFailure { _authState.value = AuthState.Error(it.message ?: "Failed to fetch profile") }
                }
                .onFailure { _authState.value = AuthState.Error(it.message ?: "Login failed") }
        }
    }
}
