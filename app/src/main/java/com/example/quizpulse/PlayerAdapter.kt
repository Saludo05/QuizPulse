package com.example.quizpulse

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.quizpulse.databinding.ItemPlayerBinding

class PlayerAdapter(private val playerList: List<Player>) :
    RecyclerView.Adapter<PlayerAdapter.PlayerViewHolder>() {

    class PlayerViewHolder(val binding: ItemPlayerBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlayerViewHolder {
        val binding = ItemPlayerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PlayerViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PlayerViewHolder, position: Int) {
        val player = playerList[position]
        val binding = holder.binding

        binding.playerName.text = player.name
        
        val isReady = "Ready".equals(player.status, ignoreCase = true) || player.name.contains("(Host)")
        if (isReady) {
            binding.playerStatus.text = if (player.name.contains("(Host)")) "HOST" else "READY"
            binding.playerStatus.setBackgroundResource(R.drawable.status_badge_ready_bg)
            binding.playerStatus.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.secondary_cyan))
        } else {
            binding.playerStatus.text = "NOT READY"
            binding.playerStatus.setBackgroundResource(R.drawable.status_badge_not_ready_bg)
            binding.playerStatus.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.text_gray))
        }

        holder.itemView.alpha = if (player.isConnected) 1.0f else 0.5f
    }

    override fun getItemCount(): Int = playerList.size
}
