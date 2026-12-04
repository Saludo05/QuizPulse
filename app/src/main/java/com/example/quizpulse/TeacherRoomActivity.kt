package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityTeacherRoomBinding
import com.example.quizpulse.viewmodels.TeacherRoomViewModel
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class TeacherRoomActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTeacherRoomBinding
    private val viewModel: TeacherRoomViewModel by viewModels()
    private var userProfile: UserProfile? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTeacherRoomBinding.inflate(layoutInflater)
        setContentView(binding.root)

        userProfile = intent.getParcelableExtra("USER_PROFILE")

        setupUI()
        observeViewModel()
    }

    override fun onResume() {
        super.onResume()
        val uid = userProfile?.uid?.ifBlank { null } ?: FirebaseAuth.getInstance().currentUser?.uid ?: ""
        viewModel.observeLiveQuizzes(uid)
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.detachListeners()
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }
        
        binding.btnCreateQuiz.setOnClickListener {
            val intent = Intent(this, CreateQuizActivity::class.java).apply {
                putExtra("TEACHER_ID", userProfile?.uid)
            }
            startActivity(intent)
        }

        binding.rvSavedQuizzes.layoutManager = LinearLayoutManager(this)
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.quizzes.collect { quizzes ->
                if (quizzes.isEmpty()) {
                    binding.tvEmptyQuizzes.visibility = View.VISIBLE
                    binding.rvSavedQuizzes.visibility = View.GONE
                } else {
                    binding.tvEmptyQuizzes.visibility = View.GONE
                    binding.rvSavedQuizzes.visibility = View.VISIBLE
                    
                    binding.rvSavedQuizzes.adapter = QuizAdapter(
                        quizzes,
                        onHostClick = { quiz ->
                            Toast.makeText(this@TeacherRoomActivity, "Hosting Room for ${quiz.title}...", Toast.LENGTH_SHORT).show()
                            val intent = Intent(this@TeacherRoomActivity, LobbyActivity::class.java).apply {
                                putExtra("QUIZ_OBJ", quiz)
                                putExtra("IS_HOST", true)
                                putExtra("USER_PROFILE", userProfile)
                            }
                            startActivity(intent)
                        },
                        onEditClick = { quiz ->
                            val intent = Intent(this@TeacherRoomActivity, CreateQuizActivity::class.java).apply {
                                putExtra("TEACHER_ID", userProfile?.uid)
                                putExtra("QUIZ_TO_EDIT", quiz)
                            }
                            startActivity(intent)
                        },
                        onDeleteClick = { quiz ->
                            showDeleteConfirmDialog(quiz)
                        }
                    )
                }
            }
        }
    }

    private fun showDeleteConfirmDialog(quiz: Quiz) {
        AlertDialog.Builder(this)
            .setTitle("Delete Quiz")
            .setMessage("Are you sure you want to delete '${quiz.title}'?")
            .setPositiveButton("Delete") { _, _ ->
                val uid = userProfile?.uid?.ifBlank { null } ?: FirebaseAuth.getInstance().currentUser?.uid ?: ""
                viewModel.deleteQuiz(quiz, uid)
                Toast.makeText(this, "Quiz deleted", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
