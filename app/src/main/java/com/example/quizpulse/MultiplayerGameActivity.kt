package com.example.quizpulse

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.data.models.ParticipantData
import com.example.quizpulse.data.models.Question
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityMultiplayerGameBinding
import com.example.quizpulse.viewmodels.MultiplayerGameViewModel
import kotlinx.coroutines.launch
import java.util.*

class MultiplayerGameActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMultiplayerGameBinding
    private val viewModel: MultiplayerGameViewModel by viewModels()
    
    private lateinit var sessionId: String
    private var userProfile: UserProfile? = null
    
    private var currentQuestionIndex = -1
    private var questions: List<Question> = emptyList()
    private var timerSeconds = 15
    private var isAnswering = false
    private var isRoundOver = false
    private var countDownTimer: CountDownTimer? = null
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMultiplayerGameBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionId = intent.getStringExtra("SESSION_ID") ?: ""
        userProfile = intent.getParcelableExtra("USER_PROFILE")
        
        setupListeners()
        observeViewModel()
        
        viewModel.observeSession(sessionId)
    }

    private fun setupListeners() {
        binding.answerA.setOnClickListener { submitAnswer(0) }
        binding.answerB.setOnClickListener { submitAnswer(1) }
        binding.answerC.setOnClickListener { submitAnswer(2) }
        binding.answerD.setOnClickListener { submitAnswer(3) }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.session.collect { session ->
                session?.let { handleSessionUpdate(it) }
            }
        }
        lifecycleScope.launch {
            viewModel.questions.collect { qList ->
                questions = qList
            }
        }
    }

    private fun handleSessionUpdate(session: LiveSession) {
        val index = session.currentQuestionIndex
        val status = session.status

        if (status == "Ended") {
            navigateToResults()
            return
        }

        if (index != currentQuestionIndex && index >= 0) {
            currentQuestionIndex = index
            isRoundOver = false
            startQuestionFlow()
        }
        
        updateRankings(session.participants)
    }

    private fun startQuestionFlow() {
        binding.rankingContainer.visibility = View.GONE
        binding.countdownOverlay.visibility = View.VISIBLE
        var count = 3
        val handler = Handler(Looper.getMainLooper())
        
        val countdownRunnable = object : Runnable {
            override fun run() {
                if (count > 0) {
                    binding.countdownText.text = count.toString()
                    count--
                    handler.postDelayed(this, 1000)
                } else {
                    binding.countdownOverlay.visibility = View.GONE
                    displayQuestion()
                }
            }
        }
        handler.post(countdownRunnable)
    }

    private fun displayQuestion() {
        if (currentQuestionIndex < 0 || currentQuestionIndex >= questions.size) return
        
        val q = questions[currentQuestionIndex]
        binding.questionTracker.text = "Q ${currentQuestionIndex + 1}/${questions.size}"
        binding.questionText.text = q.text
        
        val opts = q.options
        binding.answerA.text = "▲  ${opts.getOrNull(0) ?: ""}"
        binding.answerB.text = "◆  ${opts.getOrNull(1) ?: ""}"
        binding.answerC.text = "●  ${opts.getOrNull(2) ?: ""}"
        binding.answerD.text = "■  ${opts.getOrNull(3) ?: ""}"

        resetButtons()
        isAnswering = true
        startTimer()
    }

    private fun startTimer() {
        countDownTimer?.cancel()
        binding.timerProgress.max = timerSeconds
        
        countDownTimer = object : CountDownTimer(timerSeconds * 1000L, 100) {
            override fun onTick(millisUntilFinished: Long) {
                val seconds = (millisUntilFinished / 1000).toInt()
                binding.timerText.text = "Time: ${seconds}s"
                binding.timerProgress.progress = seconds
            }

            override fun onFinish() {
                if (isAnswering) {
                    isAnswering = false
                    showRankings()
                }
            }
        }.start()
    }

    private fun submitAnswer(selected: Int) {
        if (!isAnswering) return
        isAnswering = false
        countDownTimer?.cancel()

        val q = questions.getOrNull(currentQuestionIndex) ?: return
        val isCorrect = selected == q.correctOptionIndex
        
        viewModel.submitAnswer(sessionId, userProfile?.uid ?: "", isCorrect)
        
        val color = if (isCorrect) R.color.success_green else R.color.error_red
        
        val button = when(selected) {
            0 -> binding.answerA
            1 -> binding.answerB
            2 -> binding.answerC
            else -> binding.answerD
        }
        button.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, color))
        button.strokeColor = ColorStateList.valueOf(Color.WHITE)
        
        Handler(Looper.getMainLooper()).postDelayed({
            showRankings()
        }, 2000)
    }

    private fun showRankings() {
        if (isRoundOver) return
        isRoundOver = true
        
        binding.rankingContainer.visibility = View.VISIBLE
        
        val isHost = viewModel.session.value?.hostTeacherId == userProfile?.uid
        if (isHost) {
            Handler(Looper.getMainLooper()).postDelayed({
                val session = viewModel.session.value ?: return@postDelayed
                if (currentQuestionIndex + 1 < questions.size) {
                    viewModel.nextQuestion(sessionId, currentQuestionIndex + 1)
                } else {
                    viewModel.finishGame(sessionId)
                }
            }, 5000)
        }
    }

    private fun updateRankings(participants: Map<String, ParticipantData>) {
        val playersList = mutableListOf<Player>()
        participants.forEach { (uid, data) ->
            playersList.add(Player(data.displayName, score = data.score, streak = data.streak))
            
            if (uid == userProfile?.uid) {
                binding.scoreText.text = "SCORE: ${String.format(Locale.US, "%,d", data.score)} pts"
                binding.streakText.text = "Streak: ${data.streak}x 🔥"
            }
        }
        
        playersList.sortByDescending { it.score }
        val top3 = playersList.take(3).map { 
            LeaderboardEntry(it.name, it.score, if (it.streak >= 3) "🔥 x${it.streak}" else "")
        }
        
        binding.rvLiveRankings.layoutManager = LinearLayoutManager(this)
        binding.rvLiveRankings.adapter = LeaderboardAdapter(top3)
    }

    private fun resetButtons() {
        val whiteColor = ColorStateList.valueOf(Color.WHITE)
        
        binding.answerA.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#E21B3C"))
        binding.answerA.strokeColor = whiteColor
        binding.answerB.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1368CE"))
        binding.answerB.strokeColor = whiteColor
        binding.answerC.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#D89E00"))
        binding.answerC.strokeColor = whiteColor
        binding.answerD.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#E91E63"))
        binding.answerD.strokeColor = whiteColor
    }

    private fun navigateToResults() {
        val intent = Intent(this, MultiplayerResultActivity::class.java).apply {
            putExtra("SESSION_ID", sessionId)
            putExtra("USER_PROFILE", userProfile)
        }
        startActivity(intent)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
    }
}
