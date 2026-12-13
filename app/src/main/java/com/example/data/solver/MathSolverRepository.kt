package com.example.data.solver

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.model.MathSolution
import com.example.data.model.MathSolveResult
import com.example.data.model.SolutionStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

interface MathSolverRepository {
    suspend fun solveMathImage(bitmap: Bitmap): MathSolveResult
}

/**
 * Placeholder repository used when Firebase AI Logic has not been enabled.
 * Performs basic image clarity validation and returns clearly labeled sample
 * step-by-step math solutions without calling external APIs or embedding keys.
 */
class PlaceholderMathSolverRepository : MathSolverRepository {

    override suspend fun solveMathImage(bitmap: Bitmap): MathSolveResult = withContext(Dispatchers.Default) {
        delay(1150L)

        if (bitmap.width < 36 || bitmap.height < 36) {
            return@withContext MathSolveResult.Error(
                title = "Crop Area Too Small",
                message = "The selected region is too small to read math symbols clearly. Adjust the crop box around the full equation and retry.",
                isQualityError = true
            )
        }

        val clarity = measureImageClarity(bitmap)
        if (clarity.stdDev < 7.5 || clarity.edgeEnergy < 2.2) {
            return@withContext MathSolveResult.Error(
                title = "No Clear Question Detected",
                message = "The image appears too blurry, blank, or low-contrast to detect a math question. Retake in good lighting or upload a sharper photo.",
                isQualityError = true
            )
        }

        val sample = SAMPLE_SOLUTIONS[(clarity.signature and 0x7FFFFFFF) % SAMPLE_SOLUTIONS.size]
        MathSolveResult.Success(
            sample.copy(
                id = 0L,
                isSamplePreview = true,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    private data class ClarityMetrics(
        val stdDev: Double,
        val edgeEnergy: Double,
        val signature: Int
    )

    private fun measureImageClarity(bitmap: Bitmap): ClarityMetrics {
        val sampleCols = 32
        val sampleRows = 32
        val stepX = (bitmap.width / sampleCols).coerceAtLeast(1)
        val stepY = (bitmap.height / sampleRows).coerceAtLeast(1)

        val grid = DoubleArray(sampleCols * sampleRows)
        var count = 0
        var sum = 0.0
        var hash = 17

        for (yIdx in 0 until sampleRows) {
            val py = (yIdx * stepY).coerceAtMost(bitmap.height - 1)
            for (xIdx in 0 until sampleCols) {
                val px = (xIdx * stepX).coerceAtMost(bitmap.width - 1)
                val pixel = bitmap.getPixel(px, py)
                val luma = 0.299 * Color.red(pixel) + 0.587 * Color.green(pixel) + 0.114 * Color.blue(pixel)
                grid[count++] = luma
                sum += luma
                if ((xIdx + yIdx) % 5 == 0) {
                    hash = 31 * hash + luma.toInt()
                }
            }
        }

        val mean = sum / count.coerceAtLeast(1)
        var varianceSum = 0.0
        for (i in 0 until count) {
            val diff = grid[i] - mean
            varianceSum += diff * diff
        }
        val stdDev = sqrt(varianceSum / count.coerceAtLeast(1))

        var edgeSum = 0.0
        var edgePairs = 0
        for (r in 0 until sampleRows) {
            for (c in 0 until sampleCols - 1) {
                val idx = r * sampleCols + c
                edgeSum += abs(grid[idx] - grid[idx + 1])
                edgePairs++
            }
        }
        val edgeEnergy = edgeSum / edgePairs.coerceAtLeast(1)
        return ClarityMetrics(
            stdDev = stdDev,
            edgeEnergy = edgeEnergy,
            signature = hash + bitmap.width * 7 + bitmap.height * 13
        )
    }

    companion object {
        private val SAMPLE_SOLUTIONS = listOf(
            MathSolution(
                extractedQuestion = "2x² - 7x + 3 = 0",
                topic = "Sample • Quadratic Algebra",
                steps = listOf(
                    SolutionStep(
                        stepNumber = 1,
                        title = "Identify coefficients",
                        explanation = "Match the equation to standard quadratic form ax² + bx + c = 0.",
                        expression = "a = 2,  b = -7,  c = 3"
                    ),
                    SolutionStep(
                        stepNumber = 2,
                        title = "Factor by splitting the middle term",
                        explanation = "Find two numbers whose product is a·c = 6 and whose sum is b = -7 (-6 and -1).",
                        expression = "2x² - 6x - x + 3 = 0"
                    ),
                    SolutionStep(
                        stepNumber = 3,
                        title = "Group common factors",
                        explanation = "Factor out 2x from the first pair and -1 from the second pair.",
                        expression = "2x(x - 3) - 1(x - 3) = 0  ⇒  (2x - 1)(x - 3) = 0"
                    ),
                    SolutionStep(
                        stepNumber = 4,
                        title = "Solve each factor for x",
                        explanation = "Set each binomial factor equal to zero to isolate x.",
                        expression = "2x - 1 = 0  ⇒  x = 1/2   |   x - 3 = 0  ⇒  x = 3"
                    )
                ),
                finalAnswer = "x = 1/2,  3"
            ),
            MathSolution(
                extractedQuestion = "∫ (3x² + 4x - 5) dx",
                topic = "Sample • Integral Calculus",
                steps = listOf(
                    SolutionStep(
                        stepNumber = 1,
                        title = "Apply linearity of integration",
                        explanation = "Split the integral across each term and pull out constant coefficients.",
                        expression = "3∫x² dx + 4∫x dx - 5∫1 dx"
                    ),
                    SolutionStep(
                        stepNumber = 2,
                        title = "Use the power rule",
                        explanation = "Apply ∫xⁿ dx = xⁿ⁺¹ / (n + 1) to each polynomial term.",
                        expression = "3·(x³ / 3) + 4·(x² / 2) - 5x + C"
                    ),
                    SolutionStep(
                        stepNumber = 3,
                        title = "Simplify coefficients",
                        explanation = "Reduce the fractions and include the constant of integration C.",
                        expression = "x³ + 2x² - 5x + C"
                    )
                ),
                finalAnswer = "x³ + 2x² - 5x + C"
            ),
            MathSolution(
                extractedQuestion = "3x + 2y = 16  and  x - y = 2",
                topic = "Sample • Linear Systems",
                steps = listOf(
                    SolutionStep(
                        stepNumber = 1,
                        title = "Express x in terms of y",
                        explanation = "Rearrange the second equation to isolate x.",
                        expression = "x = y + 2"
                    ),
                    SolutionStep(
                        stepNumber = 2,
                        title = "Substitute into the first equation",
                        explanation = "Replace x with (y + 2) in 3x + 2y = 16 and expand.",
                        expression = "3(y + 2) + 2y = 16  ⇒  5y + 6 = 16"
                    ),
                    SolutionStep(
                        stepNumber = 3,
                        title = "Solve for y and back-substitute",
                        explanation = "Find y = 2, then substitute back into x = y + 2.",
                        expression = "5y = 10  ⇒  y = 2   |   x = 2 + 2 = 4"
                    )
                ),
                finalAnswer = "(x, y) = (4, 2)"
            ),
            MathSolution(
                extractedQuestion = "sin²(θ) + cos²(θ) = 1,  find cos(θ) if sin(θ) = 3/5 (Q1)",
                topic = "Sample • Trigonometry",
                steps = listOf(
                    SolutionStep(
                        stepNumber = 1,
                        title = "Substitute sin(θ) into Pythagorean identity",
                        explanation = "Plug sin(θ) = 3/5 into sin²(θ) + cos²(θ) = 1.",
                        expression = "(3/5)² + cos²(θ) = 1"
                    ),
                    SolutionStep(
                        stepNumber = 2,
                        title = "Isolate cos²(θ)",
                        explanation = "Square 3/5 and subtract from 1.",
                        expression = "cos²(θ) = 1 - 9/25 = 16/25"
                    ),
                    SolutionStep(
                        stepNumber = 3,
                        title = "Take the positive square root",
                        explanation = "Since θ lies in Quadrant I, cos(θ) is positive.",
                        expression = "cos(θ) = √(16/25) = 4/5"
                    )
                ),
                finalAnswer = "cos(θ) = 4/5"
            )
        )
    }
}
