package com.example.quizpulse

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.quizpulse.data.models.Question
import com.example.quizpulse.databinding.ItemPreviewQuestionBinding

class QuestionAdapter(
    private val questions: MutableList<Question>,
    private val onDeleteQuestion: ((Int) -> Unit)? = null
) : RecyclerView.Adapter<QuestionAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemPreviewQuestionBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPreviewQuestionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val q = questions[position]
        holder.binding.tvPreviewQuestion.text = "${position + 1}. ${q.text}"
        
        val opts = q.options
        val optAText = opts.getOrNull(0) ?: ""
        val optBText = opts.getOrNull(1) ?: ""
        val optCText = opts.getOrNull(2) ?: ""
        val optDText = opts.getOrNull(3) ?: ""

        holder.binding.tvOptA.text = "▲ $optAText"
        holder.binding.tvOptB.text = "◆ $optBText"
        holder.binding.tvOptC.text = "● $optCText"
        holder.binding.tvOptD.text = "■ $optDText"

        val (symbol, colorName) = when(q.correctOptionIndex) {
            0 -> Pair("▲ Choice 1 (Red)", optAText)
            1 -> Pair("◆ Choice 2 (Blue)", optBText)
            2 -> Pair("● Choice 3 (Yellow)", optCText)
            3 -> Pair("■ Choice 4 (Pink)", optDText)
            else -> Pair("Key", "N/A")
        }
        
        holder.binding.tvPreviewAnswerKey.text = "✔ Correct Answer: [$symbol] $colorName"

        holder.binding.btnDeleteQuestion.setOnClickListener {
            onDeleteQuestion?.invoke(position)
        }
    }

    override fun getItemCount(): Int = questions.size
}
