package com.example.quizpulse

data class Player(
    val name: String,
    var status: String = "Not Ready",
    var score: Int = 0,
    var totalCorrect: Int = 0,
    var isConnected: Boolean = true,
    var streak: Int = 0,
    var lastReaction: String? = null
)
