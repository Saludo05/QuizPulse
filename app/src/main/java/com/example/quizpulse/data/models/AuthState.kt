package com.example.quizpulse.data.models

sealed class AuthState {
    object Loading : AuthState()
    data class Authenticated(val userProfile: UserProfile) : AuthState()
    object Unauthenticated : AuthState()
    data class Error(val message: String) : AuthState()
}
