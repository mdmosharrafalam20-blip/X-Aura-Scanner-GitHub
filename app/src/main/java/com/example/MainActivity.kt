package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ScannerScreen
import com.example.ui.ScannerViewModel
import com.example.ui.components.TopHeaderBar
import com.example.ui.screens.CameraScanScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImagePreviewScreen
import com.example.ui.screens.ProcessingScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.SolveErrorScreen
import com.example.ui.theme.AuraCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.XAuraTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            XAuraTheme {
                XAuraScannerApp()
            }
        }
    }
}

@Composable
fun XAuraScannerApp(
    viewModel: ScannerViewModel = viewModel()
) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onPhotoPicked(uri)
        }
    }

    val launchGallery = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val showTopHeader = screen !is ScannerScreen.Camera

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (showTopHeader) {
                TopHeaderBar(
                    isOnHome = screen is ScannerScreen.Home,
                    onNewScanClick = {
                        if (screen is ScannerScreen.Home) {
                            viewModel.openCamera()
                        } else {
                            viewModel.startNewScan()
                        }
                    }
                )
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = ObsidianSurfaceElevated,
                    contentColor = TextPrimary,
                    actionColor = AuraCyan
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(
                targetState = screen,
                label = "scanner_screen_transition"
            ) { currentScreen ->
                when (currentScreen) {
                    is ScannerScreen.Home -> {
                        HomeScreen(
                            recentHistory = recentHistory,
                            onScanQuestionClick = { viewModel.openCamera() },
                            onUploadPhotoClick = launchGallery,
                            onHistoryItemClick = { viewModel.openHistoryItem(it) },
                            onDeleteHistoryItem = { viewModel.deleteHistoryItem(it) },
                            onClearHistory = { viewModel.clearAllHistory() }
                        )
                    }

                    is ScannerScreen.Camera -> {
                        CameraScanScreen(
                            onCaptured = { bitmap -> viewModel.onCameraCaptured(bitmap) },
                            onUploadPhotoClick = launchGallery,
                            onClose = { viewModel.startNewScan() }
                        )
                    }

                    is ScannerScreen.Preview -> {
                        ImagePreviewScreen(
                            bitmap = currentScreen.sourceBitmap,
                            cropRect = currentScreen.cropRect,
                            onCropChange = { viewModel.updateCropRect(it) },
                            onRotateClick = { viewModel.rotatePreview90() },
                            onResetCropClick = { viewModel.resetCropRect() },
                            onSolveClick = { viewModel.solveCurrentPreview() },
                            onBack = { viewModel.navigateBack() }
                        )
                    }

                    is ScannerScreen.Processing -> {
                        ProcessingScreen(
                            croppedBitmap = currentScreen.croppedBitmap,
                            onBack = { viewModel.navigateBack() }
                        )
                    }

                    is ScannerScreen.SolveError -> {
                        SolveErrorScreen(
                            croppedBitmap = currentScreen.croppedBitmap,
                            title = currentScreen.title,
                            message = currentScreen.message,
                            onRetryClick = { viewModel.retrySolve() },
                            onAdjustCropClick = { viewModel.backToCropFromError() },
                            onNewScanClick = { viewModel.startNewScan() }
                        )
                    }

                    is ScannerScreen.Result -> {
                        ResultScreen(
                            solution = currentScreen.solution,
                            previewBitmap = currentScreen.previewBitmap,
                            onCopySolutionClick = {
                                val text = viewModel.formatSolutionForClipboard(currentScreen.solution)
                                clipboardManager.setText(AnnotatedString(text))
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.result_copied_snackbar)
                                    )
                                }
                            },
                            onScanAnotherClick = { viewModel.startNewScan() }
                        )
                    }
                }
            }
        }
    }
}
