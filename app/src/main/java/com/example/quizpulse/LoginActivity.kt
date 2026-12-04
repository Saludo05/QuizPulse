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
import com.example.quizpulse.databinding.ActivityLoginBinding
import com.example.quizpulse.viewmodels.LoginViewModel
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val viewModel: LoginViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupListeners()
        setupValidationRealTime()
        observeViewModel()
    }

    private fun setupListeners() {
        binding.btnLogin.setOnClickListener {
            // Retrieving User Input into variables (Midterm Requirement)
            val email = binding.emailEditText.text.toString().trim()
            val pass = binding.passwordEditText.text.toString()

            // Basic Validation Conditions (Midterm Requirement)
            if (validateForm(email, pass)) {
                viewModel.login(email, pass)
            }
        }

        binding.btnGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun setupValidationRealTime() {
        // Event Handling: Clearing error state as user types
        binding.emailEditText.doOnTextChanged { _, _, _, _ -> binding.emailInputLayout.error = null }
        binding.passwordEditText.doOnTextChanged { _, _, _, _ -> binding.passwordInputLayout.error = null }
    }

    private fun validateForm(email: String, pass: String): Boolean {
        var isValid = true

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
        }

        return isValid
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.authState.collect { state ->
                when (state) {
                    is AuthState.Loading -> {
                        binding.progressBar.visibility = View.VISIBLE
                        binding.btnLogin.isEnabled = false
                        // Application response to user action
                        Toast.makeText(this@LoginActivity, getString(R.string.msg_processing), Toast.LENGTH_SHORT).show()
                    }
                    is AuthState.Authenticated -> {
                        binding.progressBar.visibility = View.GONE
                        val intent = Intent(this@LoginActivity, MainActivity::class.java).apply {
                            putExtra("USER_PROFILE", state.userProfile)
                        }
                        startActivity(intent)
                        finish()
                    }
                    is AuthState.Unauthenticated -> {
                        binding.progressBar.visibility = View.GONE
                        binding.btnLogin.isEnabled = true
                    }
                    is AuthState.Error -> {
                        binding.progressBar.visibility = View.GONE
                        binding.btnLogin.isEnabled = true
                        Toast.makeText(this@LoginActivity, state.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}
