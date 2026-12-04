package com.example.quizpulse

import android.content.Context
import android.content.SharedPreferences

class PreferenceManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("QuizPrefs", Context.MODE_PRIVATE)

    var numQuestions: Int
        get() = prefs.getInt("numQuestions", 10)
        set(value) = prefs.edit().putInt("numQuestions", value).apply()

    var timerSeconds: Int
        get() = prefs.getInt("timerSeconds", 15)
        set(value) = prefs.edit().putInt("timerSeconds", value).apply()

    var selectedTopic: String
        get() = prefs.getString("selectedTopic", "All") ?: "All"
        set(value) = prefs.edit().putString("selectedTopic", value).apply()

    var playerName: String
        get() = prefs.getString("playerName", "Player") ?: "Player"
        set(value) = prefs.edit().putString("playerName", value).apply()

    var bestScore: Int
        get() = prefs.getInt("bestScore", 0)
        set(value) = prefs.edit().putInt("bestScore", value).apply()

    var totalGames: Int
        get() = prefs.getInt("totalGames", 0)
        set(value) = prefs.edit().putInt("totalGames", value).apply()

    var totalCorrect: Int
        get() = prefs.getInt("totalCorrect", 0)
        set(value) = prefs.edit().putInt("totalCorrect", value).apply()

    var totalAttempted: Int
        get() = prefs.getInt("totalAttempted", 0)
        set(value) = prefs.edit().putInt("totalAttempted", value).apply()

    var avatarResId: Int
        get() = prefs.getInt("avatarResId", R.drawable.ic_avatar_default)
        set(value) = prefs.edit().putInt("avatarResId", value).apply()

    fun updateStats(correct: Int, attempted: Int) {
        totalGames += 1
        totalCorrect += correct
        totalAttempted += attempted
    }
}
