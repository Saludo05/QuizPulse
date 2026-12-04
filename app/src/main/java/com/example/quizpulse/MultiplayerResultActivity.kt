package com.example.quizpulse

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityMultiplayerResultBinding
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class MultiplayerResultActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMultiplayerResultBinding
    private val rtdb = FirebaseDatabase.getInstance()
    private lateinit var sessionId: String
    private var roomPin: String = ""
    private var userProfile: UserProfile? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMultiplayerResultBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionId = intent.getStringExtra("SESSION_ID") ?: ""
        roomPin = intent.getStringExtra("ROOM_PIN") ?: intent.getStringExtra("pin") ?: ""
        userProfile = intent.getParcelableExtra("USER_PROFILE")

        binding.rvResultsList.layoutManager = LinearLayoutManager(this)

        observeFinalRankings()
        setupListeners()
    }

    private fun setupListeners() {
        binding.btnBackToHome.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra("USER_PROFILE", userProfile)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
            finish()
        }
    }

    private fun observeFinalRankings() {
        val targetPath = if (roomPin.isNotBlank()) "rooms/$roomPin" else "liveSessions/$sessionId"
        rtdb.getReference(targetPath)
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val session = snapshot.getValue(LiveSession::class.java)
                    val playersList = mutableListOf<Player>()
                    val totalQuestions = session?.questions?.size?.coerceAtLeast(1) 
                        ?: snapshot.child("questions").childrenCount.toInt().coerceAtLeast(1)

                    if (session != null && session.participants.isNotEmpty()) {
                        session.participants.forEach { (uid, data) ->
                            if (uid != session.hostTeacherId && !data.displayName.contains("(Host)", ignoreCase = true)) {
                                playersList.add(Player(
                                    name = data.displayName.ifBlank { "Player" },
                                    score = data.score,
                                    totalCorrect = data.totalCorrect
                                ))
                            }
                        }
                    } else {
                        val playersSnap = snapshot.child("players")
                        for (pChild in playersSnap.children) {
                            val rawName = pChild.child("displayName").getValue(String::class.java) ?: pChild.key ?: "Player"
                            if (rawName.contains("(Host)", ignoreCase = true)) continue
                            val name = rawName.ifBlank { "Player" }
                            val score = pChild.child("score").getValue(Int::class.java) ?: 0
                            val correct = pChild.child("totalCorrect").getValue(Int::class.java) ?: 0
                            playersList.add(Player(name = name, score = score, totalCorrect = correct))
                        }
                    }

                    // Sort descending by score, then by correct answers
                    playersList.sortWith(compareByDescending<Player> { it.score }.thenByDescending { it.totalCorrect })

                    updatePodiumView(playersList, totalQuestions)
                    updateListForRank4AndBelow(playersList, totalQuestions)

                    // Save score locally
                    val me = playersList.find { it.name == userProfile?.displayName }
                    if (me != null) {
                        saveScoreLocally(me.score)
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    Log.e("ResultActivity", "Cancelled: ${error.message}")
                }
            })
    }

    private fun updatePodiumView(players: List<Player>, totalQuestions: Int) {
        val sortedPlayers = players.sortedWith(compareByDescending<Player> { it.score }.thenByDescending { it.totalCorrect })

        // 1st Place (Center / Gold)
        if (sortedPlayers.isNotEmpty()) {
            val p1 = sortedPlayers[0]
            binding.tvName1.text = p1.name
            binding.tvScore1.text = "${p1.totalCorrect}/$totalQuestions (${p1.score} pts)"
            binding.firstPlaceContainer.visibility = View.VISIBLE
        } else {
            binding.firstPlaceContainer.visibility = View.INVISIBLE
        }

        // 2nd Place (Left / Silver)
        if (sortedPlayers.size > 1) {
            val p2 = sortedPlayers[1]
            binding.tvName2.text = p2.name
            binding.tvScore2.text = "${p2.totalCorrect}/$totalQuestions (${p2.score} pts)"
            binding.secondPlaceContainer.visibility = View.VISIBLE
        } else {
            binding.secondPlaceContainer.visibility = View.INVISIBLE
        }

        // 3rd Place (Right / Bronze)
        if (sortedPlayers.size > 2) {
            val p3 = sortedPlayers[2]
            binding.tvName3.text = p3.name
            binding.tvScore3.text = "${p3.totalCorrect}/$totalQuestions (${p3.score} pts)"
            binding.thirdPlaceContainer.visibility = View.VISIBLE
        } else {
            binding.thirdPlaceContainer.visibility = View.INVISIBLE
        }
    }

    private fun updateListForRank4AndBelow(players: List<Player>, totalQuestions: Int) {
        val rank4AndBelow = if (players.size > 3) players.subList(3, players.size) else emptyList()
        binding.rvResultsList.adapter = ResultsAdapter(rank4AndBelow, totalQuestions, startIndex = 4)
        binding.rvResultsList.visibility = if (rank4AndBelow.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun saveScoreLocally(score: Int) {
        val manager = LeaderboardManager(this)
        manager.addEntry(userProfile?.displayName ?: "Player", score)
    }

    // Inner Adapter for Ranks 4 and Below
    private class ResultsAdapter(
        private val items: List<Player>,
        private val totalQuestions: Int,
        private val startIndex: Int
    ) : RecyclerView.Adapter<ResultsAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvRank: TextView = view.findViewById(R.id.tvRank)
            val tvName: TextView = view.findViewById(R.id.tvName)
            val tvScore: TextView = view.findViewById(R.id.tvScore)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_leaderboard_row, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val player = items[position]
            val rankNum = startIndex + position
            holder.tvRank.text = rankNum.toString()
            holder.tvName.text = player.name
            holder.tvScore.text = "${player.totalCorrect}/$totalQuestions (${player.score} pts)"
        }

        override fun getItemCount(): Int = items.size
    }
}
