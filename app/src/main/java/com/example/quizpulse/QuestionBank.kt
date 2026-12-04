package com.example.quizpulse

import android.content.Context
import com.example.quizpulse.data.models.Question
import org.json.JSONObject
import java.io.IOException

object QuestionBank {

    fun loadAndShuffleQuestions(context: Context): List<Question> {
        val jsonString = loadJSONFromAssets(context)
        val jsonObject = JSONObject(jsonString)
        val jsonArray = jsonObject.getJSONArray("questions")

        val allQuestions = mutableListOf<Question>()

        for (i in 0 until jsonArray.length()) {
            val item = jsonArray.getJSONObject(i)
            val category = item.getString("category")
            val questionText = item.getString("question")
            val optionsArray = item.getJSONArray("options")
            val correctIndex = item.getInt("correctIndex")

            val optionsList = mutableListOf<String>()
            for (j in 0 until optionsArray.length()) {
                optionsList.add(optionsArray.getString(j))
            }

            allQuestions.add(
                Question(
                    topic = category,
                    text = questionText,
                    options = optionsList,
                    correctOptionIndex = correctIndex
                )
            )
        }

        // Shuffle question order
        val shuffledQuestions = allQuestions.shuffled()

        // Shuffle options for each question and update correctIndex
        return shuffledQuestions.map { question ->
            val originalCorrect = question.options[question.correctOptionIndex]
            val newOptions = question.options.shuffled()
            val newCorrectIdx = newOptions.indexOf(originalCorrect)
            
            question.copy(
                options = newOptions,
                correctOptionIndex = if (newCorrectIdx != -1) newCorrectIdx else 0
            )
        }
    }

    @JvmStatic
    fun loadQuestionsByCategory(context: Context, category: String): List<Question> {
        val all = loadAndShuffleQuestions(context)
        return if (category == "All") all else all.filter { it.topic == category }
    }

    @JvmStatic
    fun loadQuestionsWithLimit(context: Context, category: String, limit: Int): List<Question> {
        val filtered = loadQuestionsByCategory(context, category)
        return if (filtered.size <= limit) filtered else filtered.shuffled().take(limit)
    }
    private fun loadJSONFromAssets(context: Context): String {
        return try {
            context.assets.open("questions.json").bufferedReader().use { it.readText() }
        } catch (e: IOException) {
            e.printStackTrace()
            // Fallback (should not happen if file exists)
            "{\"questions\":[]}"
        }
    }
}