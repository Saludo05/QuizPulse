package com.example.quizpulse

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.quizpulse.data.models.Quiz
import com.example.quizpulse.databinding.ItemSavedQuizBinding

class QuizAdapter(
    private val quizzes: List<Quiz>,
    private val onHostClick: (Quiz) -> Unit,
    private val onEditClick: (Quiz) -> Unit,
    private val onDeleteClick: (Quiz) -> Unit
) : RecyclerView.Adapter<QuizAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemSavedQuizBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSavedQuizBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val quiz = quizzes[position]
        holder.binding.tvQuizTitle.text = quiz.title
        val qCount = quiz.questions.size
        holder.binding.tvQuizQuestions.text = if (qCount == 1) "1 Question" else "$qCount Questions"
        holder.binding.tvQuizStatus.text = quiz.status.ifEmpty { "Ready" }

        holder.binding.btnHost.setOnClickListener { onHostClick(quiz) }
        holder.binding.btnEditQuiz.setOnClickListener { onEditClick(quiz) }
        holder.binding.btnDeleteQuiz.setOnClickListener { onDeleteClick(quiz) }
    }

    override fun getItemCount(): Int = quizzes.size
}
