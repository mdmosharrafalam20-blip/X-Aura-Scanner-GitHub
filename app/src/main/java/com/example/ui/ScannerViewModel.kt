package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.MathSolution
import com.example.data.model.MathSolveResult
import com.example.data.remote.FirestoreScanHistoryRepository
import com.example.data.solver.MathSolverRepository
import com.example.util.ImageUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "ScannerVM"

data class NormalizedCropRect(
    val left: Float = 0.08f,
    val top: Float = 0.24f,
    val right: Float = 0.92f,
    val bottom: Float = 0.76f
)

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data class Success(val items: List<MathSolution>) : HistoryUiState
    data class Error(val message: String) : HistoryUiState
}

sealed interface ScannerScreen {
    data object Home : ScannerScreen
    data object Camera : ScannerScreen
    data class Preview(
        val sourceBitmap: Bitmap,
        val cropRect: NormalizedCropRect = NormalizedCropRect()
    ) : ScannerScreen
    data class Processing(
        val previewBitmap: Bitmap,
        val croppedBitmap: Bitmap
    ) : ScannerScreen
    data class SolveError(
        val previewBitmap: Bitmap,
        val croppedBitmap: Bitmap,
        val title: String,
        val message: String
    ) : ScannerScreen
    data class Result(
        val solution: MathSolution,
        val previewBitmap: Bitmap?
    ) : ScannerScreen
}

