package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.animation.AnimationUtils
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.quizpulse.data.models.AuthState
import com.example.quizpulse.databinding.ActivitySplashBinding
import com.example.quizpulse.viewmodels.SplashViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.launch

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val viewModel: SplashViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        try {
            FirebaseApp.initializeApp(this)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Animate logo
        val anim = AnimationUtils.loadAnimation(this, R.anim.scale_in)
        binding.logoImage.startAnimation(anim)

        observeViewModel()
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.authState.collect { state ->
                // Small delay to show splash animation
                Handler(Looper.getMainLooper()).postDelayed({
                    when (state) {
                        is AuthState.Authenticated -> {
                            val intent = Intent(this@SplashActivity, MainActivity::class.java).apply {
                                putExtra("USER_PROFILE", state.userProfile)
                            }
                            startActivity(intent)
                            finish()
                        }
                        is AuthState.Unauthenticated -> {
                            startActivity(Intent(this@SplashActivity, LoginActivity::class.java))
                            finish()
                        }
                        is AuthState.Error -> {
                            // On error (e.g. no profile), force login
                            startActivity(Intent(this@SplashActivity, LoginActivity::class.java))
                            finish()
                        }
                        AuthState.Loading -> { /* Wait */ }
                    }
                }, 1500)
            }
        }
    }
}
