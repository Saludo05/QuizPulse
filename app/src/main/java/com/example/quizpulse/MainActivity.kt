package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityMainBinding
import com.example.quizpulse.viewmodels.StudentJoinViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.launch
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var preferenceManager: PreferenceManager
    private val studentJoinViewModel: StudentJoinViewModel by viewModels()
    private var userProfile: UserProfile? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        userProfile = intent.getParcelableExtra("USER_PROFILE")
        
        preferenceManager = PreferenceManager(this)

        setupConnectionIndicator()
        setupUIByRole()
        setupListeners()
        observeJoinState()

        // Step 4 Diagnostic Test Write to Firebase Realtime Database
        try {
            val testRef = FirebaseDatabase.getInstance().getReference("test")
            testRef.setValue("Hello")
                .addOnSuccessListener { Log.d("FIREBASE_TEST", "Test write successful! Firebase connection active.") }
                .addOnFailureListener { e -> Log.e("FIREBASE_TEST", "Test write failed: Check Console Security Rules!", e) }
        } catch (e: Exception) {
            Log.e("FIREBASE_TEST", "Test write exception", e)
        }
    }

    override fun onResume() {
        super.onResume()
        binding.bottomNav.selectedItemId = R.id.nav_home
    }

    private fun setupConnectionIndicator() {
        val connectedRef = FirebaseDatabase.getInstance().getReference(".info/connected")
        connectedRef.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val connected = snapshot.getValue(Boolean::class.java) ?: false
                if (connected) {
                    Log.d("MainActivity", "Firebase connected: true")
                    binding.connectionIndicator.setBackgroundResource(R.drawable.status_circle_green)
                } else {
                    Log.d("MainActivity", "Firebase connected: false")
                    binding.connectionIndicator.setBackgroundResource(R.drawable.status_circle_red)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("MainActivity", "Connection listener cancelled: ${error.message}")
            }
        })
    }

    private fun setupUIByRole() {
        val isTeacher = userProfile?.role == "teacher"
        if (isTeacher) {
            binding.createRoomButton.visibility = View.VISIBLE
        } else {
            binding.createRoomButton.visibility = View.GONE
        }
    }

    private fun setupListeners() {
        // Bottom Navigation Listener
        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_leaderboard -> {
                    startActivity(Intent(this, LeaderboardActivity::class.java))
                    true
                }
                R.id.nav_profile -> {
                    startActivity(Intent(this, ProfileActivity::class.java))
                    true
                }
                else -> false
            }
        }

        // Join Room
        binding.joinButton.setOnClickListener {
            val pin = binding.pinEditText.text.toString().trim()
            val nickname = binding.nicknameEditText.text.toString().trim()
            val uid = userProfile?.uid?.ifEmpty { null } 
                ?: FirebaseAuth.getInstance().currentUser?.uid 
                ?: nickname.lowercase().replace(" ", "_")

            if (pin.isEmpty() || pin.length != 6) {
                binding.pinEditText.error = getString(R.string.err_invalid_pin)
                Toast.makeText(this, getString(R.string.err_invalid_pin), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            
            if (nickname.isEmpty()) {
                binding.nicknameEditText.error = getString(R.string.err_nickname_empty)
                Toast.makeText(this, getString(R.string.err_nickname_empty), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            Toast.makeText(this, getString(R.string.msg_processing), Toast.LENGTH_SHORT).show()
            studentJoinViewModel.joinRoom(pin, nickname, uid)
        }

        // Create Room
        binding.createRoomButton.setOnClickListener {
            val intent = Intent(this, TeacherRoomActivity::class.java).apply {
                putExtra("USER_PROFILE", userProfile)
            }
            startActivity(intent)
        }
    }

    private fun observeJoinState() {
        lifecycleScope.launch {
            studentJoinViewModel.joinState.collect { result ->
                when (result) {
                    is StudentJoinViewModel.JoinResult.Loading -> {
                        binding.joinButton.isEnabled = false
                    }
                    is StudentJoinViewModel.JoinResult.Success -> {
                        binding.joinButton.isEnabled = true
                        val nickname = binding.nicknameEditText.text.toString().trim()
                        val studentProfile = userProfile?.copy(displayName = if (nickname.isNotEmpty()) nickname else userProfile?.displayName ?: "Student")
                            ?: UserProfile(displayName = if (nickname.isNotEmpty()) nickname else "Student", role = "student")
                        val intent = Intent(this@MainActivity, LobbyActivity::class.java).apply {
                            putExtra("ROOM_PIN", result.pin)
                            putExtra("NICKNAME", nickname)
                            putExtra("IS_HOST", false)
                            putExtra("USER_PROFILE", studentProfile)
                        }
                        startActivity(intent)
                    }
                    is StudentJoinViewModel.JoinResult.Error -> {
                        binding.joinButton.isEnabled = true
                        if (result.message.contains("Room is Full", ignoreCase = true)) {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Room is Full")
                                .setMessage("This lobby has reached the maximum of 5 players.")
                                .setPositiveButton("OK", null)
                                .show()
                        } else {
                            Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
                        }
                    }
                    StudentJoinViewModel.JoinResult.Idle -> {}
                }
            }
        }
    }

    private fun generateRandomPin(): String {
        return (Random.nextInt(900000) + 100000).toString()
    }
}
