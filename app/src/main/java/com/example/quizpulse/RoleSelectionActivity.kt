package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityRoleSelectionBinding
import com.google.android.material.card.MaterialCardView

class RoleSelectionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRoleSelectionBinding
    private var selectedRole: String = "student"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRoleSelectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupCardClickListeners()
        setupSubmitListener()
    }

    private fun setupCardClickListeners() {
        binding.cardTeacher.setOnClickListener { selectCard(binding.cardTeacher, "teacher") }
        binding.cardProfessional.setOnClickListener { selectCard(binding.cardProfessional, "professional") }
        binding.cardStudent.setOnClickListener { selectCard(binding.cardStudent, "student") }
        binding.cardPersonal.setOnClickListener { selectCard(binding.cardPersonal, "personal") }
    }

    private fun selectCard(selectedCard: MaterialCardView, role: String) {
        // Reset all 4 cards: strokeWidth = 0dp
        val dp4 = (4 * resources.displayMetrics.density).toInt()
        binding.cardTeacher.strokeWidth = 0
        binding.cardProfessional.strokeWidth = 0
        binding.cardStudent.strokeWidth = 0
        binding.cardPersonal.strokeWidth = 0

        // Set clicked card: strokeWidth = 4dp
        selectedCard.strokeWidth = dp4
        selectedRole = role

        // Make bottom Checkmark and "Great!" text visible
        binding.layoutBottomSuccess.visibility = View.VISIBLE
    }

    private fun setupSubmitListener() {
        val clickListener = View.OnClickListener {
            val isTeacherRole = (selectedRole == "teacher" || selectedRole == "professional")
            val userProfile = UserProfile(
                displayName = if (isTeacherRole) "Prof. Teacher" else "Player",
                role = if (isTeacherRole) "teacher" else "student"
            )

            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra("USER_PROFILE", userProfile)
                putExtra("SELECTED_ROLE", selectedRole)
            }
            startActivity(intent)
            finish()
        }

        binding.layoutBottomSuccess.setOnClickListener(clickListener)
        binding.imgCheckmark.setOnClickListener(clickListener)
        binding.tvGreat.setOnClickListener(clickListener)
    }
}
