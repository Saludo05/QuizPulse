package com.example.quizpulse.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.quizpulse.data.models.ParticipantData
import com.example.quizpulse.repository.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class StudentJoinViewModel : ViewModel() {
    private val sessionRepository = SessionRepository()

    private val _joinState = MutableStateFlow<JoinResult>(JoinResult.Idle)
    val joinState: StateFlow<JoinResult> = _joinState

    fun joinRoom(pin: String, name: String, uid: String) {
        if (pin.length != 6) {
            _joinState.value = JoinResult.Error("Enter a valid 6-digit PIN")
            return
        }

        viewModelScope.launch {
            _joinState.value = JoinResult.Loading
            sessionRepository.joinSession(pin, name, uid)
                .onSuccess { _joinState.value = JoinResult.Success(pin) }
                .onFailure { _joinState.value = JoinResult.Error(it.message ?: "Failed to join") }
        }
    }

    sealed class JoinResult {
        object Idle : JoinResult()
        object Loading : JoinResult()
        data class Success(val pin: String) : JoinResult()
        data class Error(val message: String) : JoinResult()
    }
}
