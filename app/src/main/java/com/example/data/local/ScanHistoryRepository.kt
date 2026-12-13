package com.example.data.local

import com.example.data.model.MathSolution
import com.example.data.model.SolutionStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ScanHistoryRepository(private val dao: ScanHistoryDao) {

    val recentScans: Flow<List<MathSolution>> = dao.observeRecentScans().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun saveSolution(solution: MathSolution): Long {
        return dao.insertScan(solution.toEntity())
    }

    suspend fun deleteScan(id: Long, thumbnailPath: String?) {
        dao.deleteScanById(id)
        deleteThumbnailQuietly(thumbnailPath)
    }

    suspend fun clearAll(items: List<MathSolution>) {
        dao.clearAllScans()
        items.forEach { deleteThumbnailQuietly(it.thumbnailPath) }
    }

    private fun deleteThumbnailQuietly(path: String?) {
        if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
    }

    private fun MathSolution.toEntity(): ScanHistoryEntity {
        val jsonArray = JSONArray()
        steps.forEach { step ->
            jsonArray.put(
                JSONObject().apply {
                    put("stepNumber", step.stepNumber)
                    put("title", step.title)
                    put("explanation", step.explanation)
                    put("expression", step.expression)
                }
            )
        }
        return ScanHistoryEntity(
            id = id,
            extractedQuestion = extractedQuestion,
            topic = topic,
            stepsJson = jsonArray.toString(),
            finalAnswer = finalAnswer,
            isSamplePreview = isSamplePreview,
            thumbnailPath = thumbnailPath,
            createdAtMillis = createdAtMillis
        )
    }

    private fun ScanHistoryEntity.toDomain(): MathSolution {
        val parsedSteps = buildList {
            runCatching {
                val arr = JSONArray(stepsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        SolutionStep(
                            stepNumber = obj.optInt("stepNumber", i + 1),
                            title = obj.optString("title", "Step ${i + 1}"),
                            explanation = obj.optString("explanation", ""),
                            expression = obj.optString("expression", "")
                        )
                    )
                }
            }
        }
        return MathSolution(
            id = id,
            extractedQuestion = extractedQuestion,
            topic = topic,
            steps = parsedSteps,
            finalAnswer = finalAnswer,
            isSamplePreview = isSamplePreview,
            thumbnailPath = thumbnailPath,
            createdAtMillis = createdAtMillis
        )
    }
}
