package com.example.quizpulse.viewmodels

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.repository.SessionRepository
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class LobbyViewModel : ViewModel() {
    private val sessionRepository = SessionRepository()
    private val rtdb = FirebaseDatabase.getInstance()

    private val _session = MutableStateFlow<LiveSession?>(null)
    val session: StateFlow<LiveSession?> = _session

    private val _quiz = MutableStateFlow<Quiz?>(null)
    val quiz: StateFlow<Quiz?> = _quiz

    fun createSession(quiz: Quiz, teacherName: String, teacherId: String) {
        val pin = (100000..999999).random().toString()

        val newSession = LiveSession(
            quizId = quiz.id,
            hostTeacherId = teacherId,
            pin = pin,
            status = "Waiting",
            participants = emptyMap(),
            questions = quiz.questions
        )

        // Immediately update state so room PIN displays instantly
        _session.value = newSession
        _quiz.value = quiz

        viewModelScope.launch {
            sessionRepository.createSession(newSession)
                .onSuccess { id ->
                    val updatedSession = newSession.copy(id = id)
                    _session.value = updatedSession
                    observeSession(id)
                }
        }
    }

    fun loadSessionByPin(pin: String) {
        rtdb.getReference("pins").child(pin).get().addOnSuccessListener { snapshot ->
            val sessionId = snapshot.getValue(String::class.java) ?: pin
            observeSession(sessionId)
        }
    }

    fun updateReadyStatus(uid: String, isReady: Boolean) {
        val current = _session.value ?: return
        if (current.id.isNotEmpty() && uid.isNotEmpty()) {
            viewModelScope.launch {
                sessionRepository.updateReadyStatus(current.id, current.pin, uid, isReady)
            }
        }
    }

    fun startSession(force: Boolean = false, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val current = _session.value ?: return
        if (current.id.isEmpty()) return

        if (force) {
            Log.d("StartSession", "startSession second-gate forced: host bypassed ready check")
            viewModelScope.launch {
                val result = sessionRepository.startSession(current.id, current.pin)
                onResult(result.isSuccess, if (result.isSuccess) "Started" else "Failed: ${result.exceptionOrNull()?.message}")
            }
            return
        }

        // Re-check participants map (C2: exclude host)
        val hostUid = current.hostTeacherId
        val notReadyParticipants = current.participants.entries.filter { (uid, data) ->
            val isHost = (uid == hostUid) || data.displayName.contains("(Host)", ignoreCase = true)
            !isHost && !data.ready
        }

        if (notReadyParticipants.isNotEmpty()) {
            val names = notReadyParticipants.map { it.value.displayName }
            Log.w("StartSession", "startSession second-gate blocked: ${names.size} not ready -> $names")
            onResult(false, "Start blocked — a student un-marked ready. Try again.")
            return
        }

        Log.d("StartSession", "startSession second-gate approved: all students ready")
        viewModelScope.launch {
            val result = sessionRepository.startSession(current.id, current.pin)
            onResult(result.isSuccess, if (result.isSuccess) "Started" else "Failed: ${result.exceptionOrNull()?.message}")
        }
    }

    private fun observeSession(sessionId: String) {
        sessionRepository.observeSession(sessionId) { updatedSession ->
            if (updatedSession != null) {
                _session.value = updatedSession
                if (_quiz.value == null && updatedSession.questions.isNotEmpty()) {
                    _quiz.value = Quiz(id = updatedSession.quizId, questions = updatedSession.questions)
                }

                updatedSession.participants.forEach { (uid, data) ->
                    Log.d("LobbyViewModel", "participant ready updated uid=$uid ready=${data.ready}")
                }
            }
        }
    }
}
