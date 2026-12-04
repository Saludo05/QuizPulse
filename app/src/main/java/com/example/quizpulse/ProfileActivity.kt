package com.example.quizpulse

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.quizpulse.databinding.ActivityProfileBinding
import com.example.quizpulse.repository.AuthRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private lateinit var preferenceManager: PreferenceManager
    private val authRepository = AuthRepository()
    private var roomsStatsListener: ValueEventListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        preferenceManager = PreferenceManager(this)

        setupToolbar()
        loadProfile()

        binding.btnSaveName.setOnClickListener { savePlayerName() }
        binding.avatarImage.setOnClickListener { showAvatarPicker() }
        
        binding.btnLogout.setOnClickListener {
            authRepository.logout()
            startActivity(Intent(this, LoginActivity::class.java))
            finishAffinity()
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        loadProfile() // refresh stats from RTDB
    }

    private fun loadProfile() {
        val name = preferenceManager.playerName
        binding.editPlayerName.setText(name)
        binding.tvProfileName.text = name
        binding.avatarImage.setImageResource(preferenceManager.avatarResId)

        // Initial values from preferences
        var bestScore = preferenceManager.bestScore
        var totalGames = preferenceManager.totalGames
        var totalCorrect = preferenceManager.totalCorrect
        var totalAttempted = preferenceManager.totalAttempted

        updateUIStats(bestScore, totalGames, totalCorrect, totalAttempted)

        // Query Live RTDB Performance for Accurate Stats
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid ?: ""
        val roomsRef = FirebaseDatabase.getInstance().getReference("rooms")

        roomsStatsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                var rtdbMaxScore = 0
                var rtdbTotalGames = 0
                var rtdbTotalCorrect = 0
                var rtdbTotalAttempted = 0

                for (roomChild in snapshot.children) {
                    val status = roomChild.child("status").getValue(String::class.java) ?: ""
                    if (status.equals("ended", ignoreCase = true) || status.equals("Ended", ignoreCase = true)) {
                        val playersSnap = roomChild.child("players")
                        for (pChild in playersSnap.children) {
                            val pName = pChild.child("displayName").getValue(String::class.java) ?: pChild.key ?: ""
                            val pUid = pChild.key ?: ""

                            if (pName == name || pUid == currentUid || (pName.isNotBlank() && name.equals(pName, ignoreCase = true))) {
                                rtdbTotalGames++
                                val score = pChild.child("score").getValue(Int::class.java) ?: 0
                                val correct = pChild.child("totalCorrect").getValue(Int::class.java) ?: 0
                                val qCount = roomChild.child("questions").childrenCount.toInt().coerceAtLeast(1)

                                if (score > rtdbMaxScore) rtdbMaxScore = score
                                rtdbTotalCorrect += correct
                                rtdbTotalAttempted += qCount
                            }
                        }
                    }
                }

                if (rtdbTotalGames > 0) {
                    bestScore = maxOf(bestScore, rtdbMaxScore)
                    totalGames = maxOf(totalGames, rtdbTotalGames)
                    totalCorrect = maxOf(totalCorrect, rtdbTotalCorrect)
                    totalAttempted = maxOf(totalAttempted, rtdbTotalAttempted)

                    preferenceManager.bestScore = bestScore
                    preferenceManager.totalGames = totalGames
                    preferenceManager.totalCorrect = totalCorrect
                    preferenceManager.totalAttempted = totalAttempted

                    updateUIStats(bestScore, totalGames, totalCorrect, totalAttempted)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w("ProfileStats", "Cancelled: ${error.message}")
            }
        }
        roomsRef.addValueEventListener(roomsStatsListener!!)
    }

    private fun updateUIStats(bestScore: Int, totalGames: Int, totalCorrect: Int, totalAttempted: Int) {
        binding.tvBestScore.text = getString(R.string.label_best_score, bestScore)
        binding.tvTotalGames.text = getString(R.string.label_total_games, totalGames)
        binding.tvTotalCorrect.text = getString(R.string.label_total_correct, totalCorrect)

        val accuracy = if (totalAttempted > 0) {
            (totalCorrect * 100.0 / totalAttempted).toInt()
        } else {
            0
        }
        binding.tvAccuracy.text = getString(R.string.label_accuracy, accuracy)

        // Set Rank based on total correct answers
        val rankStr = when {
            totalCorrect > 500 -> getString(R.string.rank_legend)
            totalCorrect > 200 -> getString(R.string.rank_master)
            totalCorrect > 50 -> getString(R.string.rank_pro)
            else -> getString(R.string.rank_noob)
        }
        binding.tvRankTag.text = rankStr
    }

    private fun savePlayerName() {
        val name = binding.editPlayerName.text.toString().trim()
        if (name.isEmpty()) {
            Toast.makeText(this, getString(R.string.msg_name_empty), Toast.LENGTH_SHORT).show()
            return
        }

        preferenceManager.playerName = name
        binding.tvProfileName.text = name
        Toast.makeText(this, getString(R.string.msg_name_saved), Toast.LENGTH_SHORT).show()
    }

    private fun showAvatarPicker() {
        val avatarNames = arrayOf("Default", "Star", "Heart", "Robot")
        val avatarResIds = intArrayOf(
            R.drawable.ic_avatar_default,
            R.drawable.ic_avatar_star,
            R.drawable.ic_avatar_heart,
            R.drawable.ic_avatar_robot
        )

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_choose_avatar))
            .setItems(avatarNames) { _, which ->
                val resId = avatarResIds[which]
                binding.avatarImage.setImageResource(resId)
                preferenceManager.avatarResId = resId
                Toast.makeText(this, getString(R.string.msg_avatar_changed), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.dialog_cancel), null)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        roomsStatsListener?.let {
            FirebaseDatabase.getInstance().getReference("rooms").removeEventListener(it)
        }
    }
}
