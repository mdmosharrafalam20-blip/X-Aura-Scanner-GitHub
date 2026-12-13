package com.example.data.model

data class SolutionStep(
    val stepNumber: Int,
    val title: String,
    val explanation: String,
    val expression: String
)

data class MathSolution(
    val id: Long = 0L,
    val documentId: String = "",
    val extractedQuestion: String,
    val topic: String,
    val steps: List<SolutionStep>,
    val finalAnswer: String,
    val isSamplePreview: Boolean = true,
    val thumbnailPath: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

sealed interface MathSolveResult {
    data class Success(val solution: MathSolution) : MathSolveResult
    data class Error(
        val title: String,
        val message: String,
        val isQualityError: Boolean = true
    ) : MathSolveResult
}
