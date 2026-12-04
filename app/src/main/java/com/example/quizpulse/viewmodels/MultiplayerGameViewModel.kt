package com.example.quizpulse.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.quizpulse.data.models.Question
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.repository.SessionRepository
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MultiplayerGameViewModel : ViewModel() {
    private val sessionRepository = SessionRepository()
    private val rtdb = FirebaseDatabase.getInstance()

    private val _session = MutableStateFlow<LiveSession?>(null)
    val session: StateFlow<LiveSession?> = _session

    private val _questions = MutableStateFlow<List<Question>>(emptyList())
    val questions: StateFlow<List<Question>> = _questions

    fun observeSession(sessionId: String) {
        sessionRepository.observeSession(sessionId) { updatedSession ->
            _session.value = updatedSession
            if (updatedSession != null && _questions.value.isEmpty()) {
                if (updatedSession.questions.isNotEmpty()) {
                    _questions.value = updatedSession.questions
                } else if (updatedSession.quizId.isNotEmpty()) {
                    loadQuestions(updatedSession.quizId)
                }
            }
        }
    }

    private fun loadQuestions(quizId: String) {
        if (quizId.isEmpty()) return
        rtdb.getReference("quizzes").child(quizId).get()
            .addOnSuccessListener { snapshot ->
                val quiz = snapshot.getValue(Quiz::class.java)
                if (quiz != null && quiz.questions.isNotEmpty()) {
                    _questions.value = quiz.questions
                }
            }
    }

    fun submitAnswer(sessionId: String, uid: String, isCorrect: Boolean) {
        viewModelScope.launch {
            sessionRepository.submitAnswer(sessionId, uid, isCorrect)
        }
    }

    fun nextQuestion(sessionId: String, nextIndex: Int) {
        viewModelScope.launch {
            sessionRepository.nextQuestion(sessionId, nextIndex)
        }
    }

    fun finishGame(sessionId: String) {
        viewModelScope.launch {
            sessionRepository.endSession(sessionId)
        }
    }
}
