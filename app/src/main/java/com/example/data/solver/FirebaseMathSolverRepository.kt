package com.example.data.solver

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.MathSolution
import com.example.data.model.MathSolveResult
import com.example.data.model.SolutionStep
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "FirebaseMathSolver"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_AI_IMAGE_DIMENSION = 1280

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class FirebaseMathSolverRepository : MathSolverRepository {

    private val mathSolutionSchema = Schema.obj(
        properties = mapOf(
            "hasMathProblem" to Schema.boolean(
                description = "True if the image contains a readable math equation, expression, or word problem; false if blank, too blurry, or unrelated."
            ),
            "errorReason" to Schema.string(
                description = "Short, helpful user-facing explanation if hasMathProblem is false.",
                nullable = true
            ),
            "extractedQuestion" to Schema.string(
                description = "The exact math equation, expression, or problem statement read from the image using clean Unicode math symbols."
            ),
            "topic" to Schema.string(
                description = "Concise math topic label such as 'Quadratic Algebra', 'Integral Calculus', 'Linear Systems', 'Trigonometry', or 'Arithmetic'."
            ),
            "steps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "stepNumber" to Schema.integer(description = "1-based sequential step number"),
                        "title" to Schema.string(description = "Short action title for this step"),
                        "explanation" to Schema.string(description = "Clear, concise explanation of why and how this step works"),
                        "expression" to Schema.string(description = "Clean mathematical equation or expression resulting from this step")
                    )
                ),
                description = "Ordered step-by-step reasoning from the extracted problem to the final answer."
            ),
            "finalAnswer" to Schema.string(
                description = "Concise final answer (e.g., 'x = 1/2, 3' or '42')."
            )
        ),
        optionalProperties = listOf("errorReason")
    )

    private val sharedSystemInstruction by lazy {
        content {
            text(
                """
                You are an expert mathematics tutor and visual equation solver for X AURA Scanner.
                Inspect the cropped image carefully:
                1. If there is no readable math equation, expression, or word problem (for example, it is blank, severely blurry, cut off, or unrelated), set hasMathProblem to false, provide a clear helpful errorReason, and leave extractedQuestion, topic, steps, and finalAnswer empty.
                2. Otherwise, set hasMathProblem to true, transcribe the problem accurately into extractedQuestion using clean Unicode math symbols (such as x², √, ∫, π, ÷, ×, ≤, ≥, ≠, θ), classify the topic concisely, solve the problem rigorously with clear numbered steps, and provide a concise finalAnswer.
                3. Double-check all arithmetic and algebra before producing finalAnswer.
                """.trimIndent()
            )
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = mathSolutionSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val primaryModel by lazy {
        createModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.MINIMAL)
    }

    override suspend fun solveMathImage(bitmap: Bitmap): MathSolveResult {
        if (bitmap.width < 36 || bitmap.height < 36) {
            return MathSolveResult.Error(
                title = "Crop Area Too Small",
                message = "The selected region is too small to read math symbols clearly. Adjust the crop box around the full equation and retry.",
                isQualityError = true
            )
        }

        val preparedBitmap = withContext(Dispatchers.Default) {
            scaleBitmapForInference(bitmap)
        }

        val prompt = content {
            image(preparedBitmap)
            text("Extract the math question from this image and solve it step by step.")
        }

        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return MathSolveResult.Error(
                    title = "Empty Response",
                    message = "The solver returned an empty response. Please try again.",
                    isQualityError = false
                )
            }

            parseSolutionJson(jsonString)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Math solving timed out after fallback attempt", e)
            MathSolveResult.Error(
                title = "Solver Timed Out",
                message = "Solving took longer than expected. Please check your internet connection and try again.",
                isQualityError = false
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI math solving failed", e)
            MathSolveResult.Error(
                title = "Unable to Solve Question",
                message = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Failed to analyze the math image. Please try again.",
                isQualityError = false
            )
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun parseSolutionJson(jsonString: String): MathSolveResult {
        val json = JSONObject(jsonString)
        val hasMath = json.optBoolean("hasMathProblem", false)
        if (!hasMath) {
            val reason = json.optString("errorReason", "").trim()
            return MathSolveResult.Error(
                title = "No Clear Question Detected",
                message = reason.ifBlank {
                    "No readable math equation or problem was found in the cropped area. Adjust the crop box or retake in clear lighting."
                },
                isQualityError = true
            )
        }

        val extractedQuestion = json.optString("extractedQuestion", "").trim()
        val topic = json.optString("topic", "Mathematics").trim().ifBlank { "Mathematics" }
        val finalAnswer = json.optString("finalAnswer", "").trim()
        val stepsArray = json.optJSONArray("steps")

        val steps = buildList {
            if (stepsArray != null) {
                for (i in 0 until stepsArray.length()) {
                    val obj = stepsArray.optJSONObject(i) ?: continue
                    add(
                        SolutionStep(
                            stepNumber = obj.optInt("stepNumber", i + 1),
                            title = obj.optString("title", "Step ${i + 1}").trim(),
                            explanation = obj.optString("explanation", "").trim(),
                            expression = obj.optString("expression", "").trim()
                        )
                    )
                }
            }
        }

        if (extractedQuestion.isBlank() || finalAnswer.isBlank()) {
            return MathSolveResult.Error(
                title = "Incomplete Solution",
                message = "Could not extract a complete equation or answer from the image. Try adjusting the crop box around the problem.",
                isQualityError = true
            )
        }

        return MathSolveResult.Success(
            MathSolution(
                id = 0L,
                extractedQuestion = extractedQuestion,
                topic = topic,
                steps = steps,
                finalAnswer = finalAnswer,
                isSamplePreview = false,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    private fun scaleBitmapForInference(bitmap: Bitmap): Bitmap {
        val maxDim = max(bitmap.width, bitmap.height)
        if (maxDim <= MAX_AI_IMAGE_DIMENSION) {
            return bitmap
        }
        val scale = MAX_AI_IMAGE_DIMENSION.toFloat() / maxDim.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
