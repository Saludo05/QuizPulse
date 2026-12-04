package com.example.quizpulse

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class LeaderboardManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "LeaderboardPrefs"
        private const val KEY_LEADERBOARD = "leaderboard"
        private const val MAX_ENTRIES = 10
    }

    fun addEntry(playerName: String, score: Int) {
        val entries = getEntries().toMutableList()
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val date = sdf.format(Date())

        entries.add(LeaderboardEntry(playerName, score, date))
        entries.sortByDescending { it.score }

        val finalEntries = if (entries.size > MAX_ENTRIES) {
            entries.take(MAX_ENTRIES)
        } else {
            entries
        }

        saveEntries(finalEntries)
    }

    fun getEntries(): List<LeaderboardEntry> {
        val json = prefs.getString(KEY_LEADERBOARD, "[]") ?: "[]"
        val entries = mutableListOf<LeaderboardEntry>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val name = obj.getString("name")
                val score = obj.getInt("score")
                val date = obj.getString("date")
                entries.add(LeaderboardEntry(name, score, date))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return entries
    }

    private fun saveEntries(entries: List<LeaderboardEntry>) {
        val array = JSONArray()
        try {
            for (entry in entries) {
                val obj = JSONObject()
                obj.put("name", entry.name)
                obj.put("score", entry.score)
                obj.put("date", entry.date)
                array.put(obj)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        prefs.edit().putString(KEY_LEADERBOARD, array.toString()).apply()
    }
}
