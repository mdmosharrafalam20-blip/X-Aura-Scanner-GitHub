package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.MathSolution
import com.example.data.model.SolutionStep
import com.example.util.ImageUtils
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.io.File

class FirestoreScanHistoryRepository(
    private val db: FirebaseFirestore,
    private val filesDir: File,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        filesDir = context.applicationContext.filesDir
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeScans(userId: String): Flow<List<MathSolution>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch; refusing cross-user query." }
        val path = "users/$uid/scans"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("scans")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreMathScan::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveSolution(userId: String, solution: MathSolution): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scans"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }

            val cleanQuestion = solution.extractedQuestion.trim().take(2000)
            val cleanTopic = solution.topic.trim().ifBlank { "Mathematics" }.take(120)
            val cleanAnswer = solution.finalAnswer.trim().take(1000)
            require(cleanQuestion.isNotEmpty()) { "Extracted question must not be blank." }
            require(cleanAnswer.isNotEmpty()) { "Final answer must not be blank." }

            val stepsPayload = solution.steps.take(40).mapIndexed { index, step ->
                mapOf(
                    "stepNumber" to (if (step.stepNumber > 0) step.stepNumber else index + 1).toLong(),
                    "title" to step.title.trim().take(200),
                    "explanation" to step.explanation.trim().take(2000),
                    "expression" to step.expression.trim().take(1000)
                )
            }

            val docRef = db.collection("users")
                .document(uid)
                .collection("scans")
                .document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "extractedQuestion" to cleanQuestion,
                "topic" to cleanTopic,
                "steps" to stepsPayload,
                "finalAnswer" to cleanAnswer,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteScan(
        userId: String,
        documentId: String,
        thumbnailPath: String?
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scans/$documentId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
            require(documentId.isNotBlank()) { "Document ID must not be blank for delete." }

            val docRef = db.collection("users")
                .document(uid)
                .collection("scans")
                .document(documentId)
            docPath = docRef.path
            docRef.delete().await()
            ImageUtils.deleteThumbnailQuietly(thumbnailPath)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAll(userId: String, items: List<MathSolution>): Result<Unit> {
        val collectionPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scans"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }

            val ids = items.mapNotNull { item -> item.documentId.takeIf { it.isNotBlank() } }
            ids.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { docId ->
                    val ref = db.collection("users")
                        .document(uid)
                        .collection("scans")
                        .document(docId)
                    batch.delete(ref)
                }
                batch.commit().await()
            }
            items.forEach { ImageUtils.deleteThumbnailQuietly(it.thumbnailPath) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, collectionPath)
            Result.failure(e)
        }
    }

    private fun FirestoreMathScan.toDomain(): MathSolution {
        val resolvedTimestamp = (createdAt ?: updatedAt ?: Timestamp.now()).toDate().time
        val resolvedThumb = ImageUtils.resolveThumbnailPath(filesDir, id)
        return MathSolution(
            id = id.hashCode().toLong(),
            documentId = id,
            extractedQuestion = extractedQuestion,
            topic = topic,
            steps = steps.mapIndexed { index, step ->
                SolutionStep(
                    stepNumber = step.stepNumber.toInt().takeIf { it > 0 } ?: (index + 1),
                    title = step.title,
                    explanation = step.explanation,
                    expression = step.expression
                )
            },
            finalAnswer = finalAnswer,
            isSamplePreview = false,
            thumbnailPath = resolvedThumb,
            createdAtMillis = resolvedTimestamp
        )
    }
}
