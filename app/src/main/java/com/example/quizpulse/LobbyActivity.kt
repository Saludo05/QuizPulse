package com.example.quizpulse

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.AlphaAnimation
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.quizpulse.data.models.LiveSession
import com.example.quizpulse.data.models.ParticipantData
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.data.models.UserProfile
import com.example.quizpulse.databinding.ActivityLobbyBinding
import com.example.quizpulse.viewmodels.LobbyViewModel
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.launch

class LobbyActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLobbyBinding
    private val viewModel: LobbyViewModel by viewModels()
    private val rtdb = FirebaseDatabase.getInstance()
    private lateinit var playerAdapter: PlayerAdapter
    private val players = mutableListOf<Player>()
    private var userProfile: UserProfile? = null
    private var currentQuiz: Quiz? = null
    private var isMyReady = false
    private var totalStudentsCount = 0
    private var hasLaunchedGame = false
    private var lastMatchTop3Listener: ValueEventListener? = null
    private var currentRoomPin: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLobbyBinding.inflate(layoutInflater)
        setContentView(binding.root)

        userProfile = intent.getParcelableExtra("USER_PROFILE")

        val fadeIn = AlphaAnimation(0f, 1f).apply { duration = 500 }
        binding.root.startAnimation(fadeIn)

        setupUI()
        observeViewModel()

        val isHost = intent.getBooleanExtra("IS_HOST", false) || userProfile?.role == "teacher"
        val roomPin = intent.getStringExtra("ROOM_PIN") ?: ""
        currentRoomPin = roomPin
        currentQuiz = intent.getParcelableExtra("QUIZ_OBJ")

        if (isHost && currentQuiz != null) {
            binding.btnStartGame.visibility = View.VISIBLE
            binding.btnReady.visibility = View.GONE
            binding.tvWaitingMessage.text = "Waiting for students to enter PIN..."
            viewModel.createSession(currentQuiz!!, userProfile?.displayName ?: "Teacher", userProfile?.uid ?: "")
        } else if (roomPin.isNotEmpty()) {
            binding.btnStartGame.visibility = View.GONE
            binding.btnReady.visibility = View.VISIBLE
            viewModel.loadSessionByPin(roomPin)
            attachTop3Listener(roomPin)
        }
    }

    private fun attachTop3Listener(pin: String) {
        if (pin.isBlank()) return
        lastMatchTop3Listener?.let { rtdb.getReference("rooms").child(pin).child("last_match_top3").removeEventListener(it) }

        val top3Ref = rtdb.getReference("rooms").child(pin).child("last_match_top3")
        lastMatchTop3Listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!snapshot.exists()) return

                val top3List = mutableListOf<ParticipantData>()
                for (child in snapshot.children) {
                    val p = child.getValue(ParticipantData::class.java) ?: continue
                    top3List.add(p)
                }

                val sortedTop3 = top3List.sortedByDescending { it.score }.take(3)
                Log.d("LobbyTop3", "last_match_top3 updated: ${sortedTop3.size} players")

                if (sortedTop3.isNotEmpty() && totalStudentsCount == 0) {
                    players.clear()
                    sortedTop3.forEachIndexed { idx, p ->
                        val rankLabel = when (idx) {
                            0 -> "1st Place (Gold)"
                            1 -> "2nd Place (Silver)"
                            else -> "3rd Place (Bronze)"
                        }
                        players.add(Player(name = p.displayName, status = "$rankLabel - ${p.score} pts", isConnected = p.connected))
                    }
                    playerAdapter.notifyDataSetChanged()
                    binding.tvLobbyStatus.text = "LAST MATCH TOP 3"
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        top3Ref.addValueEventListener(lastMatchTop3Listener!!)
    }

    private fun setupUI() {
        playerAdapter = PlayerAdapter(players)
        binding.rvPlayers.layoutManager = LinearLayoutManager(this)
        binding.rvPlayers.adapter = playerAdapter

        binding.btnBack.setOnClickListener { finish() }
        binding.btnLeaveLobby.setOnClickListener { finish() }
        
        binding.btnStartGame.setOnClickListener {
            val session = viewModel.session.value
            val isTeacherHost = intent.getBooleanExtra("IS_HOST", false) || userProfile?.role == "teacher" || (userProfile?.uid != null && userProfile?.uid == session?.hostTeacherId)
            
            if (isTeacherHost) {
                val hostUid = session?.hostTeacherId ?: userProfile?.uid ?: ""
                Log.d("ReadyCheck", "ReadyCheck: excluding host uid=$hostUid")

                val participants = session?.participants ?: emptyMap()
                val studentParticipants = participants.entries.filter { (uid, data) ->
                    val isHost = (uid == hostUid) || data.displayName.contains("(Host)", ignoreCase = true)
                    !isHost
                }

                if (studentParticipants.isEmpty()) {
                    Toast.makeText(this, "Waiting for at least 1 student player to join!", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }

                val notReadyStudents = studentParticipants.filter { !it.value.ready }
                val notReadyNames = notReadyStudents.map { it.value.displayName }

                if (notReadyStudents.isNotEmpty()) {
                    Log.w("ReadyCheck", "startGame blocked: ${notReadyStudents.size} not ready -> $notReadyNames")
                    showNotAllReadyDialog(notReadyNames, notReadyStudents.size)
                } else {
                    Log.d("ReadyCheck", "startGame: all students ready -> starting session")
                    Toast.makeText(this, "Starting Live Match...", Toast.LENGTH_SHORT).show()
                    viewModel.startSession(force = false) { success, message ->
                        if (!success) {
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }

        binding.btnReady.setOnClickListener {
            isMyReady = !isMyReady
            val myUid = userProfile?.uid ?: ""
            if (myUid.isNotEmpty()) {
                Log.d("StudentReady", "StudentReady: Student $myUid toggled ready=$isMyReady")
                viewModel.updateReadyStatus(myUid, isMyReady)
            }
            updateReadyButtonUI(isMyReady)
        }
    }

    private fun showNotAllReadyDialog(notReadyNames: List<String>, count: Int) {
        val namesText = notReadyNames.joinToString("\n")
        AlertDialog.Builder(this)
            .setTitle("Not all students are ready")
            .setMessage("These students have not marked ready:\n$namesText")
            .setPositiveButton("Start Anyway") { _, _ ->
                Log.d("ReadyCheck", "startGame forced by host: $count not ready")
                Toast.makeText(this, "Starting Live Match (Forced)...", Toast.LENGTH_SHORT).show()
                viewModel.startSession(force = true) { success, message ->
                    if (!success) {
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Wait", null)
            .show()
    }

    private fun updateReadyButtonUI(ready: Boolean) {
        if (ready) {
            binding.btnReady.text = "CANCEL READY"
            binding.btnReady.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF5252"))
        } else {
            binding.btnReady.text = "I'M READY!"
            binding.btnReady.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#00E676"))
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.session.collect { session ->
                session?.let {
                    if (currentRoomPin.isEmpty() && it.pin.isNotEmpty()) {
                        currentRoomPin = it.pin
                        attachTop3Listener(it.pin)
                    }
                    updateUI(it)
                }
            }
        }
        lifecycleScope.launch {
            viewModel.quiz.collect { quiz ->
                quiz?.let { 
                    currentQuiz = it
                    binding.tvTopicInfo.text = "Topic: ${it.title}"
                }
            }
        }
    }

    private fun updateUI(session: LiveSession) {
        binding.tvRoomPinHeader.text = "Room: #${session.pin}"
        binding.tvHostInfo.text = "Host: ${if (session.hostTeacherId == userProfile?.uid) "You" else "Teacher"}"
        
        var studentsReadyCount = 0
        val activeStudentPlayers = mutableListOf<Player>()

        session.participants.forEach { (uid, data) ->
            val isHostPlayer = uid == session.hostTeacherId || data.displayName.contains("(Host)")
            
            if (!isHostPlayer) {
                if (data.ready) studentsReadyCount++

                val statusText = if (data.ready) "Ready" else "Not Ready"
                activeStudentPlayers.add(Player(name = data.displayName, status = statusText, isConnected = data.connected))

                if (uid == userProfile?.uid) {
                    isMyReady = data.ready
                    updateReadyButtonUI(isMyReady)
                }
            }
        }

        totalStudentsCount = activeStudentPlayers.size

        if (totalStudentsCount > 0) {
            players.clear()
            players.addAll(activeStudentPlayers)
            playerAdapter.notifyDataSetChanged()
            binding.tvLobbyStatus.text = "STUDENTS IN LOBBY ( $totalStudentsCount )"
        }

        val isTeacherHost = intent.getBooleanExtra("IS_HOST", false) || userProfile?.role == "teacher" || (userProfile?.uid != null && userProfile?.uid == session.hostTeacherId)
        
        if (isTeacherHost) {
            binding.btnStartGame.visibility = View.VISIBLE
            binding.btnReady.visibility = View.GONE

            if (totalStudentsCount < 1) {
                binding.btnStartGame.isEnabled = false
                binding.tvWaitingMessage.text = "Waiting for students to join PIN #${session.pin}..."
            } else if (studentsReadyCount < totalStudentsCount) {
                binding.btnStartGame.isEnabled = true
                binding.tvWaitingMessage.text = "Waiting for students to tap READY ($studentsReadyCount/$totalStudentsCount Ready)..."
            } else {
                binding.btnStartGame.isEnabled = true
                binding.tvWaitingMessage.text = "Students ready! Tap 'START GAME' to begin match."
            }
        } else {
            binding.btnStartGame.visibility = View.GONE
            binding.btnReady.visibility = View.VISIBLE
            binding.tvWaitingMessage.text = if (isMyReady) "You are READY! Waiting for host to start match..." else "Tap 'I'M READY!' when prepared to play."
        }

        if ((session.status == "Active" || session.status == "playing") && !hasLaunchedGame) {
            hasLaunchedGame = true
            val targetActivity = if (isTeacherHost) HostGameActivity::class.java else PlayerGameActivity::class.java
            val intent = Intent(this, targetActivity).apply {
                putExtra("SESSION_ID", session.id)
                putExtra("ROOM_PIN", session.pin)
                putExtra("pin", session.pin)
                putExtra("USER_PROFILE", userProfile)
            }
            startActivity(intent)
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        lastMatchTop3Listener?.let {
            if (currentRoomPin.isNotEmpty()) {
                rtdb.getReference("rooms").child(currentRoomPin).child("last_match_top3").removeEventListener(it)
            }
        }
    }
}
