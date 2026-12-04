package com.example.quizpulse.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.quizpulse.data.models.AuthState
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.repository.AuthRepository
import com.example.quizpulse.repository.UserRepository
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class RegisterViewModel : ViewModel() {
    private val authRepository = AuthRepository()
    private val userRepository = UserRepository()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState

    fun register(name: String, email: String, pass: String, confirmPass: String, role: String) {
        if (name.isBlank() || email.isBlank() || pass.isBlank()) {
            _authState.value = AuthState.Error("All fields are required")
            return
        }
        if (pass != confirmPass) {
            _authState.value = AuthState.Error("Passwords do not match")
            return
        }

        viewModelScope.launch {
            _authState.value = AuthState.Loading
            authRepository.register(email, pass)
                .onSuccess { user ->
                    val profile = UserProfile(uid = user.uid, email = email, displayName = name, role = role)
                    viewModelScope.launch {
                        userRepository.saveUserProfile(profile)
                    }
                    _authState.value = AuthState.Authenticated(profile)
                }
                .onFailure { e ->
                    val msg = when (e) {
                        is FirebaseAuthException -> e.message ?: "Firebase authentication error"
                        else -> e.localizedMessage ?: "Registration failed. Please check your network or Firebase setup."
                    }
                    _authState.value = AuthState.Error(msg)
                }
        }
    }
}
