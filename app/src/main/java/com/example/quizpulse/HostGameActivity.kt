package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.data.models.ParticipantData
import com.example.quizpulse.data.models.Question
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityHostGameBinding
import com.google.android.gms.tasks.Tasks
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.resume

class HostGameActivity : AppCompatActivity() {

    companion object {
        const val PODIUM_ONLY = false
    }

    private lateinit var binding: ActivityHostGameBinding
    private val rtdb = FirebaseDatabase.getInstance()

    private var roomPin: String = ""
    private var sessionId: String = ""
    private var activeSessionId: String = ""
    private var userProfile: UserProfile? = null

    private var currentQuestionIndex = -1
    private var questions: List<Question> = emptyList()
    private var countDownTimer: CountDownTimer? = null
    private var isAdvancing = false
    private var isAutoNextEnabled = true
    private var hasExited = false
    private var matchFinalized = false
    private var hasSavedScoresThisQuestion = false
    private var questionDuration = 20
    private var totalStudents = 1

    private val autoAdvanceHandler = Handler(Looper.getMainLooper())
    private var autoAdvanceRunnable: Runnable? = null

    private var sessionListener: ValueEventListener? = null
    private var answersListener: ValueEventListener? = null
    private var participantsListener: ValueEventListener? = null

    private var renderDebounceHandler = Handler(Looper.getMainLooper())
    private var lastRenderedSignature = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHostGameBinding.inflate(layoutInflater)
        setContentView(binding.root)

        roomPin = intent.getStringExtra("ROOM_PIN") ?: intent.getStringExtra("pin") ?: ""
        sessionId = intent.getStringExtra("SESSION_ID") ?: roomPin
        userProfile = intent.getParcelableExtra("USER_PROFILE")

        binding.rvLiveScoreboard.layoutManager = LinearLayoutManager(this)

