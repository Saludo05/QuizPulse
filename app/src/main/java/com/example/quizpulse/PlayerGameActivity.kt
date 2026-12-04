package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.util.Log
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.data.models.Question
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityPlayerGameBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

// TODO Phase 4: C5 - Four endMatch bugs (transaction by UID, await transactions, error handling, scope)

class PlayerGameActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerGameBinding
    private val rtdb = FirebaseDatabase.getInstance()

    private var roomPin: String = ""
    private var sessionId: String = ""
    private var activeSessionId: String = ""
    private var userProfile: UserProfile? = null

    private var currentQuestionIndex = -1
    private var lastLoadedIndex = -1
    private var questions: List<Question> = emptyList()
    private var questionStartTime: Long = 0L
    private var questionDuration: Int = 20
    private var answerSubmitted = false
    private var hasLaunchedResult = false
    private var isDisconnectDialogShowing = false

    private var countDownTimer: CountDownTimer? = null
    private var disconnectCountDownTimer: CountDownTimer? = null
    private var indexListener: ValueEventListener? = null
    private var statusListener: ValueEventListener? = null
    private var phaseListener: ValueEventListener? = null
    private var gameStateListener: ValueEventListener? = null
    private var hostPresenceListener: ValueEventListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerGameBinding.inflate(layoutInflater)
        setContentView(binding.root)

        roomPin = intent.getStringExtra("ROOM_PIN") ?: intent.getStringExtra("pin") ?: ""
        sessionId = intent.getStringExtra("SESSION_ID") ?: roomPin
        userProfile = intent.getParcelableExtra("USER_PROFILE")

        setupListeners()
        attachRealtimeObservers()
    }

    private fun setupListeners() {
        binding.btnAnswerRed.setOnClickListener { submitAnswer(0) }
        binding.btnAnswerBlue.setOnClickListener { submitAnswer(1) }
        binding.btnAnswerYellow.setOnClickListener { submitAnswer(2) }
        binding.btnAnswerGreen.setOnClickListener { submitAnswer(3) }
    }

    private fun attachRealtimeObservers() {
        rtdb.goOnline()
        val roomRef = rtdb.getReference("rooms").child(roomPin)

        if (activeSessionId.isNotBlank() && activeSessionId != sessionId) {
            Log.d("PlayerGame", "Detached live score listener for old session=$activeSessionId")
            indexListener?.let { roomRef.removeEventListener(it) }
        }

        activeSessionId = sessionId
        Log.d("PlayerGame", "Attached live score listener for new session=$activeSessionId")
        Log.d("PlayerGame", "Student cached score reset for new session=$activeSessionId")

        binding.tvPlayerScoreRank.text = "Score: 0 · Rank: -"

        // 1. Observe Room Game State (Authoritative Primary Trigger)
        gameStateListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val gameState = snapshot.getValue(String::class.java) ?: "running"
                Log.d("PlayerGame", "game_state initial read = $gameState")
                if ((gameState == "lobby" || gameState == "ended") && !hasLaunchedResult && !isDisconnectDialogShowing) {
                    Log.d("PlayerGame", "Received game_state=$gameState -> Triggering disconnect dialog")
                    showTeacherDisconnectDialog()
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("PlayerGame", "gameStateListener cancelled: ${error.message}")
            }
        }
        roomRef.child("game_state").addValueEventListener(gameStateListener!!)

        // 2. Observe Host Presence (Fallback Trigger for Force-Kills)
        hostPresenceListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val isPresent = snapshot.getValue(Boolean::class.java) ?: true
                if (!isPresent && !hasLaunchedResult && !isDisconnectDialogShowing) {
                    Log.d("PlayerGame", "host_presence=false received -> showTeacherDisconnectDialog()")
                    showTeacherDisconnectDialog()
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("PlayerGame", "hostPresenceListener cancelled: ${error.message}")
            }
        }
        roomRef.child("host_presence").addValueEventListener(hostPresenceListener!!)

        // 3. Observe Room Status (Match End Trigger ONLY - Toast Branch Deleted)
        statusListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val status = snapshot.getValue(String::class.java) ?: ""
                if ((status.equals("ended", ignoreCase = true) || status.equals("Ended", ignoreCase = true)) && !hasLaunchedResult) {
                    hasLaunchedResult = true
                    navigateToResult()
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        roomRef.child("status").addValueEventListener(statusListener!!)

        // 4. Observe Questions & Current Question Index (Child Listener)
        indexListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val fullSession = snapshot.getValue(LiveSession::class.java)
                if (fullSession != null && fullSession.questions.isNotEmpty()) {
                    questions = fullSession.questions
                }

                val index = snapshot.child("currentQuestionIndex").getValue(Int::class.java) ?: 0
                val startTime = snapshot.child("questionStartTime").getValue(Long::class.java) ?: System.currentTimeMillis()

                if (index == lastLoadedIndex && startTime == questionStartTime) {
                    return
                }

                if (index >= 0) {
                    lastLoadedIndex = index
                    currentQuestionIndex = index
                    questionStartTime = startTime
                    answerSubmitted = false
                    Log.d("PlayerGame", "loadQuestion(index=$index)")
                    resetAnswerButtons()
                    displayCurrentQuestion()
                }

                fullSession?.let { updateLiveScoreAndRank(it) }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("PlayerGame", "Index observe cancelled: ${error.message}")
            }
        }
        roomRef.addValueEventListener(indexListener!!)

        // 5. Observe Phase (reveal -> show correct answer highlight)
        phaseListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val phase = snapshot.getValue(String::class.java) ?: "answering"
                if (phase == "reveal") {
                    showRevealPhase()
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        roomRef.child("phase").addValueEventListener(phaseListener!!)
    }

    private fun showTeacherDisconnectDialog() {
        if (isDisconnectDialogShowing || isFinishing || isDestroyed) return
        isDisconnectDialogShowing = true

        countDownTimer?.cancel()
        disableAllButtons()

        val dialog = AlertDialog.Builder(this)
            .setTitle("Teacher Disconnected")
            .setMessage("The teacher has left the game. You will be returned to the main menu in 5s.")
            .setPositiveButton("Return to Menu") { _, _ ->
                disconnectCountDownTimer?.cancel()
                returnToMainMenu()
            }
            .setCancelable(false)
            .create()

        dialog.show()

        disconnectCountDownTimer = object : CountDownTimer(5000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secs = (millisUntilFinished / 1000).toInt()
                dialog.setMessage("The teacher has left the game. You will be returned to the main menu in ${secs}s.")
            }

            override fun onFinish() {
                if (!isFinishing && !isDestroyed) {
                    dialog.dismiss()
                    returnToMainMenu()
                }
            }
        }.start()
    }

    private fun returnToMainMenu() {
        hasLaunchedResult = true
        answerSubmitted = false
        lastLoadedIndex = -1
        currentQuestionIndex = -1

        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("USER_PROFILE", userProfile)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        finish()
    }

    private fun displayCurrentQuestion() {
        if (currentQuestionIndex < 0 || currentQuestionIndex >= questions.size) return

        val q = questions[currentQuestionIndex]
        binding.tvPlayerQuestionTracker.text = "Question ${currentQuestionIndex + 1} of ${questions.size}"
        binding.tvPlayerQuestionText.text = q.text

        val opts = q.options
        binding.btnAnswerRed.text = opts.getOrNull(0) ?: "Option A"
        binding.btnAnswerBlue.text = opts.getOrNull(1) ?: "Option B"
        binding.btnAnswerYellow.text = opts.getOrNull(2) ?: "Option C"
        binding.btnAnswerGreen.text = opts.getOrNull(3) ?: "Option D"

        binding.tvPlayerWaitingStatus.visibility = View.GONE

        startPlayerTimer()
    }

    private fun startPlayerTimer() {
        countDownTimer?.cancel()
        val elapsed = (System.currentTimeMillis() - questionStartTime) / 1000
        val remaining = (questionDuration - elapsed).toInt().coerceAtLeast(0)

        binding.progressPlayerTimer.max = questionDuration
        binding.progressPlayerTimer.progress = remaining

        countDownTimer = object : CountDownTimer(remaining * 1000L, 100) {
            override fun onTick(millisUntilFinished: Long) {
                val secs = (millisUntilFinished / 1000).toInt()
                binding.tvPlayerTimerText.text = "${secs}s"
                binding.progressPlayerTimer.progress = secs
            }

            override fun onFinish() {
                binding.tvPlayerTimerText.text = "0s"
                binding.progressPlayerTimer.progress = 0
                disableAllButtons()
            }
        }.start()
    }

    private fun submitAnswer(selectedChoice: Int) {
        if (answerSubmitted) return
        answerSubmitted = true

        countDownTimer?.cancel()
        disableAllButtons()
        binding.tvPlayerWaitingStatus.visibility = View.VISIBLE

        val q = questions.getOrNull(currentQuestionIndex) ?: return
        val isCorrect = (selectedChoice == q.correctOptionIndex)
        val timeMs = (System.currentTimeMillis() - questionStartTime).coerceAtLeast(0L)
        val remainingSeconds = ((questionDuration * 1000L - timeMs) / 1000L).toInt().coerceAtLeast(0)
        val points = if (isCorrect) maxOf(50, 500 + (remainingSeconds * 25)) else 0

        val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: userProfile?.uid ?: "student"
        val answerMap = mapOf(
            "choiceIndex" to selectedChoice,
            "timestamp" to System.currentTimeMillis(),
            "timeMs" to timeMs,
            "remainingSeconds" to remainingSeconds,
            "correct" to isCorrect
        )

        rtdb.getReference("rooms").child(roomPin).child("answers").child(currentQuestionIndex.toString()).child(myUid)
            .setValue(answerMap)
            .addOnCompleteListener {
                binding.tvPlayerWaitingStatus.visibility = View.VISIBLE
                binding.btnAnswerRed.isEnabled = false
                binding.btnAnswerBlue.isEnabled = false
                binding.btnAnswerYellow.isEnabled = false
                binding.btnAnswerGreen.isEnabled = false
            }
            .addOnSuccessListener { Log.d("PlayerGame", "Answer saved: choice=$selectedChoice, isCorrect=$isCorrect, pts=$points") }
            .addOnFailureListener { e -> Log.e("PlayerGame", "Answer write failed", e) }

        updatePlayerScoreAndCorrectCount("rooms/$roomPin/players/$myUid", points, isCorrect)
        updatePlayerScoreAndCorrectCount("rooms/$roomPin/participants/$myUid", points, isCorrect)
        updatePlayerScoreAndCorrectCount("liveSessions/$sessionId/participants/$myUid", points, isCorrect)
    }

    private fun updatePlayerScoreAndCorrectCount(path: String, points: Int, isCorrect: Boolean) {
        val ref = rtdb.getReference(path)
        ref.get().addOnSuccessListener { snapshot ->
            val currentScore = snapshot.child("score").getValue(Int::class.java) ?: 0
            val currentCorrect = snapshot.child("totalCorrect").getValue(Int::class.java) ?: 0
            val currentStreak = snapshot.child("streak").getValue(Int::class.java) ?: 0
            val newStreak = if (isCorrect) currentStreak + 1 else 0

            val updates = mutableMapOf<String, Any>(
                "score" to (currentScore + points),
                "streak" to newStreak
            )
            if (isCorrect) {
                updates["totalCorrect"] = currentCorrect + 1
            }
            ref.updateChildren(updates).addOnSuccessListener {
                val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: userProfile?.uid ?: "student"
                Log.d("AnswerSubmit", "uid=$myUid correct=$isCorrect streak=$newStreak question=$currentQuestionIndex")
                Log.d("PlayerGame", "streak updated uid=$myUid streak=$newStreak")
            }
        }
    }

    private fun showRevealPhase() {
        val q = questions.getOrNull(currentQuestionIndex) ?: return
        binding.tvPlayerWaitingStatus.visibility = View.VISIBLE

        val correctChoice = q.correctOptionIndex
        val correctText = q.options.getOrNull(correctChoice) ?: ""

        binding.tvPlayerWaitingStatus.text = "Reveal Phase! Correct: $correctText"
    }

    private fun updateLiveScoreAndRank(session: LiveSession) {
        val myName = userProfile?.displayName ?: ""

        val playerList = mutableListOf<Player>()
        session.participants.forEach { (uid, data) ->
            if (uid != session.hostTeacherId && !data.displayName.contains("(Host)")) {
                playerList.add(Player(name = data.displayName, score = data.score, streak = data.streak))
            }
        }
        playerList.sortByDescending { it.score }

        val myIndex = playerList.indexOfFirst { it.name == myName || it.name == userProfile?.displayName }
        val myRank = if (myIndex >= 0) myIndex + 1 else 1
        val myScore = playerList.find { it.name == myName || it.name == userProfile?.displayName }?.score ?: 0

        binding.tvPlayerScoreRank.text = "Score: $myScore · Rank: $myRank"
    }

    private fun resetAnswerButtons() {
        binding.btnAnswerRed.isEnabled = true
        binding.btnAnswerBlue.isEnabled = true
        binding.btnAnswerYellow.isEnabled = true
        binding.btnAnswerGreen.isEnabled = true

        binding.btnAnswerRed.alpha = 1.0f
        binding.btnAnswerBlue.alpha = 1.0f
        binding.btnAnswerYellow.alpha = 1.0f
        binding.btnAnswerGreen.alpha = 1.0f
    }

    private fun disableAllButtons() {
        binding.btnAnswerRed.isEnabled = false
        binding.btnAnswerBlue.isEnabled = false
        binding.btnAnswerYellow.isEnabled = false
        binding.btnAnswerGreen.isEnabled = false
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

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        disconnectCountDownTimer?.cancel()
        val roomRef = rtdb.getReference("rooms").child(roomPin)
        statusListener?.let { roomRef.child("status").removeEventListener(it) }
        indexListener?.let { roomRef.removeEventListener(it) }
        phaseListener?.let { roomRef.child("phase").removeEventListener(it) }
        gameStateListener?.let { roomRef.child("game_state").removeEventListener(it) }
        hostPresenceListener?.let { roomRef.child("host_presence").removeEventListener(it) }
    }
}
