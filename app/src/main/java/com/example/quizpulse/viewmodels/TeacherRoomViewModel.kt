package com.example.quizpulse.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.repository.QuizRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TeacherRoomViewModel : ViewModel() {
    private val quizRepository = QuizRepository()

    private val _quizzes = MutableStateFlow<List<Quiz>>(emptyList())
    val quizzes: StateFlow<List<Quiz>> = _quizzes

    fun observeLiveQuizzes(uidInput: String = "") {
        val uid = uidInput.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
        quizRepository.observeMyQuizzes(uid) { list ->
            _quizzes.value = list
        }
    }

    fun loadQuizzes(uid: String) {
        val finalUid = uid.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
        viewModelScope.launch {
            quizRepository.getMyQuizzes(finalUid)
                .onSuccess { _quizzes.value = it }
        }
    }

    fun saveQuiz(quiz: Quiz, uidInput: String = "") {
        val uid = uidInput.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
        viewModelScope.launch {
            quizRepository.createQuiz(quiz, uid)
        }
    }

    fun deleteQuiz(quiz: Quiz, uidInput: String = "") {
        val uid = uidInput.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
        _quizzes.value = _quizzes.value.filter { it != quiz && (quiz.id.isBlank() || it.id != quiz.id) }

        if (quiz.id.isNotBlank()) {
            viewModelScope.launch {
                quizRepository.deleteQuiz(quiz.id, uid)
            }
        }
    }

    fun detachListeners() {
        quizRepository.detachListeners()
    }

    override fun onCleared() {
        super.onCleared()
        quizRepository.detachListeners()
    }
}