        setupHostPresence()
        setupListeners()
        setupOnBackPressed()
        attachRealtimeObservers()
        attachParticipantsListener()
    }

    private fun setupOnBackPressed() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                exitGameToLobby("back_press")
            }
        })
    }

    private fun setupHostPresence() {
        val hostPresenceRef = rtdb.getReference("sessions").child(sessionId).child("host_presence")
        hostPresenceRef.setValue(true)
            .addOnSuccessListener { Log.d("HostPresence", "HostPresence armed: sessions/$sessionId/host_presence=true") }
            .addOnFailureListener { e -> Log.e("HostPresence", "Failed to arm sessions host_presence", e) }
        hostPresenceRef.onDisconnect().setValue(false)

        val roomHostPresenceRef = rtdb.getReference("rooms").child(roomPin).child("host_presence")
        roomHostPresenceRef.setValue(true)
            .addOnSuccessListener { Log.d("HostPresence", "HostPresence armed: rooms/$roomPin/host_presence=true") }
            .addOnFailureListener { e -> Log.e("HostPresence", "Failed to arm rooms host_presence", e) }
        roomHostPresenceRef.onDisconnect().setValue(false)
    }

    private fun setupListeners() {
        binding.swAutoNext.isChecked = isAutoNextEnabled
        binding.swAutoNext.setOnCheckedChangeListener { _, isChecked ->
            isAutoNextEnabled = isChecked
            Log.d("HostGame", "AutoNext toggled: $isChecked")
        }

        binding.btnNextQuestionHost.setOnClickListener {
            advanceNextQuestion()
        }

        binding.btnEndGameHost.setOnClickListener {
            showEndGameConfirmationDialog()
        }
    }

    private fun showEndGameConfirmationDialog() {
        AlertDialog.Builder(this)
            .setTitle("End Game")
            .setMessage("End the match and show final results?")
            .setPositiveButton("End Match") { _, _ ->
                endMatch()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun attachParticipantsListener() {
        val participantsRef = rtdb.getReference("rooms").child(roomPin).child("participants")
        participantsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val map = mutableMapOf<String, ParticipantData>()
                for (child in snapshot.children) {
                    val uid = child.key ?: continue
                    val p = child.getValue(ParticipantData::class.java) ?: continue
                    map[uid] = p
                }

                val hostUid = userProfile?.uid ?: ""
                val activeStudents = map.filter { (uid, data) ->
                    uid != hostUid && !data.displayName.contains("(Host)", ignoreCase = true) && data.connected
                }
                val M = activeStudents.size
                Log.d("HostGame", "participantChanged: M=$M, question=$currentQuestionIndex, uids=${activeStudents.keys.toList()}")

                // F2: Debounce scoreboard rendering by 150ms to prevent rapid re-allocations
                renderDebounceHandler.removeCallbacksAndMessages(null)
                renderDebounceHandler.postDelayed({
                    val currentSignature = activeStudents.entries.joinToString { "${it.key}_${it.value.score}_${it.value.streak}" }
                    if (currentSignature != lastRenderedSignature) {
                        lastRenderedSignature = currentSignature
                        renderLiveScoreboardFromParticipants(map, hostUid)
                    }
                }, 150L)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("HostGame", "participantsListener cancelled: ${error.message}")
            }
        }
        participantsRef.addValueEventListener(participantsListener!!)
    }

    private fun renderLiveScoreboardFromParticipants(participants: Map<String, ParticipantData>, hostUid: String) {
        val playerList = mutableListOf<Player>()
        participants.forEach { (uid, data) ->
            if (uid != hostUid && !data.displayName.contains("(Host)", ignoreCase = true)) {
                Log.d("HostGame", "rendered uid=$uid streak=${data.streak}")
                playerList.add(Player(name = data.displayName, score = data.score, streak = data.streak))
            }
        }
        playerList.sortByDescending { it.score }

        val entries = playerList.mapIndexed { idx, p ->
            LeaderboardEntry(name = "#${idx + 1} ${p.name}", score = p.score, date = "Streak: ${p.streak}x 🔥")
        }
        binding.rvLiveScoreboard.adapter = LeaderboardAdapter(entries)
    }

    private fun listenForCurrentQuestionAnswers(liveParticipants: Map<String, ParticipantData>) {
        answersListener?.let { rtdb.getReference("rooms").child(roomPin).child("answers").removeEventListener(it) }
        if (currentQuestionIndex < 0) return

        val hostUid = userProfile?.uid ?: ""
        // Filter connected/active student participants only
        val studentParticipants = liveParticipants.filter { (uid, data) ->
            uid != hostUid && !data.displayName.contains("(Host)", ignoreCase = true) && data.connected
        }

        // LATENT BUG 1 FIX: Remove coerceAtLeast(1). If M == 0, disable auto-advance
        val M = studentParticipants.size
        if (M == 0) {
            Log.w("HostGame", "answeredCounter: no students present, auto-advance disabled")
            binding.tvAnsweredCount.text = "Answered: 0 / 0"
            binding.btnNextQuestionHost.isEnabled = false
            return
        }

        val participantUids = studentParticipants.keys

        val qIndex = currentQuestionIndex.toString()
        val answersRef = rtdb.getReference("rooms").child(roomPin).child("answers").child(qIndex)

        answersListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val rawCount = snapshot.childrenCount.toInt()
                // Edge Case Fix B: count only answers from connected/active participants
                val filteredCount = snapshot.children.count { it.key in participantUids }
                Log.d("HostGame", "answeredCounter: raw=$rawCount filtered=$filteredCount connectedUids=$participantUids")

                binding.tvAnsweredCount.text = "Answered: $filteredCount / $M"

                val isAllAnswered = filteredCount >= M
                binding.btnNextQuestionHost.isEnabled = isAllAnswered
                binding.btnNextQuestionHost.alpha = if (isAllAnswered) 1.0f else 0.5f

                if (isAllAnswered) {
                    showRevealDistribution() // Show vote distribution to teacher

                    if (isAutoNextEnabled && !isAdvancing && currentQuestionIndex >= 0 && questions.isNotEmpty()) {
                        Log.d("HostGame", "auto-advance triggered (Auto Next is ON): answered=$filteredCount == participants=$M")
                        autoAdvanceHandler.removeCallbacksAndMessages(null)
                        autoAdvanceRunnable = Runnable {
                            if (!isFinishing && !isAdvancing) advanceNextQuestion()
                        }
                        autoAdvanceHandler.postDelayed(autoAdvanceRunnable!!, 3000L) // 3 seconds review delay
                    } else if (!isAutoNextEnabled) {
                        Log.d("HostGame", "All answered, Auto Next OFF. Waiting for teacher to click NEXT.")
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        answersRef.addValueEventListener(answersListener!!)
    }

    private fun attachRealtimeObservers() {
        rtdb.goOnline()

        if (activeSessionId.isNotBlank() && activeSessionId != sessionId) {
            Log.d("HostGame", "Detached live score listener for old session=$activeSessionId")
            sessionListener?.let { rtdb.getReference("rooms").child(roomPin).removeEventListener(it) }
        }

        activeSessionId = sessionId
        Log.d("HostGame", "Attached live score listener for new session=$activeSessionId")

        val roomRef = rtdb.getReference("rooms").child(roomPin)
        sessionListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val session = snapshot.getValue(LiveSession::class.java) ?: return

                if (session.status == "ended" || session.status == "Ended") {
                    navigateToResult()
                    return
                }

                questions = session.questions
                val index = session.currentQuestionIndex

                // F1.5 Mid-question participant leave / disconnect update
                val hostUid = session.hostTeacherId.ifBlank { userProfile?.uid ?: "" }
                val currentStudentCount = session.participants.filter { (uid, data) ->
                    uid != hostUid && !data.displayName.contains("(Host)", ignoreCase = true) && data.connected
                }.size

                if (currentStudentCount != totalStudents) {
                    totalStudents = currentStudentCount
                    Log.d("HostGame", "participant left mid-question, recomputed M=$totalStudents")
                }

                if (index != currentQuestionIndex && index >= 0 && index < questions.size) {
                    currentQuestionIndex = index
                    isAdvancing = false
                    displayCurrentQuestion()
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("HostGame", "Session observe cancelled: ${error.message}")
            }
        }
        roomRef.addValueEventListener(sessionListener!!)
    }

    private fun displayCurrentQuestion() {
        if (currentQuestionIndex < 0 || currentQuestionIndex >= questions.size) return

        hasSavedScoresThisQuestion = false
        Log.d("HostGame", "answered count reset for question=$currentQuestionIndex")
        Log.d("HostGame", "question rendered: index=$currentQuestionIndex")

        // Reset vote distribution UI at question start
        binding.layoutOptionDistribution.visibility = View.GONE
        binding.tvBarA.text = "Red ▲: 0 votes"
        binding.tvBarB.text = "Blue ◆: 0 votes"
        binding.tvBarC.text = "Yellow ●: 0 votes"
        binding.tvBarD.text = "Green ■: 0 votes"

        // Set authoritative game_state to running
        rtdb.getReference("rooms").child(roomPin).child("game_state").setValue("running")

        val q = questions[currentQuestionIndex]
        binding.tvQuestionTracker.text = "Question ${currentQuestionIndex + 1} of ${questions.size}"
        binding.tvQuestionText.text = q.text

        val options = q.options
        val correctIdx = q.correctOptionIndex
        val correctLetter = when(correctIdx) {
            0 -> "A (▲)"
            1 -> "B (◆)"
            2 -> "C (●)"
            else -> "D (■)"
        }
        val correctText = options.getOrNull(correctIdx) ?: ""
        binding.tvCorrectAnswerReveal.text = "Correct Answer: $correctLetter - $correctText"
        binding.tvCorrectAnswerReveal.visibility = View.VISIBLE

        binding.btnNextQuestionHost.isEnabled = false
        binding.btnNextQuestionHost.alpha = 0.5f

        // F3: Re-attach answers listener once per question change
        rtdb.getReference("rooms").child(roomPin).child("participants").get().addOnSuccessListener { snapshot ->
            val map = mutableMapOf<String, ParticipantData>()
            for (child in snapshot.children) {
                val uid = child.key ?: continue
                val p = child.getValue(ParticipantData::class.java) ?: continue
                map[uid] = p
            }
            listenForCurrentQuestionAnswers(map)
        }

        // Fix 2 (defensive): write fresh questionStartTime before starting host timer
        rtdb.getReference("rooms").child(roomPin).child("questionStartTime")
            .setValue(System.currentTimeMillis())
            .addOnSuccessListener {
                Log.d("HostGame", "displayCurrentQuestion: fresh questionStartTime for index=$currentQuestionIndex")
            }

        startHostTimer()
    }

    private fun startHostTimer() {
        countDownTimer?.cancel()
        binding.progressTimer.max = questionDuration
        binding.progressTimer.progress = questionDuration

        Log.d("HostGame", "timer started for question=$currentQuestionIndex, duration=${questionDuration * 1000L}")

        countDownTimer = object : CountDownTimer(questionDuration * 1000L, 100) {
            override fun onTick(millisUntilFinished: Long) {
                val secs = (millisUntilFinished / 1000).toInt()
                binding.tvTimerText.text = "${secs}s"
                binding.progressTimer.progress = secs
            }

            override fun onFinish() {
                binding.tvTimerText.text = "0s"
                binding.progressTimer.progress = 0
                Log.d("HostGame", "timer expired for question=$currentQuestionIndex, advancing")
                binding.btnNextQuestionHost.isEnabled = true
                binding.btnNextQuestionHost.alpha = 1.0f
                showRevealDistribution()
            }
        }.start()
    }

    private fun calculateAndSaveScore(studentUid: String, selectedIndex: Int, timeLeftSeconds: Int, question: Question) {
        var pointsEarned = 0
        val isCorrect = (selectedIndex == question.correctOptionIndex)
        
        if (isCorrect) {
            // Base 500 points + up to 500 bonus based on speed (e.g., 20s timer)
            val speedBonus = (timeLeftSeconds.toFloat() / 20f * 500).toInt()
            pointsEarned = 500 + speedBonus
        }

        // Update the score in Firebase
        val scoreRef = FirebaseDatabase.getInstance().getReference("rooms")
            .child(roomPin).child("players").child(studentUid).child("score")
        
        scoreRef.get().addOnSuccessListener { snapshot ->
            val currentScore = snapshot.getValue(Int::class.java) ?: 0
            scoreRef.setValue(currentScore + pointsEarned)
        }

        val sessionScoreRef = FirebaseDatabase.getInstance().getReference("liveSessions")
            .child(sessionId).child("participants").child(studentUid).child("score")
        sessionScoreRef.get().addOnSuccessListener { snapshot ->
            val currentScore = snapshot.getValue(Int::class.java) ?: 0
            sessionScoreRef.setValue(currentScore + pointsEarned)
        }
    }

    private fun showRevealDistribution() {
        rtdb.getReference("rooms").child(roomPin).child("game_state").setValue("reveal")
        binding.layoutOptionDistribution.visibility = View.VISIBLE
        val currentQ = questions.getOrNull(currentQuestionIndex)
        
        rtdb.getReference("rooms").child(roomPin).child("answers").child(currentQuestionIndex.toString()).get()
            .addOnSuccessListener { snapshot ->
                var countA = 0
                var countB = 0
                var countC = 0
                var countD = 0

                for (child in snapshot.children) {
                    val studentUid = child.key ?: continue
                    val choice = child.child("choiceIndex").getValue(Int::class.java) ?: -1
                    val remainingSecs = child.child("remainingSeconds").getValue(Int::class.java) ?: 10

                    if (currentQ != null && !hasSavedScoresThisQuestion) {
                        calculateAndSaveScore(studentUid, choice, remainingSecs, currentQ)
                    }

                    when (choice) {
                        0 -> countA++
                        1 -> countB++
                        2 -> countC++
                        3 -> countD++
                    }
                }

                hasSavedScoresThisQuestion = true

                binding.tvBarA.text = "Red ▲: $countA votes"
                binding.tvBarB.text = "Blue ◆: $countB votes"
                binding.tvBarC.text = "Yellow ●: $countC votes"
                binding.tvBarD.text = "Green ■: $countD votes"

                Log.d("HostGame", "Vote distribution: A=$countA, B=$countB, C=$countC, D=$countD")
            }
    }

    private fun advanceNextQuestion() {
        // Correction 1: Cancel any pending auto-advance runnable on manual or auto next
        autoAdvanceHandler.removeCallbacksAndMessages(null)

        if (isAdvancing) return
        isAdvancing = true
        Log.d("HostGame", "advanceNextQuestion: isAdvancing=true, from question=$currentQuestionIndex")
        countDownTimer?.cancel()

        if (currentQuestionIndex + 1 < questions.size) {
            val nextIdx = currentQuestionIndex + 1
            val updates = mapOf<String, Any>(
                "currentQuestionIndex" to nextIdx,
                "questionStartTime" to System.currentTimeMillis(),
                "phase" to "answering",
                "game_state" to "running"
            )
            rtdb.getReference("rooms").child(roomPin).updateChildren(updates)
                .addOnSuccessListener {
                    isAdvancing = false
                    Log.d("HostGame", "advanceNextQuestion: isAdvancing=false, current question=$nextIdx")
                    Log.d("HostGame", "Advanced to question $nextIdx")
                }
                .addOnFailureListener { e ->
                    isAdvancing = false
                    Log.e("HostGame", "Failed to advance question", e)
                }
        } else {
            isAdvancing = false
            endMatch()
        }
    }

    private suspend fun updateMainLeaderboardForPlayer(uid: String, data: ParticipantData, currentMatchId: String): Boolean {
        val mainLeaderboardRef = rtdb.getReference("main_leaderboard").child(uid)
        return try {
            suspendCancellableCoroutine<Boolean> { continuation ->
                mainLeaderboardRef.runTransaction(object : Transaction.Handler {
                    override fun doTransaction(currentData: MutableData): Transaction.Result {
                        val lastMatchId = currentData.child("lastMatchId").getValue(String::class.java)
                        if (lastMatchId == currentMatchId) {
                            Log.d("MainLeaderboard", "uid=$uid already counted for match=$currentMatchId, skipping")
                            return Transaction.abort()
                        }

                        val currentPoints = currentData.child("totalPoints").getValue(Int::class.java) ?: 0
                        val currentGames = currentData.child("gamesPlayed").getValue(Int::class.java) ?: 0

                        currentData.child("displayName").value = data.displayName
                        currentData.child("totalPoints").value = currentPoints + data.score
                        currentData.child("gamesPlayed").value = currentGames + 1
                        currentData.child("lastUpdated").value = System.currentTimeMillis()
                        currentData.child("lastMatchId").value = currentMatchId

                        return Transaction.success(currentData)
                    }

                    override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                        if (error != null) {
                            Log.e("MainLeaderboard", "Transaction failed for uid=$uid: ${error.message}")
                            if (continuation.isActive) continuation.resume(false)
                        } else if (!committed) {
                            val lastMatchId = snapshot?.child("lastMatchId")?.getValue(String::class.java)
                            val alreadyCounted = (lastMatchId == currentMatchId)
                            Log.d("MainLeaderboard", "Transaction aborted for uid=$uid (alreadyCounted=$alreadyCounted)")
                            if (continuation.isActive) continuation.resume(alreadyCounted)
                        } else {
                            Log.d("MainLeaderboard", "Updated main_leaderboard for uid=$uid (+${data.score} pts, committed=true)")
                            if (continuation.isActive) continuation.resume(true)
                        }
                    }
                })
            }
        } catch (e: Exception) {
            Log.e("MainLeaderboard", "Exception in transaction for uid=$uid", e)
            false
        }
    }

    private fun endMatch() {
        if (matchFinalized) return
        matchFinalized = true

        if (sessionId.isBlank()) {
            Log.e("HostGame", "endMatch aborted: sessionId is blank")
            Toast.makeText(this, "Cannot finalize match: session ID missing", Toast.LENGTH_LONG).show()
            matchFinalized = false
            return
        }
        val currentMatchId = sessionId
        Log.d("HostGame", "endMatch: matchFinalized = true, currentMatchId=$currentMatchId, this.sessionId=$sessionId, pin=$roomPin")

        lifecycleScope.launch {
            try {
                // Step 1: Read rooms/{roomPin}/participants
                val roomSnap = rtdb.getReference("rooms").child(roomPin).get().await()
                val session = roomSnap.getValue(LiveSession::class.java)
                val participants = session?.participants ?: emptyMap()

                // Step 2: Filter participants (PODIUM_ONLY check)
                val nonHostParticipants = participants.filter { (uid, data) ->
                    uid != session?.hostTeacherId && !data.displayName.contains("(Host)", ignoreCase = true)
                }

                val sortedPlayers = nonHostParticipants.entries.sortedByDescending { it.value.score }
                val targetParticipants = if (PODIUM_ONLY) {
                    sortedPlayers.take(3).associate { it.key to it.value }
                } else {
                    nonHostParticipants
                }

                // Step 1.1: Save top 3 players from this last match to rooms/{roomPin}/last_match_top3
                val top3 = nonHostParticipants.entries
                    .sortedByDescending { it.value.score }
                    .take(3)
                    .map { it.value }

                rtdb.getReference("rooms").child(roomPin).child("last_match_top3").setValue(top3).await()
                Log.d("HostGame", "Saved last_match_top3 to Firebase (${top3.size} players)")

                Log.d("HostGame", "endMatch: PODIUM_ONLY=$PODIUM_ONLY, updating ${targetParticipants.size}/${nonHostParticipants.size}")

                // Step 3: Run transactions for all target participants with idempotency check
                var allSucceeded = true
                for ((uid, data) in targetParticipants) {
                    var success = updateMainLeaderboardForPlayer(uid, data, currentMatchId)
                    if (!success) {
                        Log.w("MainLeaderboard", "Retrying transaction for uid=$uid once...")
                        success = updateMainLeaderboardForPlayer(uid, data, currentMatchId)
                    }
                    if (!success) {
                        allSucceeded = false
                        Log.e("MainLeaderboard", "Transaction failed after retry for uid=$uid. Aborting endMatch.")
                        break
                    }
                }

                if (!allSucceeded) {
                    matchFinalized = false
                    Toast.makeText(this@HostGameActivity, "Failed to update leaderboard. Match end aborted.", Toast.LENGTH_LONG).show()
                    return@launch
                }

                // Step 4: Archive sessions/{sessionId} -> archived_sessions/{sessionId} & pastMatches/{roomPin}/{currentMatchId}
                val roomData = roomSnap.value
                if (roomData != null) {
                    rtdb.getReference("pastMatches").child(roomPin).child(currentMatchId).setValue(roomData).await()
                    rtdb.getReference("archived_sessions").child(currentMatchId).setValue(roomData).await()
                    Log.d("HostGame", "Archived session $currentMatchId to archived_sessions/$currentMatchId and pastMatches/$roomPin/$currentMatchId")
                }

                // Step 5: Mark ended status & game_state
                rtdb.getReference("rooms").child(roomPin).child("status").setValue("ended").await()
                rtdb.getReference("rooms").child(roomPin).child("game_state").setValue("ended").await()
                rtdb.getReference("sessions").child(sessionId).child("status").setValue("Ended").await()

                Log.d("HostGame", "Match finalized & archived successfully for $currentMatchId")
                navigateToResult()

            } catch (e: Exception) {
                matchFinalized = false
                Log.e("HostGame", "Error in endMatch", e)
                Toast.makeText(this@HostGameActivity, "Error finishing match: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun navigateToResult() {
        val intent = Intent(this, MultiplayerResultActivity::class.java).apply {
            putExtra("SESSION_ID", sessionId)
            putExtra("ROOM_PIN", roomPin)
            putExtra("USER_PROFILE", userProfile)
        }
        startActivity(intent)
        finish()
    }

    private fun exitGameToLobby(reason: String) {
        if (matchFinalized) {
            Log.d("HostExit", "skip: match already finalized")
            finish()
            return
        }

        if (hasExited) return
        hasExited = true

        Log.d("HostExit", "exitGameToLobby(reason=$reason)")
        countDownTimer?.cancel()
        autoAdvanceHandler.removeCallbacksAndMessages(null)

        val t1 = rtdb.getReference("rooms").child(roomPin).child("game_state").setValue("lobby")
            .addOnSuccessListener { Log.d("HostExit", "rooms/$roomPin/game_state set to lobby") }
            .addOnFailureListener { e -> Log.e("HostExit", "Failed rooms game_state lobby", e) }

        val t2 = rtdb.getReference("rooms").child(roomPin).child("status").setValue("host_disconnected")
            .addOnFailureListener { e -> Log.e("HostExit", "Failed status host_disconnected", e) }

        val t3 = rtdb.getReference("sessions").child(sessionId).child("host_presence").setValue(false)
            .addOnFailureListener { e -> Log.e("HostExit", "Failed sessions host_presence false", e) }

        val t4 = rtdb.getReference("rooms").child(roomPin).child("host_presence").setValue(false)
            .addOnFailureListener { e -> Log.e("HostExit", "Failed rooms host_presence false", e) }

        val handler = Handler(Looper.getMainLooper())
        var isFinishedCalling = false

        val finishRunnable = Runnable {
            if (!isFinishedCalling) {
                isFinishedCalling = true
                Log.d("HostExit", "exitGameToLobby writes complete, finishing")
                finish()
            }
        }

        // 2 second safety timeout
        handler.postDelayed({
            if (!isFinishedCalling) {
                isFinishedCalling = true
                Log.w("HostExit", "exitGameToLobby writes timed out after 2s, finishing anyway")
                finish()
            }
        }, 2000L)

        Tasks.whenAllComplete(t1, t2, t3, t4)
            .addOnCompleteListener {
                handler.removeCallbacksAndMessages(null)
                finishRunnable.run()
            }
    }

    override fun onDestroy() {
        if (isFinishing && !hasExited && !matchFinalized) {
            exitGameToLobby("destroy_finishing")
        }
        super.onDestroy()
        countDownTimer?.cancel()
        renderDebounceHandler.removeCallbacksAndMessages(null)
        autoAdvanceHandler.removeCallbacksAndMessages(null)
        sessionListener?.let { rtdb.getReference("rooms").child(roomPin).removeEventListener(it) }
        answersListener?.let { rtdb.getReference("rooms").child(roomPin).child("answers").removeEventListener(it) }
        participantsListener?.let { rtdb.getReference("rooms").child(roomPin).child("participants").removeEventListener(it) }
    }
}
