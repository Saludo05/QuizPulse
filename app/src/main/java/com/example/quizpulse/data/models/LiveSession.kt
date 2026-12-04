package com.example.quizpulse.data.models

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class LiveSession(
    val id: String = "",
    val quizId: String = "",
    val hostTeacherId: String = "",
    val pin: String = "",
    val status: String = "Waiting", // "Waiting", "Active", "Ended"
    val currentQuestionIndex: Int = 0,
    val participants: Map<String, ParticipantData> = emptyMap(),
    val questions: List<Question> = emptyList(),
    val startedAt: Long = System.currentTimeMillis()
) : Parcelable

@Parcelize
data class ParticipantData(
    val displayName: String = "",
    val score: Int = 0,
    val totalCorrect: Int = 0,
    val streak: Int = 0,
    val connected: Boolean = true,
    val ready: Boolean = false,
    val answers: List<Int> = emptyList(),
    val joinedAt: Long = System.currentTimeMillis()
) : Parcelable
