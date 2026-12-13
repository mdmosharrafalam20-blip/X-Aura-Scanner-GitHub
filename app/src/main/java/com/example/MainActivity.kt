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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.remote.FirestoreScanHistoryRepository
import com.example.data.solver.FirebaseMathSolverRepository
import com.example.ui.ScannerScreen
import com.example.ui.ScannerViewModel
import com.example.ui.components.TopHeaderBar
import com.example.ui.screens.AuthScreen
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
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            XAuraTheme {
                XAuraAppRoot()
            }
        }
    }
}

@Composable
fun XAuraAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        key(user.uid) {
            XAuraScannerApp(
                currentUserId = user.uid,
                userEmail = user.email
            )
        }
    }
}

@Composable
fun XAuraScannerApp(
    currentUserId: String,
    userEmail: String?
) {
    val viewModel: ScannerViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ScannerViewModel(
                    historyRepository = FirestoreScanHistoryRepository(
                        db = db,
                        filesDir = app.filesDir
                    ),
                    solverRepository = FirebaseMathSolverRepository(),
                    currentUserId = currentUserId,
                    filesDir = app.filesDir
                )
            }
        }
    )

    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val historyState by viewModel.historyState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onPhotoPicked(context.applicationContext, uri)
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
                    userEmail = userEmail,
                    onNewScanClick = {
                        if (screen is ScannerScreen.Home) {
                            viewModel.openCamera()
                        } else {
                            viewModel.startNewScan()
                        }
                    },
                    onSignOutClick = {
                        signOut(
                            credentialManager = credentialManager,
                            scope = coroutineScope
                        )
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
                            historyState = historyState,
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
