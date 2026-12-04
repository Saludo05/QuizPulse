package com.example.quizpulse

import android.animation.ObjectAnimator
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.quizpulse.data.models.Question
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.databinding.ActivityGameBinding
import com.example.quizpulse.databinding.DialogResultBinding
import java.util.Locale

class GameActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGameBinding
    private val viewModel: GameViewModel by viewModels()
    private lateinit var preferenceManager: PreferenceManager
    
    private var countDownTimer: CountDownTimer? = null
    private var isAnswering = true
    private var customQuiz: Quiz? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGameBinding.inflate(layoutInflater)
        setContentView(binding.root)

        preferenceManager = PreferenceManager(this)

        customQuiz = intent.getParcelableExtra("QUIZ_OBJ")

        setupObservers()
        setupListeners()

        if (viewModel.questions.isEmpty()) {
            val questions = if (customQuiz != null && customQuiz!!.questions.isNotEmpty()) {
                customQuiz!!.questions
            } else {
                val loaded = QuestionBank.loadAndShuffleQuestions(this)
                if (loaded.size >= 10) loaded.take(10) else loaded
            }

            if (questions.isEmpty()) {
                Toast.makeText(this, getString(R.string.msg_room_not_found), Toast.LENGTH_LONG).show()
                finish()
                return
            }
            viewModel.initGame(questions)
        }

        startCountdown()
    }

    private fun startCountdown() {
        binding.countdownOverlay.visibility = View.VISIBLE
        var count = 3
        
        val handler = Handler(Looper.getMainLooper())
        val runnable = object : Runnable {
            override fun run() {
                if (count > 0) {
                    binding.countdownText.text = count.toString()
                    count--
                    handler.postDelayed(this, 1000)
                } else {
                    binding.countdownText.text = "GO!"
                    handler.postDelayed({
                        binding.countdownOverlay.visibility = View.GONE
                        viewModel.currentQuestionIndex.value?.let { displayQuestion(it) }
                    }, 500)
                }
            }
        }
        handler.post(runnable)
    }

    private fun setupObservers() {
        viewModel.score.observe(this) { score ->
            binding.scoreText.text = getString(R.string.label_score) + ": $score"
            animateScoreUpdate()
        }

        viewModel.streak.observe(this) { streak ->
            binding.streakText.text = getString(R.string.label_streak) + ": $streak"
        }

        viewModel.currentQuestionIndex.observe(this) { index ->
            displayQuestion(index)
        }

        viewModel.isGameOver.observe(this) { isOver ->
            if (isOver) showResultDialog()
        }
    }

    private fun setupListeners() {
        binding.answerA.setOnClickListener { checkAnswer(0) }
        binding.answerB.setOnClickListener { checkAnswer(1) }
        binding.answerC.setOnClickListener { checkAnswer(2) }
        binding.answerD.setOnClickListener { checkAnswer(3) }
    }

    private fun displayQuestion(index: Int) {
        val q = viewModel.questions[index]
        binding.questionTracker.text = String.format(Locale.getDefault(), "Question %d of %d", index + 1, viewModel.questions.size)
        binding.questionText.text = q.text
        
        val opts = q.options
        binding.answerA.text = "▲  ${opts.getOrNull(0) ?: ""}"
        binding.answerB.text = "◆  ${opts.getOrNull(1) ?: ""}"
        binding.answerC.text = "●  ${opts.getOrNull(2) ?: ""}"
        binding.answerD.text = "■  ${opts.getOrNull(3) ?: ""}"

        resetChoiceColors()

        binding.timerProgress.max = preferenceManager.timerSeconds
        binding.timerProgress.progress = preferenceManager.timerSeconds
        isAnswering = true
        startTimer()
    }

    private fun resetChoiceColors() {
        binding.answerA.setBackgroundColor(Color.parseColor("#E21B3C")) // Choice 1: Red
        binding.answerB.setBackgroundColor(Color.parseColor("#1368CE")) // Choice 2: Blue
        binding.answerC.setBackgroundColor(Color.parseColor("#D89E00")) // Choice 3: Yellow
        binding.answerD.setBackgroundColor(Color.parseColor("#E91E63")) // Choice 4: Pink
    }

    private fun startTimer() {
        countDownTimer?.cancel()
        countDownTimer = object : CountDownTimer(preferenceManager.timerSeconds * 1000L, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt()
                binding.timerText.text = String.format(Locale.getDefault(), "%ds", secondsRemaining)
                binding.timerProgress.progress = secondsRemaining
            }

            override fun onFinish() {
                binding.timerProgress.progress = 0
                if (isAnswering) {
                    isAnswering = false
                    viewModel.onAnswered(false)
                    Toast.makeText(this@GameActivity, "Time's Up!", Toast.LENGTH_SHORT).show()
                    moveToNextQuestionAfterDelay()
                }
            }
        }.start()
    }

    private fun checkAnswer(selected: Int) {
        if (!isAnswering) return
        isAnswering = false
        countDownTimer?.cancel()

        val current = viewModel.questions[viewModel.currentQuestionIndex.value ?: 0]
        val isCorrect = selected == current.correctOptionIndex

        if (isCorrect) {
            viewModel.onAnswered(true)
            Toast.makeText(this, "Correct Answer!", Toast.LENGTH_SHORT).show()
        } else {
            viewModel.onAnswered(false)
            val correctChoiceNum = current.correctOptionIndex + 1
            Toast.makeText(this, "Wrong! Correct answer was Choice $correctChoiceNum", Toast.LENGTH_SHORT).show()
        }

        moveToNextQuestionAfterDelay()
    }

    private fun moveToNextQuestionAfterDelay() {
        Handler(Looper.getMainLooper()).postDelayed({
            viewModel.nextQuestion()
        }, 1500)
    }

    private fun animateScoreUpdate() {
        val scaleX = ObjectAnimator.ofFloat(binding.scoreText, "scaleX", 1f, 1.3f, 1f)
        val scaleY = ObjectAnimator.ofFloat(binding.scoreText, "scaleY", 1f, 1.3f, 1f)
        scaleX.duration = 200
        scaleY.duration = 200
        scaleX.start()
        scaleY.start()
    }

    private fun showResultDialog() {
        val correctCount = viewModel.correctAnswersInGame
        val totalQuestions = viewModel.questions.size

        val score = viewModel.score.value ?: 0
        if (score > preferenceManager.bestScore) {
            preferenceManager.bestScore = score
        }
        preferenceManager.updateStats(correctCount, totalQuestions)

        val leaderboardManager = LeaderboardManager(this)
        leaderboardManager.addEntry(preferenceManager.playerName, score)

        val dialogBinding = DialogResultBinding.inflate(layoutInflater)
        dialogBinding.resultScore.text = "You got $correctCount out of $totalQuestions correct!"
        dialogBinding.resultStreak.text = getString(R.string.label_max_streak, viewModel.streak.value ?: 0)
        dialogBinding.resultBestScore.text = getString(R.string.label_best_score, preferenceManager.bestScore)
        dialogBinding.resultButton.text = "Back to Teacher's Room"

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .setCancelable(false)
            .create()

        dialog.window?.let {
            it.setBackgroundDrawableResource(android.R.color.transparent)
            it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            it.setWindowAnimations(R.style.DialogAnimation)
        }

        dialog.show()

        dialogBinding.resultButton.setOnClickListener {
            dialog.dismiss()
            finish()
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        }

        dialogBinding.playAgainButton.setOnClickListener {
            dialog.dismiss()
            restartQuiz()
        }
    }

    private fun restartQuiz() {
        val questions = if (customQuiz != null && customQuiz!!.questions.isNotEmpty()) {
            customQuiz!!.questions
        } else {
            val loaded = QuestionBank.loadAndShuffleQuestions(this)
            if (loaded.size >= 10) loaded.take(10) else loaded
        }
        viewModel.initGame(questions)
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
    }
}
