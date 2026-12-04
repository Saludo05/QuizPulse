package com.example.quizpulse.repository

import android.util.Log
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.data.models.ParticipantData
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.tasks.await

class SessionRepository {

    // Parameterless instance auto-configured by google-services.json
    private val rtdb = FirebaseDatabase.getInstance().apply {
        try {
            goOnline()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    private val rtdbSessionsRef = rtdb.getReference("liveSessions")
    private val rtdbPinsRef = rtdb.getReference("pins")
    private val rtdbRoomsRef = rtdb.getReference("rooms")

    suspend fun createSession(session: LiveSession): Result<String> {
        return try {
            val oldId = session.id
            val newSessionId = rtdbSessionsRef.push().key ?: System.currentTimeMillis().toString()
            val pin = if (session.pin.isNotBlank()) session.pin else (100000..999999).random().toString()
            val newSession = session.copy(id = newSessionId, pin = pin)

            Log.d("SessionReset", "New sessionId = $newSessionId (previous = $oldId)")
            Log.d("RoomCreate", "Creating RTDB room pin=$pin, id=$newSessionId")

            // 1. Reset per-participant fields and await completion (B2 & R1)
            val participantsRef = rtdbRoomsRef.child(pin).child("participants")
            val playersRef = rtdbRoomsRef.child(pin).child("players")
            rtdbRoomsRef.child(pin).child("answers").removeValue().await()

            val pSnapshot = participantsRef.get().await()
            for (pChild in pSnapshot.children) {
                val uid = pChild.key ?: continue
                val isReady = pChild.child("ready").getValue(Boolean::class.java) ?: false
                val name = pChild.child("displayName").getValue(String::class.java) ?: uid

                pChild.ref.child("score").setValue(0).await()
                pChild.ref.child("totalCorrect").setValue(0).await()
                pChild.ref.child("streak").setValue(0).await()
                pChild.ref.child("answers").removeValue().await()

                // B1: rooms/{pin}/players is keyed by displayName (name)
                playersRef.child(name).child("score").setValue(0).await()

                Log.d("SessionReset", "Reset score for uid=$uid (ready=$isReady)")
            }

            // Verify post-reset snapshot ready state
            val postSnapshot = participantsRef.get().await()
            val count = postSnapshot.childrenCount.toInt()
            for (postChild in postSnapshot.children) {
                val uid = postChild.key ?: continue
                val isReady = postChild.child("ready").getValue(Boolean::class.java) ?: false
                val score = postChild.child("score").getValue(Int::class.java) ?: -1
                Log.d("SessionReset", "participantsRead: uid=$uid ready=$isReady score=$score, count=$count")
                Log.d("SessionReset", "post-reset snapshot uid=$uid ready=$isReady score=$score")
            }

            // 2. Session-Isolated Leaderboard Initialization
            rtdb.getReference("sessions").child(newSessionId).child("leaderboard").removeValue().await()

            val hostPresenceRef = rtdb.getReference("sessions").child(newSessionId).child("host_presence")
            hostPresenceRef.setValue(true).await()
            hostPresenceRef.onDisconnect().setValue(false)

            val roomHostPresenceRef = rtdbRoomsRef.child(pin).child("host_presence")
            roomHostPresenceRef.setValue(true).await()
            roomHostPresenceRef.onDisconnect().setValue(false)

            // 3. Write new session object to liveSessions and targeted update on rooms/{pin}
            rtdb.goOnline()
            rtdbSessionsRef.child(newSessionId).setValue(newSession).await()

            rtdbRoomsRef.child(pin).updateChildren(mapOf<String, Any>(
                "id" to newSessionId,
                "status" to "Waiting",
                "questions" to newSession.questions,
                "quizId" to newSession.quizId,
                "hostTeacherId" to newSession.hostTeacherId,
                "phase" to "answering",
                "game_state" to "lobby"
            )).await()

            // 4. Update pins mapping pin -> newSessionId (R3)
            rtdbPinsRef.child(pin).setValue(newSessionId).await()
            Log.d("SessionReset", "Updated pins/$pin -> $newSessionId")

            // 5. Final snapshot verification log
            val finalSnapshot = participantsRef.get().await()
            for (fChild in finalSnapshot.children) {
                val uid = fChild.key ?: continue
                val fScore = fChild.child("score").getValue(Int::class.java) ?: -1
                Log.d("SessionReset", "final snapshot uid=$uid score=$fScore")
            }

            Log.d("SessionReset", "Session reset complete for newSessionId=$newSessionId")

            Result.success(newSessionId)
        } catch (e: Exception) {
            Log.e("RoomCreate", "Session Creation Exception", e)
            Result.failure(e)
        }
    }

    fun observeSession(sessionId: String, onUpdate: (LiveSession?) -> Unit) {
        rtdb.goOnline()
        rtdbSessionsRef.child(sessionId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val session = snapshot.getValue(LiveSession::class.java)
                if (session != null) {
                    onUpdate(session)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w("RoomObserve", "RTDB observe cancelled: ${error.message}")
            }
        })
    }

    suspend fun joinSession(pin: String, name: String, uidInput: String): Result<String> {
        return try {
            val validUid = uidInput.ifBlank { name.lowercase().replace(" ", "_") }
            val participant = ParticipantData(displayName = name, connected = true, ready = false)

            Log.d("RoomJoin", "participant joined uid=$validUid connected=true")

            // 1. Fetch hostTeacherId from Option B: /rooms/$pin/hostTeacherId
            val hostTeacherId = rtdbRoomsRef.child(pin).child("hostTeacherId").get().await().getValue(String::class.java) ?: ""

            // 2. Early-return for host: skip writing host into /players/ or /participants/
            if ((validUid.isNotBlank() && validUid == hostTeacherId) || (uidInput.isNotBlank() && uidInput == hostTeacherId)) {
                Log.d("RoomJoin", "Host detected — skipping /players/ and /participants/ write")
                val rtdbSnapshot = rtdbPinsRef.child(pin).get().await()
                val docId = rtdbSnapshot.getValue(String::class.java) ?: pin
                return Result.success(docId)
            }

            // Refuse join if we couldn't resolve a stable UID at all — a teacher with a
            // lapsed session who fell back to name-derived validUid must not slip through
            // as a player.
            if (uidInput.isBlank() && FirebaseAuth.getInstance().currentUser == null) {
                Log.w("RoomJoin", "No stable UID and no Firebase session — refusing join")
                return Result.failure(Exception("Sign in required to join"))
            }

            // Enforce Max 5 Active Connected Student Players Hard Limit (Old 3-player check completely deleted)
            val participantsRef = rtdbRoomsRef.child(pin).child("participants")
            val pSnapshot = participantsRef.get().await()

            val activeConnectedCount = pSnapshot.children.count { child ->
                val isConnected = child.child("connected").getValue(Boolean::class.java) ?: true
                val isHost = child.key == hostTeacherId || (child.child("displayName").getValue(String::class.java) ?: "").contains("(Host)", ignoreCase = true)
                isConnected && !isHost
            }

            if (activeConnectedCount >= 5 && !pSnapshot.hasChild(validUid)) {
                Log.w("RoomJoin", "Room is full (max 5 players). Active count: $activeConnectedCount")
                return Result.failure(Exception("Room is Full: This lobby has reached the maximum of 5 players."))
            }

            val rtdbSnapshot = rtdbPinsRef.child(pin).get().await()
            val docId = rtdbSnapshot.getValue(String::class.java) ?: pin

            rtdb.goOnline()
            rtdbSessionsRef.child(docId).child("participants").child(validUid).setValue(participant)
                .addOnSuccessListener { Log.d("RoomJoin", "Joined room $pin via RTDB") }
                .addOnFailureListener { e -> Log.e("RoomJoin", "RTDB join failed", e) }

            rtdbRoomsRef.child(pin).child("players").child(name).setValue(participant)
            rtdbRoomsRef.child(pin).child("participants").child(validUid).setValue(participant)

            // GAP B: Configure onDisconnect().setValue(false) for participant connected state
            rtdbRoomsRef.child(pin).child("participants").child(validUid).child("connected").onDisconnect().setValue(false)
            rtdbSessionsRef.child(docId).child("participants").child(validUid).child("connected").onDisconnect().setValue(false)

            Result.success(docId)
        } catch (e: Exception) {
            Log.e("RoomJoin", "Join Session Failed pin=$pin", e)
            Result.failure(e)
        }
    }

    suspend fun updateParticipantStatus(sessionId: String, uid: String, isConnected: Boolean) {
        try {
            val validUid = uid.ifBlank { "user" }
            rtdbSessionsRef.child(sessionId).child("participants").child(validUid).child("connected").setValue(isConnected)
            rtdbRoomsRef.child(sessionId).child("participants").child(validUid).child("connected").setValue(isConnected)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun updateReadyStatus(sessionId: String, roomPin: String, uid: String, isReady: Boolean) {
        try {
            if (sessionId.isNotEmpty() && uid.isNotEmpty()) {
                rtdbSessionsRef.child(sessionId).child("participants").child(uid).child("ready").setValue(isReady)
                    .addOnSuccessListener { Log.d("ReadySave", "ready=$isReady for $uid") }
                    .addOnFailureListener { e -> Log.e("ReadySave", "Failed to update ready status", e) }
                if (roomPin.isNotEmpty()) {
                    rtdbRoomsRef.child(roomPin).child("participants").child(uid).child("ready").setValue(isReady)
                    rtdbRoomsRef.child(roomPin).child("players").child(uid).child("ready").setValue(isReady)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun startSession(sessionId: String, roomPin: String = ""): Result<Unit> {
        return try {
            val pin = if (roomPin.isNotBlank()) roomPin else (rtdbSessionsRef.child(sessionId).child("pin").get().await().getValue(String::class.java) ?: "")

            if (pin.isBlank()) {
                Log.e("RoomStatus", "startSession failed: Room PIN missing for sessionId=$sessionId")
                return Result.failure(Exception("Room PIN missing"))
            }

            // Phase 1 latent bug-fix: prime game_state=running BEFORE writing status=Active
            rtdbRoomsRef.child(pin).updateChildren(mapOf<String, Any>(
                "game_state" to "running",
                "currentQuestionIndex" to 0,
                "questionStartTime" to System.currentTimeMillis(),
                "phase" to "answering"
            )).await()
            Log.d("RoomStatus", "startSession: reset question state -> index=0, phase=answering, game_state=running")

            rtdbSessionsRef.child(sessionId).child("status").setValue("Active").await()
            rtdbRoomsRef.child(pin).child("status").setValue("Active").await()

            Log.d("RoomStatus", "startSession: all ready -> status=Active")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("RoomStatus", "Failed to start session", e)
            Result.failure(e)
        }
    }

    suspend fun submitAnswer(sessionId: String, uid: String, isCorrect: Boolean) {
        try {
            val validUid = uid.ifBlank { "user" }
            val ref = rtdbSessionsRef.child(sessionId).child("participants").child(validUid)
            ref.get().addOnSuccessListener { snapshot ->
                val participant = snapshot.getValue(ParticipantData::class.java) ?: return@addOnSuccessListener
                if (isCorrect) {
                    val newScore = participant.score + 1000
                    val newTotalCorrect = participant.totalCorrect + 1
                    val newStreak = participant.streak + 1
                    ref.child("score").setValue(newScore)
                    ref.child("totalCorrect").setValue(newTotalCorrect)
                    ref.child("streak").setValue(newStreak)

                    // Write to Session-Isolated Leaderboard
                    rtdb.getReference("sessions").child(sessionId).child("leaderboard").child(validUid).child("score").setValue(newScore)
                } else {
                    ref.child("streak").setValue(0)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun nextQuestion(sessionId: String, nextIndex: Int): Result<Unit> {
        return try {
            rtdbSessionsRef.child(sessionId).child("currentQuestionIndex").setValue(nextIndex)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun endSession(sessionId: String): Result<Unit> {
        return try {
            rtdbSessionsRef.child(sessionId).child("status").setValue("Ended")
            // Archive session leaderboard
            rtdb.getReference("sessions").child(sessionId).get().addOnSuccessListener { snapshot ->
                val sessionData = snapshot.value
                if (sessionData != null) {
                    rtdb.getReference("archived_sessions").child(sessionId).setValue(sessionData)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeConnection(onStatusUpdate: (Boolean) -> Unit) {
        rtdb.goOnline()
        val ref = rtdb.getReference(".info/connected")
        ref.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val connected = snapshot.getValue(Boolean::class.java) ?: true
                onStatusUpdate(connected)
            }

            override fun onCancelled(error: DatabaseError) {
                onStatusUpdate(true)
            }
        })
    }
}
