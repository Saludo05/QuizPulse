package com.example.quizpulse.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.quizpulse.data.models.AuthState
import com.example.quizpulse.repository.AuthRepository
import com.example.quizpulse.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SplashViewModel : ViewModel() {
    private val authRepository = AuthRepository()
    private val userRepository = UserRepository()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState

    init {
        checkAuth()
    }

    private fun checkAuth() {
        val user = authRepository.currentUser
        if (user != null) {
            viewModelScope.launch {
                userRepository.fetchUserProfile(user.uid)
                    .onSuccess { _authState.value = AuthState.Authenticated(it) }
                    .onFailure { _authState.value = AuthState.Error(it.message ?: "Failed to fetch profile") }
            }
        } else {
            _authState.value = AuthState.Unauthenticated
        }
    }
}
