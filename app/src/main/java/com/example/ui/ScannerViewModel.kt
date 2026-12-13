package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.ScanHistoryRepository
import com.example.data.model.MathSolution
import com.example.data.model.MathSolveResult
import com.example.data.solver.MathSolverRepository
import com.example.data.solver.PlaceholderMathSolverRepository
import com.example.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NormalizedCropRect(
    val left: Float = 0.08f,
    val top: Float = 0.24f,
    val right: Float = 0.92f,
    val bottom: Float = 0.76f
)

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

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val historyRepository = ScanHistoryRepository(
        AppDatabase.getInstance(application).scanHistoryDao()
    )
    private val solverRepository: MathSolverRepository = PlaceholderMathSolverRepository()

    private val _screen = MutableStateFlow<ScannerScreen>(ScannerScreen.Home)
    val screen: StateFlow<ScannerScreen> = _screen.asStateFlow()

    val recentHistory: StateFlow<List<MathSolution>> = historyRepository.recentScans.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private var activeSolveJob: Job? = null

    fun openCamera() {
        activeSolveJob?.cancel()
        _screen.value = ScannerScreen.Camera
    }

    fun onPhotoPicked(uri: Uri) {
        viewModelScope.launch {
            val bitmap = ImageUtils.loadBitmapFromUri(getApplication(), uri)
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
                    val thumbPath = ImageUtils.saveThumbnail(getApplication(), croppedBitmap)
                    val toSave = result.solution.copy(thumbnailPath = thumbPath)
                    val insertedId = historyRepository.saveSolution(toSave)
                    _screen.value = ScannerScreen.Result(
                        solution = toSave.copy(id = insertedId),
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
        viewModelScope.launch {
            historyRepository.deleteScan(solution.id, solution.thumbnailPath)
        }
    }

    fun clearAllHistory() {
        val items = recentHistory.value
        if (items.isEmpty()) return
        viewModelScope.launch {
            historyRepository.clearAll(items)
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
