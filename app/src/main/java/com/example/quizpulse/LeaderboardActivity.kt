package com.example.quizpulse

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.quizpulse.databinding.ActivityLeaderboardBinding
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class LeaderboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLeaderboardBinding
    private var mainLeaderboardListener: ValueEventListener? = null

    // Simple data class for the leaderboard
    data class LeaderboardEntry(val name: String, val score: Int)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLeaderboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnContinue.setOnClickListener {
            finish() // Goes back to Main Menu
        }

        // Fetch live scores from main_leaderboard node in Realtime Database
        fetchScoresFromDatabase()
    }

    private fun setupPodiumAndList(players: List<LeaderboardEntry>) {
        // 1. Sort the list descending by score
        val sortedPlayers = players.sortedByDescending { it.score }

        // 2. Bind Top 3 to the Podium
        if (sortedPlayers.isNotEmpty()) {
            binding.tvName1.text = sortedPlayers[0].name
            binding.tvScore1.text = String.format("%,d", sortedPlayers[0].score)
            binding.layoutFirst.visibility = View.VISIBLE
        } else {
            binding.layoutFirst.visibility = View.INVISIBLE
        }

        if (sortedPlayers.size > 1) {
            binding.tvName2.text = sortedPlayers[1].name
            binding.tvScore2.text = String.format("%,d", sortedPlayers[1].score)
            binding.layoutSecond.visibility = View.VISIBLE
        } else {
            binding.layoutSecond.visibility = View.INVISIBLE
        }

        if (sortedPlayers.size > 2) {
            binding.tvName3.text = sortedPlayers[2].name
            binding.tvScore3.text = String.format("%,d", sortedPlayers[2].score)
            binding.layoutThird.visibility = View.VISIBLE
        } else {
            binding.layoutThird.visibility = View.INVISIBLE
        }

        // 3. Bind the rest to the RecyclerView
        val restOfPlayers = if (sortedPlayers.size > 3) sortedPlayers.subList(3, sortedPlayers.size) else emptyList()
        binding.rvLeaderboard.layoutManager = LinearLayoutManager(this)
        binding.rvLeaderboard.adapter = LeaderboardAdapter(restOfPlayers)
    }

    private fun fetchScoresFromDatabase() {
        val mainLeaderboardRef = FirebaseDatabase.getInstance().getReference("main_leaderboard")
        mainLeaderboardListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val entries = mutableListOf<LeaderboardEntry>()

                for (child in snapshot.children) {
                    val name = child.child("displayName").getValue(String::class.java)
                        ?: child.key ?: continue
                    if (name.contains("(Host)", ignoreCase = true)) continue

                    val totalPoints = child.child("totalPoints").getValue(Int::class.java) ?: 0
                    if (totalPoints > 0) {
                        entries.add(LeaderboardEntry(name, totalPoints))
                    }
                }

                entries.sortByDescending { it.score }
                Log.d("LeaderboardActivity", "LeaderboardActivity: Loaded ${entries.size} players from main_leaderboard")

                if (entries.isNotEmpty()) {
                    setupPodiumAndList(entries)
                } else {
                    // Fallback mock data if database is empty
                    val mockList = listOf(
                        LeaderboardEntry("Zappy", 12550),
                        LeaderboardEntry("Momo", 12500),
                        LeaderboardEntry("Tilo", 12400),
                        LeaderboardEntry("Kiro", 11800),
                        LeaderboardEntry("Bibi", 11200),
                        LeaderboardEntry("Pico", 10500)
                    )
                    setupPodiumAndList(mockList)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w("LeaderboardActivity", "Cancelled: ${error.message}")
            }
        }
        mainLeaderboardRef.addValueEventListener(mainLeaderboardListener!!)
    }

    // RecyclerView Adapter
    inner class LeaderboardAdapter(private val players: List<LeaderboardEntry>) : RecyclerView.Adapter<LeaderboardAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvRank: TextView = view.findViewById(R.id.tvRank)
            val tvName: TextView = view.findViewById(R.id.tvName)
            val tvScore: TextView = view.findViewById(R.id.tvScore)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_leaderboard_row, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val player = players[position]
            holder.tvRank.text = (position + 4).toString() // Starts at rank 4
            holder.tvName.text = player.name
            holder.tvScore.text = String.format("%,d", player.score)
        }

        override fun getItemCount() = players.size
    }

    override fun onDestroy() {
        super.onDestroy()
        mainLeaderboardListener?.let {
            FirebaseDatabase.getInstance().getReference("main_leaderboard").removeEventListener(it)
        }
    }
}
