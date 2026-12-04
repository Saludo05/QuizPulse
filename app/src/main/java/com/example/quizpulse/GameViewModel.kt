package com.example.quizpulse

import com.example.quizpulse.data.models.Question
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel

class GameViewModel : ViewModel() {

    private val _score = MutableLiveData(0)
    val score: LiveData<Int> = _score

    private val _streak = MutableLiveData(0)
    val streak: LiveData<Int> = _streak

    private val _currentQuestionIndex = MutableLiveData(0)
    val currentQuestionIndex: LiveData<Int> = _currentQuestionIndex

    private val _isGameOver = MutableLiveData(false)
    val isGameOver: LiveData<Boolean> = _isGameOver

    var questions: List<Question> = emptyList()
    var correctAnswersInGame = 0

    fun initGame(questions: List<Question>) {
        this.questions = questions
        _score.value = 0
        _streak.value = 0
        _currentQuestionIndex.value = 0
        _isGameOver.value = false
        correctAnswersInGame = 0
    }

    fun onAnswered(isCorrect: Boolean) {
        if (isCorrect) {
            _score.value = (_score.value ?: 0) + 100
            _streak.value = (_streak.value ?: 0) + 1
            correctAnswersInGame++
        } else {
            _streak.value = 0
        }
    }

    fun nextQuestion() {
        val nextIndex = (_currentQuestionIndex.value ?: 0) + 1
        if (nextIndex < questions.size) {
            _currentQuestionIndex.value = nextIndex
        } else {
            _isGameOver.value = true
        }
    }

    fun restart() {
        _score.value = 0
        _streak.value = 0
        _currentQuestionIndex.value = 0
        _isGameOver.value = false
        correctAnswersInGame = 0
    }
}
