package com.example.quizpulse

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.quizpulse.databinding.ItemLeaderboardBinding

class LeaderboardAdapter(private val entries: List<LeaderboardEntry>) :
    RecyclerView.Adapter<LeaderboardAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemLeaderboardBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemLeaderboardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = entries[position]
        val binding = holder.binding

        val rankText = when (position) {
            0 -> "🥇"
            1 -> "🥈"
            2 -> "🥉"
            else -> (position + 1).toString()
        }
        binding.tvRank.text = rankText

        val rankColor = when (position) {
            0 -> R.color.gold
            1 -> R.color.silver
            2 -> R.color.bronze
            else -> R.color.bg_lighter
        }
        binding.tvRank.backgroundTintList = ContextCompat.getColorStateList(holder.itemView.context, rankColor)

        binding.tvName.text = entry.name
        binding.tvScore.text = entry.score.toString()
        binding.tvDate.text = entry.date
        
        // Ensure name is Cyan (not black) as requested
        binding.tvName.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.secondary_cyan))
        binding.tvScore.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.white))

        val slideIn = AnimationUtils.loadAnimation(holder.itemView.context, R.anim.slide_in_bottom)
        holder.itemView.startAnimation(slideIn)
    }

    override fun getItemCount(): Int = entries.size
}
