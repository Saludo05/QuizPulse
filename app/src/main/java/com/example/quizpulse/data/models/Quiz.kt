package com.example.quizpulse.data.models

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class Quiz(
    val id: String = "",
    val title: String = "",
    val subject: String = "",
    val description: String = "",
    val hostId: String = "",
    val teacherId: String = "",
    val questions: List<Question> = emptyList(),
    val status: String = "Draft", // "Draft" or "Published"
    val isDraft: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) : Parcelable

@Parcelize
data class Question(
    val text: String = "",
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int = 0,
    val topic: String = ""
) : Parcelable
