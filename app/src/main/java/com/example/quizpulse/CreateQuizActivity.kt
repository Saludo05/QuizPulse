package com.example.quizpulse

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.RadioButton
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.quizpulse.data.models.Question
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.databinding.ActivityCreateQuizBinding
import com.example.quizpulse.viewmodels.TeacherRoomViewModel
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth

class CreateQuizActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCreateQuizBinding
    private val viewModel: TeacherRoomViewModel by viewModels()
    private val questions = mutableListOf<Question>()
    private lateinit var questionAdapter: QuestionAdapter
    private var quizToEdit: Quiz? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCreateQuizBinding.inflate(layoutInflater)
        setContentView(binding.root)

        quizToEdit = intent.getParcelableExtra("QUIZ_TO_EDIT")

        setupUI()
        loadQuizIfEditing()
    }

    private fun loadQuizIfEditing() {
        quizToEdit?.let { quiz ->
            binding.toolbar.title = "Edit Quiz"
            binding.etQuizTitle.setText(quiz.title)
            questions.clear()
            questions.addAll(quiz.questions)
            questionAdapter.notifyDataSetChanged()
        }
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }
        
        questionAdapter = QuestionAdapter(questions) { position ->
            if (position in questions.indices) {
                showRemoveQuestionDialog(position)
            }
        }
        binding.rvQuestionsPreview.layoutManager = LinearLayoutManager(this)
        binding.rvQuestionsPreview.adapter = questionAdapter
        
        binding.btnAddQuestion.setOnClickListener { showAddQuestionDialog() }
        
        binding.btnPublishAndHost.setOnClickListener {
            saveAndHandleQuiz(mode = "HOST_LOBBY")
        }

        binding.btnSaveQuiz.setOnClickListener {
            saveAndHandleQuiz(mode = "SAVE_DRAFT")
        }
    }

    private fun showRemoveQuestionDialog(position: Int) {
        AlertDialog.Builder(this)
            .setTitle("Remove Question")
            .setMessage("Are you sure you want to remove question #${position + 1}?")
            .setPositiveButton("Remove") { _, _ ->
                if (position in questions.indices) {
                    questions.removeAt(position)
                    questionAdapter.notifyItemRemoved(position)
                    questionAdapter.notifyItemRangeChanged(position, questions.size)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveAndHandleQuiz(mode: String) {
        val title = binding.etQuizTitle.text.toString().trim()

        if (title.isBlank()) {
            Toast.makeText(this, getString(R.string.err_empty_field), Toast.LENGTH_SHORT).show()
            return
        }

        if (questions.isEmpty()) {
            Toast.makeText(this, "Please add at least one question", Toast.LENGTH_SHORT).show()
            return
        }

        val uid = FirebaseAuth.getInstance().currentUser?.uid 
            ?: intent.getStringExtra("TEACHER_ID")?.ifBlank { null }
            ?: quizToEdit?.teacherId?.ifBlank { null }

        if (uid.isNullOrBlank()) {
            Toast.makeText(this, "Please sign in as teacher first", Toast.LENGTH_LONG).show()
            return
        }

        val isDraftMode = (mode == "SAVE_DRAFT")
        val status = if (isDraftMode) "Draft" else "Published"
        val existingId = quizToEdit?.id ?: ""

        val quiz = Quiz(
            id = existingId,
            title = title,
            subject = "General",
            hostId = uid,
            teacherId = uid,
            questions = questions,
            status = status,
            isDraft = isDraftMode
        )

        viewModel.saveQuiz(quiz, uid)

        if (mode == "HOST_LOBBY") {
            Toast.makeText(this, "Quiz published! Opening lobby...", Toast.LENGTH_SHORT).show()
            val intent = Intent(this, LobbyActivity::class.java).apply {
                putExtra("QUIZ_OBJ", quiz)
                putExtra("IS_HOST", true)
            }
            startActivity(intent)
            finish()
        } else {
            Toast.makeText(this, if (existingId.isNotEmpty()) "Quiz updated successfully!" else "Quiz saved as Draft!", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun showAddQuestionDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_question, null)
        val etText = dialogView.findViewById<EditText>(R.id.etQuestionText)
        val etOptA = dialogView.findViewById<EditText>(R.id.etOptionA)
        val etOptB = dialogView.findViewById<EditText>(R.id.etOptionB)
        val etOptC = dialogView.findViewById<EditText>(R.id.etOptionC)
        val etOptD = dialogView.findViewById<EditText>(R.id.etOptionD)
        
        val rbA = dialogView.findViewById<RadioButton>(R.id.rbA)
        val rbB = dialogView.findViewById<RadioButton>(R.id.rbB)
        val rbC = dialogView.findViewById<RadioButton>(R.id.rbC)
        val rbD = dialogView.findViewById<RadioButton>(R.id.rbD)

        val cardA = dialogView.findViewById<MaterialCardView>(R.id.cardOptionA)
        val cardB = dialogView.findViewById<MaterialCardView>(R.id.cardOptionB)
        val cardC = dialogView.findViewById<MaterialCardView>(R.id.cardOptionC)
        val cardD = dialogView.findViewById<MaterialCardView>(R.id.cardOptionD)

        var selectedCorrectIndex = 0

        fun selectOption(selectedIdx: Int) {
            selectedCorrectIndex = selectedIdx
            rbA?.isChecked = (selectedIdx == 0)
            rbB?.isChecked = (selectedIdx == 1)
            rbC?.isChecked = (selectedIdx == 2)
            rbD?.isChecked = (selectedIdx == 3)

            val whiteColor = Color.WHITE
            cardA?.strokeWidth = if (selectedIdx == 0) 6 else 0
            cardA?.strokeColor = whiteColor
            cardB?.strokeWidth = if (selectedIdx == 1) 6 else 0
            cardB?.strokeColor = whiteColor
            cardC?.strokeWidth = if (selectedIdx == 2) 6 else 0
            cardC?.strokeColor = whiteColor
            cardD?.strokeWidth = if (selectedIdx == 3) 6 else 0
            cardD?.strokeColor = whiteColor
        }

        selectOption(0)

        val clickListener = View.OnClickListener { v ->
            when (v.id) {
                R.id.cardOptionA, R.id.rbA -> selectOption(0)
                R.id.cardOptionB, R.id.rbB -> selectOption(1)
                R.id.cardOptionC, R.id.rbC -> selectOption(2)
                R.id.cardOptionD, R.id.rbD -> selectOption(3)
            }
        }

        cardA?.setOnClickListener(clickListener)
        cardB?.setOnClickListener(clickListener)
        cardC?.setOnClickListener(clickListener)
        cardD?.setOnClickListener(clickListener)

        rbA?.setOnClickListener(clickListener)
        rbB?.setOnClickListener(clickListener)
        rbC?.setOnClickListener(clickListener)
        rbD?.setOnClickListener(clickListener)

        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Add Question") { _, _ ->
                val qText = etText.text.toString().trim()
                val a = etOptA.text.toString().trim()
                val b = etOptB.text.toString().trim()
                val c = etOptC.text.toString().trim()
                val d = etOptD.text.toString().trim()

                if (qText.isEmpty() || a.isEmpty() || b.isEmpty() || c.isEmpty() || d.isEmpty()) {
                    Toast.makeText(this, getString(R.string.msg_missing_info), Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }

                val q = Question(
                    text = qText,
                    options = listOf(a, b, c, d),
                    correctOptionIndex = selectedCorrectIndex
                )
                questions.add(q)
                questionAdapter.notifyItemInserted(questions.size - 1)
                Toast.makeText(this, "Question added to quiz!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.dialog_cancel), null)
            .show()
    }
}
