package com.example.quizpulse.data.models

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class UserProfile(
    val uid: String = "",
    val email: String = "",
    val displayName: String? = null,
    val role: String = "student", // "teacher" or "student"
    val avatarId: String = "ic_avatar_default"
) : Parcelable
