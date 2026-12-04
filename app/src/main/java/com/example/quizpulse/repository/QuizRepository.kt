package com.example.quizpulse.repository

import android.util.Log
import com.example.quizpulse.data.models.Quiz
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.tasks.await

class QuizRepository {
    private val rtdb = FirebaseDatabase.getInstance()
    private val quizzesRef = rtdb.getReference("quizzes")
    private val usersRef = rtdb.getReference("users")

    private var activeUserQuizzesListener: ValueEventListener? = null
    private var activeUserQuizzesPath: String? = null

    suspend fun createQuiz(quiz: Quiz, uidInput: String = ""): Result<String> {
        return try {
            val uid = uidInput.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: quiz.teacherId.ifBlank { quiz.hostId } }
            if (uid.isBlank()) {
                Log.e("DraftSave", "Aborting draft save: No teacher UID available")
                return Result.failure(Exception("Please sign in as teacher first"))
            }

            val quizId = if (quiz.id.isNotBlank()) quiz.id else usersRef.child(uid).child("quizzes").push().key ?: System.currentTimeMillis().toString()
            val isDraftMode = (quiz.status == "Draft" || quiz.isDraft)

            val quizToSave = quiz.copy(
                id = quizId,
                hostId = uid,
                teacherId = uid,
                isDraft = isDraftMode,
                status = if (isDraftMode) "Draft" else "Published",
                updatedAt = System.currentTimeMillis()
            )

            // Canonical Write: /users/{uid}/quizzes/{quizId}
            usersRef.child(uid).child("quizzes").child(quizId).setValue(quizToSave)
                .addOnSuccessListener { Log.d("DraftSave", "Saved draft $quizId for uid=$uid") }
                .addOnFailureListener { e -> Log.e("DraftSave", "Failed to save draft $quizId", e) }

            // Mirror to public /quizzes/{quizId} for global lobby hosting
            quizzesRef.child(quizId).setValue(quizToSave)

            Result.success(quizId)
        } catch (e: Exception) {
            Log.e("DraftSave", "Exception saving draft", e)
            Result.failure(e)
        }
    }

    fun observeMyQuizzes(uidInput: String, onUpdate: (List<Quiz>) -> Unit) {
        val uid = uidInput.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
        if (uid.isBlank()) {
            onUpdate(emptyList())
            return
        }

        detachListeners()

        val userQuizzesRef = usersRef.child(uid).child("quizzes")
        activeUserQuizzesPath = "users/$uid/quizzes"

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<Quiz>()
                for (child in snapshot.children) {
                    val quiz = child.getValue(Quiz::class.java)
                    if (quiz != null) {
                        list.add(quiz)
                    }
                }
                Log.d("DraftList", "Loaded ${list.size} quizzes/drafts for uid=$uid")
                onUpdate(list)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("DraftList", "Failed to load drafts: ${error.message}", error.toException())
            }
        }

        userQuizzesRef.addValueEventListener(listener)
        activeUserQuizzesListener = listener
    }

    suspend fun getMyQuizzes(uidInput: String): Result<List<Quiz>> {
        return try {
            val uid = uidInput.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
            if (uid.isBlank()) return Result.success(emptyList())

            val snapshot = usersRef.child(uid).child("quizzes").get().await()
            val list = mutableListOf<Quiz>()
            for (child in snapshot.children) {
                val quiz = child.getValue(Quiz::class.java)
                if (quiz != null) list.add(quiz)
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteQuiz(quizId: String, uidInput: String = ""): Result<Unit> {
        return try {
            val uid = uidInput.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
            if (quizId.isNotBlank()) {
                if (uid.isNotBlank()) {
                    usersRef.child(uid).child("quizzes").child(quizId).removeValue().await()
                }
                quizzesRef.child(quizId).removeValue().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun detachListeners() {
        val path = activeUserQuizzesPath
        val listener = activeUserQuizzesListener
        if (path != null && listener != null) {
            rtdb.getReference(path).removeEventListener(listener)
            activeUserQuizzesListener = null
            activeUserQuizzesPath = null
        }
    }
}
