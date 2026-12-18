package com.jarvisai.assistant.domain.termux

/**
 * Orders gateway models for a task: models whose id matches task keywords come
 * first, everything else follows as automatic fallback candidates.
 */
data class TermuxModelRoute(
    val task: TermuxTask,
    val orderedModels: List<String>
) {
    val primaryModel: String? get() = orderedModels.firstOrNull()
}

private data class ModelScore(val score: Int, val index: Int, val model: String)

object TermuxModelRouter {

    private val taskKeywords: Map<TermuxTask, List<String>> = mapOf(
        TermuxTask.REASONING to listOf("reasoning", "think", "analy", "why"),
        TermuxTask.CODING to listOf("code", "function", "bug", "program"),
        TermuxTask.TRANSLATION to listOf("translat"),
        TermuxTask.SUMMARIZATION to listOf("summar"),
        TermuxTask.VISION to listOf("vision", "image", "describe")
    )

    fun route(task: TermuxTask, availableModels: List<String>): TermuxModelRoute {
        val models = availableModels.distinct()
        val keywords = taskKeywords[task].orEmpty()
        val scored = models.mapIndexed { index, model ->
            ModelScore(
                score = keywords.count { it in model.lowercase() },
                index = index,
                model = model
            )
        }
        val ordered = scored
            .sortedWith(compareByDescending<ModelScore> { it.score }.thenBy { it.index })
            .map { it.model }
        return TermuxModelRoute(task = task, orderedModels = ordered)
    }

    fun select(task: TermuxTask, availableModels: List<String>): String? =
        route(task, availableModels).orderedModels.firstOrNull()
}
