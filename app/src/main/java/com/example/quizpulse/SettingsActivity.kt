package com.example.quizpulse

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.quizpulse.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var preferenceManager: PreferenceManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        preferenceManager = PreferenceManager(this)

        setupToolbar()
        loadSettings()

        binding.btnSaveSettings.setOnClickListener {
            saveSettings()
        }
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }
    }

    private fun loadSettings() {
        when (preferenceManager.numQuestions) {
            5 -> binding.toggleGroupQuestions.check(R.id.btn5)
            10 -> binding.toggleGroupQuestions.check(R.id.btn10)
            15 -> binding.toggleGroupQuestions.check(R.id.btn15)
        }

        when (preferenceManager.timerSeconds) {
            10 -> binding.toggleGroupTimer.check(R.id.btn10s)
            15 -> binding.toggleGroupTimer.check(R.id.btn15s)
            20 -> binding.toggleGroupTimer.check(R.id.btn20s)
        }
    }

    private fun saveSettings() {
        // Number of questions
        val numQuestions = when (binding.toggleGroupQuestions.checkedButtonId) {
            R.id.btn5 -> 5
            R.id.btn10 -> 10
            R.id.btn15 -> 15
            else -> 10
        }
        preferenceManager.numQuestions = numQuestions

        // Timer seconds
        val timerSeconds = when (binding.toggleGroupTimer.checkedButtonId) {
            R.id.btn10s -> 10
            R.id.btn15s -> 15
            R.id.btn20s -> 20
            else -> 15
        }
        preferenceManager.timerSeconds = timerSeconds

        Toast.makeText(this, getString(R.string.msg_settings_saved), Toast.LENGTH_SHORT).show()
        finish()
    }
}
