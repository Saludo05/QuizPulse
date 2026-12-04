package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.quizpulse.data.models.AuthState
import com.example.quizpulse.databinding.ActivityRegisterBinding
import com.example.quizpulse.viewmodels.RegisterViewModel
import kotlinx.coroutines.launch

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private val viewModel: RegisterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupListeners()
        setupValidationRealTime()
        observeViewModel()
    }

    private fun setupListeners() {
        binding.btnRegister.setOnClickListener {
            // Retrieve User Input into variables (Midterm Requirement)
            val name = binding.nameEditText.text.toString().trim()
            val email = binding.emailEditText.text.toString().trim()
            val pass = binding.passwordEditText.text.toString()
            val confirmPass = binding.confirmPasswordEditText.text.toString()
            val role = if (binding.teacherRadio.isChecked) "teacher" else "student"

            // Basic Conditions for Validation (Midterm Requirement)
            if (validateForm(name, email, pass, confirmPass)) {
                viewModel.register(name, email, pass, confirmPass, role)
            }
        }

        binding.btnGoToLogin.setOnClickListener {
            finish()
        }
    }

    private fun setupValidationRealTime() {
        // Clearing errors as user types (Event Handling)
        binding.nameEditText.doOnTextChanged { _, _, _, _ -> binding.nameInputLayout.error = null }
        binding.emailEditText.doOnTextChanged { _, _, _, _ -> binding.emailInputLayout.error = null }
        binding.passwordEditText.doOnTextChanged { _, _, _, _ -> binding.passwordInputLayout.error = null }
        binding.confirmPasswordEditText.doOnTextChanged { _, _, _, _ -> binding.confirmPasswordInputLayout.error = null }
    }

    private fun validateForm(name: String, email: String, pass: String, confirmPass: String): Boolean {
        var isValid = true

        if (name.isEmpty()) {
            binding.nameInputLayout.error = getString(R.string.err_empty_field)
            isValid = false
        }
        if (email.isEmpty()) {
            binding.emailInputLayout.error = getString(R.string.err_empty_field)
            isValid = false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.emailInputLayout.error = getString(R.string.err_invalid_email)
            isValid = false
        }
        if (pass.isEmpty()) {
            binding.passwordInputLayout.error = getString(R.string.err_empty_field)
            isValid = false
        } else if (pass.length < 6) {
            binding.passwordInputLayout.error = getString(R.string.err_password_short)
            isValid = false
        }
        if (confirmPass != pass) {
            binding.confirmPasswordInputLayout.error = getString(R.string.err_passwords_dont_match)
            isValid = false
        }

        return isValid
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.authState.collect { state ->
                when (state) {
                    is AuthState.Loading -> {
                        binding.progressBar.visibility = View.VISIBLE
                        binding.btnRegister.isEnabled = false
                        // Response for action
                        Toast.makeText(this@RegisterActivity, getString(R.string.msg_processing), Toast.LENGTH_SHORT).show()
                    }
                    is AuthState.Authenticated -> {
                        binding.progressBar.visibility = View.GONE
                        val intent = Intent(this@RegisterActivity, MainActivity::class.java).apply {
                            putExtra("USER_PROFILE", state.userProfile)
                        }
                        startActivity(intent)
                        finishAffinity()
                    }
                    is AuthState.Unauthenticated -> {
                        binding.progressBar.visibility = View.GONE
                        binding.btnRegister.isEnabled = true
                    }
                    is AuthState.Error -> {
                        binding.progressBar.visibility = View.GONE
                        binding.btnRegister.isEnabled = true
                        Toast.makeText(this@RegisterActivity, state.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}