class ScannerViewModel(
    private val historyRepository: FirestoreScanHistoryRepository,
    private val solverRepository: MathSolverRepository,
    private val currentUserId: String,
    private val filesDir: File
) : ViewModel() {

    private val _screen = MutableStateFlow<ScannerScreen>(ScannerScreen.Home)
    val screen: StateFlow<ScannerScreen> = _screen.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val historyState: StateFlow<HistoryUiState> = historyRepository.observeScans(currentUserId)
        .map<List<MathSolution>, HistoryUiState> { HistoryUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing scan history", rootError)
            emit(HistoryUiState.Error(rootError.localizedMessage ?: "Failed to load scan history."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = HistoryUiState.Loading
        )

    private var activeSolveJob: Job? = null

    fun openCamera() {
        activeSolveJob?.cancel()
        _screen.value = ScannerScreen.Camera
    }

    fun onPhotoPicked(appContext: Context, uri: Uri) {
        viewModelScope.launch {
            val bitmap = ImageUtils.loadBitmapFromUri(appContext, uri)
            if (bitmap != null) {
                _screen.value = ScannerScreen.Preview(sourceBitmap = bitmap)
            } else {
                val fallback = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
                _screen.value = ScannerScreen.SolveError(
                    previewBitmap = fallback,
                    croppedBitmap = fallback,
                    title = "Could Not Open Photo",
                    message = "The selected image could not be loaded. Please choose another photo or scan with the camera."
                )
            }
        }
    }

    fun onCameraCaptured(bitmap: Bitmap) {
        _screen.value = ScannerScreen.Preview(sourceBitmap = bitmap)
    }

    fun updateCropRect(newRect: NormalizedCropRect) {
        val current = _screen.value
        if (current is ScannerScreen.Preview) {
            _screen.value = current.copy(cropRect = newRect)
        }
    }

    fun resetCropRect() {
        updateCropRect(NormalizedCropRect())
    }

    fun rotatePreview90() {
        val current = _screen.value
        if (current is ScannerScreen.Preview) {
            viewModelScope.launch {
                val rotated = withContext(Dispatchers.Default) {
                    ImageUtils.rotateBitmap(current.sourceBitmap, 90f)
                }
                _screen.value = ScannerScreen.Preview(
                    sourceBitmap = rotated,
                    cropRect = NormalizedCropRect()
                )
            }
        }
    }

    fun solveCurrentPreview() {
        val current = _screen.value
        if (current !is ScannerScreen.Preview) return
        viewModelScope.launch {
            val cropped = withContext(Dispatchers.Default) {
                ImageUtils.cropBitmapNormalized(
                    bitmap = current.sourceBitmap,
                    left = current.cropRect.left,
                    top = current.cropRect.top,
                    right = current.cropRect.right,
                    bottom = current.cropRect.bottom
                )
            }
            runSolve(previewBitmap = current.sourceBitmap, croppedBitmap = cropped)
        }
    }

    fun retrySolve() {
        val current = _screen.value
        if (current is ScannerScreen.SolveError) {
            runSolve(previewBitmap = current.previewBitmap, croppedBitmap = current.croppedBitmap)
        }
    }

    fun backToCropFromError() {
        val current = _screen.value
        if (current is ScannerScreen.SolveError) {
            _screen.value = ScannerScreen.Preview(sourceBitmap = current.previewBitmap)
        }
    }

    private fun runSolve(previewBitmap: Bitmap, croppedBitmap: Bitmap) {
        activeSolveJob?.cancel()
        _screen.value = ScannerScreen.Processing(
            previewBitmap = previewBitmap,
            croppedBitmap = croppedBitmap
        )
        activeSolveJob = viewModelScope.launch {
            when (val result = solverRepository.solveMathImage(croppedBitmap)) {
                is MathSolveResult.Success -> {
                    val saveResult = historyRepository.saveSolution(currentUserId, result.solution)
                    val docId = saveResult.getOrNull().orEmpty()
                    val thumbPath = if (docId.isNotBlank()) {
                        ImageUtils.saveThumbnailForScan(filesDir, docId, croppedBitmap)
                    } else {
                        null
                    }
                    if (saveResult.isFailure) {
                        _snackbarMessages.tryEmit(
                            "Solved! Could not sync to cloud history."
                        )
                    }
                    _screen.value = ScannerScreen.Result(
                        solution = result.solution.copy(
                            id = docId.hashCode().toLong(),
                            documentId = docId,
                            thumbnailPath = thumbPath
                        ),
                        previewBitmap = croppedBitmap
                    )
                }
                is MathSolveResult.Error -> {
                    _screen.value = ScannerScreen.SolveError(
                        previewBitmap = previewBitmap,
                        croppedBitmap = croppedBitmap,
                        title = result.title,
                        message = result.message
                    )
                }
            }
        }
    }

    fun openHistoryItem(solution: MathSolution) {
        activeSolveJob?.cancel()
        viewModelScope.launch {
            val thumbBitmap = withContext(Dispatchers.IO) {
                solution.thumbnailPath?.let { path ->
                    runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                }
            }
            _screen.value = ScannerScreen.Result(
                solution = solution,
                previewBitmap = thumbBitmap
            )
        }
    }

    fun deleteHistoryItem(solution: MathSolution) {
        if (solution.documentId.isBlank()) return
        viewModelScope.launch {
            val result = historyRepository.deleteScan(
                userId = currentUserId,
                documentId = solution.documentId,
                thumbnailPath = solution.thumbnailPath
            )
            if (result.isFailure) {
                _snackbarMessages.tryEmit("Failed to delete scan from cloud history.")
            }
        }
    }

    fun clearAllHistory() {
        val items = (historyState.value as? HistoryUiState.Success)?.items.orEmpty()
        if (items.isEmpty()) return
        viewModelScope.launch {
            val result = historyRepository.clearAll(currentUserId, items)
            if (result.isFailure) {
                _snackbarMessages.tryEmit("Failed to clear cloud history.")
            }
        }
    }

    fun startNewScan() {
        activeSolveJob?.cancel()
        _screen.value = ScannerScreen.Home
    }

    fun navigateBack() {
        when (val current = _screen.value) {
            is ScannerScreen.Home -> Unit
            is ScannerScreen.Camera -> _screen.value = ScannerScreen.Home
            is ScannerScreen.Preview -> _screen.value = ScannerScreen.Home
            is ScannerScreen.Processing -> {
                activeSolveJob?.cancel()
                _screen.value = ScannerScreen.Preview(sourceBitmap = current.previewBitmap)
            }
            is ScannerScreen.SolveError -> {
                _screen.value = ScannerScreen.Preview(sourceBitmap = current.previewBitmap)
            }
            is ScannerScreen.Result -> _screen.value = ScannerScreen.Home
        }
    }

    fun formatSolutionForClipboard(solution: MathSolution): String {
        val builder = StringBuilder()
        builder.appendLine("X AURA Scanner")
        builder.appendLine("Question: ${solution.extractedQuestion}")
        builder.appendLine()
        solution.steps.forEach { step ->
            builder.appendLine("Step ${step.stepNumber}: ${step.title}")
            builder.appendLine("  ${step.explanation}")
            if (step.expression.isNotBlank()) {
                builder.appendLine("  ${step.expression}")
            }
        }
        builder.appendLine()
        builder.append("Final Answer: ${solution.finalAnswer}")
        return builder.toString()
    }
}
