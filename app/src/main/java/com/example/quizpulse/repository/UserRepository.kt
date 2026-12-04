package com.example.quizpulse.repository

import com.example.quizpulse.data.models.UserProfile
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await

class UserRepository {
    private val rtdb = FirebaseDatabase.getInstance()
    private val usersRef = rtdb.getReference("users")

    suspend fun saveUserProfile(profile: UserProfile): Result<Unit> {
        return try {
            if (profile.uid.isNotBlank()) {
                usersRef.child(profile.uid).setValue(profile).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchUserProfile(uid: String): Result<UserProfile> {
        return try {
            val snapshot = usersRef.child(uid).get().await()
            val profile = snapshot.getValue(UserProfile::class.java)
            profile?.let { Result.success(it) } ?: Result.failure(Exception("Profile not found"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
