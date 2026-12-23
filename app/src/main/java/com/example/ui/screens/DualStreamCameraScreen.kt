package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.core.overlay.OverlayAgentHub
import com.example.core.safety.SensitiveAppGuard
import com.example.core.service.AccessibilityBridge
import com.example.ui.components.EmergencyStopButton
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.DemoSafeGreen
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.UncertainAmber
import kotlin.math.max

/**
 * On-demand foreground CameraX screen for Dual-Stream multimodal inspection
 * (live Camera photo + active safe Accessibility screen frame sent together to Gemini).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DualStreamCameraScreen(
    onNavigateBack: () -> Unit,
    onEmergencyStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH

    val agentStatus by OverlayAgentHub.agentStatus.collectAsStateWithLifecycle()
    val latestFinding by OverlayAgentHub.latestFinding.collectAsStateWithLifecycle()
    val latestScreenFrame by AccessibilityBridge.latestVisualFrame.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var useFrontCamera by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var questionDraft by remember { mutableStateOf("") }
    var cameraErrorText by remember { mutableStateOf<String?>(null) }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val previewView = remember { PreviewView(context) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            cameraErrorText = if (isEn) {
                "Camera permission is required for Dual-Stream analysis."
            } else {
                "ক্যামেরা + স্ক্রিন বিশ্লেষণের জন্য ক্যামেরা অনুমতি প্রয়োজন।"
            }
        }
    }

    BackHandler(onBack = onNavigateBack)

    LaunchedEffect(hasCameraPermission, useFrontCamera) {
        if (!hasCameraPermission) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                cameraErrorText = null
            } catch (e: Exception) {
                cameraErrorText = if (isEn) {
                    "Camera preview unavailable: ${e.localizedMessage ?: "error"}"
                } else {
                    "ক্যামেরা চালু করা যায়নি: ${e.localizedMessage ?: "ত্রুটি"}"
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    val screenPkg = latestScreenFrame?.snapshot?.packageName.orEmpty()
    val isScreenShielded = SensitiveAppGuard.isSensitivePackage(screenPkg) ||
        latestScreenFrame?.captureMethod == "BLOCKED_SENSITIVE_APP"
    val hasScreenFrame = latestScreenFrame?.bitmap != null && !isScreenShielded

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = if (isEn) "Dual-Stream (Camera + Screen)" else "ক্যামেরা + স্ক্রিন বিশ্লেষণ",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("dual_camera_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isEn) "Back" else "ফিরে যান"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { useFrontCamera = !useFrontCamera },
                        modifier = Modifier.testTag("dual_camera_switch_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cameraswitch,
                            contentDescription = if (isEn) "Switch camera" else "ক্যামেরা বদলান"
                        )
                    }
                }
            )
        },
        modifier = modifier.testTag("dual_stream_camera_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Stream Attachment Status Badge
            Surface(
                color = when {
                    isScreenShielded -> DemoSafeGreen.copy(alpha = 0.12f)
                    hasScreenFrame -> CobaltPrimary.copy(alpha = 0.08f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    when {
                        isScreenShielded -> DemoSafeGreen
                        hasScreenFrame -> CobaltPrimary
                        else -> MaterialTheme.colorScheme.outline
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isScreenShielded) Icons.Default.Lock else Icons.Default.ScreenshotMonitor,
                        contentDescription = null,
                        tint = when {
                            isScreenShielded -> DemoSafeGreen
                            hasScreenFrame -> CobaltPrimary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isScreenShielded ->
                                    if (isEn) "Screen Shielded (Camera Only)" else "ব্যাংক/সংবেদনশীল স্ক্রিন লুকানো (শুধু ক্যামেরা)"
                                hasScreenFrame ->
                                    if (isEn) "Active Screen Frame Attached" else "সক্রিয় স্ক্রিন ফ্রেম সংযুক্ত আছে"
                                else ->
                                    if (isEn) "No Recent Screen Frame (Camera Only)" else "কোনো সাম্প্রতিক স্ক্রিন ফ্রেম নেই (ক্যামেরা মোড)"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isEn) {
                                "Foreground only — nothing captures silently in the background."
                            } else {
                                "শুধুমাত্র বাটনে চাপলেই ক্যামেরা ও স্ক্রিন একসাথে বিশ্লেষণ হবে।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // CameraX Live Preview Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(310.dp)
            ) {
                if (hasCameraPermission) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(18.dp))
                        )
                        cameraErrorText?.let { err ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = err,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = CobaltPrimary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (isEn) {
                                "Allow Camera Access for Dual-Stream"
                            } else {
                                "ক্যামেরা + স্ক্রিন বিশ্লেষণের জন্য অনুমতি দিন"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (isEn) {
                                "Used only while this screen is open and you tap Capture."
                            } else {
                                "শুধু এই পর্দা খোলা থাকলে এবং আপনি বাটনে চাপলে ছবি নেওয়া হবে।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("dual_camera_grant_perm_btn")
                        ) {
                            Text(if (isEn) "Grant Camera Permission" else "ক্যামেরা অনুমতি দিন")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = questionDraft,
                onValueChange = { questionDraft = it },
                label = {
                    Text(
                        if (isEn) "Optional question (e.g. compare with screen)"
                        else "ঐচ্ছিক প্রশ্ন (যেমন: স্ক্রিনের সাথে মিলিয়ে দেখো)"
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dual_stream_question_input")
            )

            // Primary Capture & Dual-Analyze Action
            Button(
                onClick = {
                    if (!hasCameraPermission || isCapturing) return@Button
                    isCapturing = true
                    imageCapture.takePicture(
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val bmp = imageProxyToUprightBitmap(image, maxDimPx = 1080)
                                image.close()
                                isCapturing = false
                                if (bmp != null) {
                                    CollaborativeInspectionCoordinator.inspectDualStream(
                                        cameraBitmap = bmp,
                                        userQuestion = questionDraft
                                    )
                                } else {
                                    cameraErrorText = if (isEn) "Could not decode camera frame."
                                    else "ক্যামেরার ছবি পড়া যায়নি।"
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                isCapturing = false
                                cameraErrorText = if (isEn) {
                                    "Capture failed: ${exception.localizedMessage ?: "error"}"
                                } else {
                                    "ছবি তুলতে ব্যর্থ: ${exception.localizedMessage ?: "ত্রুটি"}"
                                }
                            }
                        }
                    )
                },
                enabled = hasCameraPermission && !isCapturing && agentStatus != AgentStatus.PROCESSING,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("dual_stream_capture_btn")
            ) {
                if (isCapturing || agentStatus == AgentStatus.PROCESSING) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        isCapturing -> if (isEn) "Capturing..." else "ছবি তোলা হচ্ছে..."
                        agentStatus == AgentStatus.PROCESSING ->
                            if (isEn) "Analyzing Both Streams..." else "বিশ্লেষণ চলছে..."
                        else -> if (isEn) "Capture & Analyze (Screen + Camera)" else "ছবি তুলে একসাথে বিশ্লেষণ করুন"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            // One-Tap Document Reader & Bengali Translator
            OutlinedButton(
                onClick = {
                    if (!hasCameraPermission || isCapturing) return@OutlinedButton
                    isCapturing = true
                    imageCapture.takePicture(
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val bmp = imageProxyToUprightBitmap(image, maxDimPx = 1080)
                                image.close()
                                isCapturing = false
                                if (bmp != null) {
                                    CollaborativeInspectionCoordinator.inspectDualStream(
                                        cameraBitmap = bmp,
                                        userQuestion = "এই ডকুমেন্ট, বিল বা নোটিশের মূল লেখা সহজ বাংলায় অনুবাদ করে ৩-৪ লাইনে পড়ে শোনাও।"
                                    )
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                isCapturing = false
                                cameraErrorText = if (isEn) "Capture failed." else "ছবি তুলতে ব্যর্থ।"
                            }
                        }
                    )
                },
                enabled = hasCameraPermission && !isCapturing && agentStatus != AgentStatus.PROCESSING,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("dual_stream_translate_btn")
            ) {
                Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isEn) "Read & Translate Document in Bangla" else "ডকুমেন্ট / লেখা বাংলায় অনুবাদ করে শোনাও",
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Live Finding Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (latestFinding != null) CobaltPrimary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dual_stream_result_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isEn) "AI Multimodal Result" else "AI বিশ্লেষণ ফলাফল",
                            style = MaterialTheme.typography.labelLarge,
                            color = CobaltPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        latestFinding?.let { f ->
                            Text(
                                text = f.confidenceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (f.confidenceLabel.contains("ERROR", true)) MaterialTheme.colorScheme.error else UncertainAmber,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (latestFinding != null) {
                        Text(
                            text = latestFinding!!.headline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = latestFinding!!.details,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text(
                            text = if (isEn) {
                                "Point the camera at a chart, document, or device screen and tap Capture & Analyze."
                            } else {
                                "ক্যামেরা কোনো কাগজ, চার্ট বা স্ক্রিনের দিকে ধরে ওপরের বাটনে চাপুন — এজেন্ট মুখে ও লেখায় ফলাফল জানাবে।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dual_camera_done_btn")
                ) {
                    Text(if (isEn) "Close" else "বন্ধ করুন")
                }
            }

            EmergencyStopButton(
                onClick = {
                    runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
                    onEmergencyStop()
                    onNavigateBack()
                },
                label = strings.emergencyStopLabel
            )
        }
    }
}

private fun imageProxyToUprightBitmap(image: ImageProxy, maxDimPx: Int): Bitmap? {
    return try {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = image.imageInfo.rotationDegrees.toFloat()
        val maxSide = max(raw.width, raw.height).coerceAtLeast(1)
        val scale = if (maxSide > maxDimPx) maxDimPx.toFloat() / maxSide.toFloat() else 1f
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0f) postRotate(rotation)
        }
        val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (transformed !== raw) raw.recycle()
        transformed
    } catch (_: Exception) {
        null
    }
}
