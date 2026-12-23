package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.core.overlay.OverlayAgentHub
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.DemoSafeGreen
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.TextSecondary
import kotlin.math.max

/**
 * Compact foreground-only Front Camera Presence Card ("এজেন্ট আমাকে দেখবে").
 * - Defaults strictly to OFF for user privacy.
 * - Active ONLY while this screen is in the foreground AND the user toggles the switch ON.
 * - Automatically unbinds and shuts down on ON_PAUSE, ON_STOP, toggle OFF, or Emergency STOP.
 */
@Composable
fun FrontCameraPresenceCard(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH
    val agentStatus by OverlayAgentHub.agentStatus.collectAsStateWithLifecycle()

    var isPresenceEnabled by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val previewView = remember { PreviewView(context) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        isPresenceEnabled = granted
        if (!granted) {
            onShowMessage(
                if (isEn) "Camera permission is required for Front Camera Presence."
                else "ফ্রন্ট ক্যামেরা চালু করতে ক্যামেরা অনুমতি দিন।"
            )
        }
    }

    // Hard stop: Emergency STOP immediately turns off camera presence
    LaunchedEffect(agentStatus) {
        if (agentStatus == AgentStatus.CRITICAL && isPresenceEnabled) {
            isPresenceEnabled = false
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    // Foreground-only binding: binds ONLY when enabled & permission granted, unbinds when paused/stopped
    LaunchedEffect(isPresenceEnabled, hasPermission) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val cameraProvider = providerFuture.get()
                if (!isPresenceEnabled || !hasPermission) {
                    cameraProvider.unbindAll()
                    return@addListener
                }
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    imageCapture
                )
            } catch (_: Exception) {
                isPresenceEnabled = false
                onShowMessage(
                    if (isEn) "Front camera unavailable on this device."
                    else "এই ডিভাইসে ফ্রন্ট ক্যামেরা চালু করা যায়নি।"
                )
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                isPresenceEnabled = false
                runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    val indicatorColor by animateColorAsState(
        targetValue = if (isPresenceEnabled && hasPermission) DemoSafeGreen else Color(0xFF94A3B8),
        label = "front_cam_dot"
    )

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isPresenceEnabled && hasPermission) 1.5.dp else 1.dp,
            color = if (isPresenceEnabled && hasPermission) DemoSafeGreen else MaterialTheme.colorScheme.outline
        ),
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("front_camera_presence_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Compact rounded preview box
            Box(
                modifier = Modifier
                    .width(86.dp)
                    .height(112.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF1F5F9)),
                contentAlignment = Alignment.Center
            ) {
                if (isPresenceEnabled && hasPermission) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideocamOff,
                            contentDescription = null,
                            tint = Color(0xFF64748B),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isEn) "OFF" else "বন্ধ",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraFront,
                            contentDescription = null,
                            tint = if (isPresenceEnabled) DemoSafeGreen else CobaltPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isEn) "Agent Sees Me" else "এজেন্ট আমাকে দেখবে",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Switch(
                        checked = isPresenceEnabled && hasPermission,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                isPresenceEnabled = false
                            } else if (hasPermission) {
                                isPresenceEnabled = true
                            } else {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.testTag("front_camera_presence_switch")
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(indicatorColor)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isPresenceEnabled && hasPermission) {
                            if (isEn) "Active (Foreground only)" else "ক্যামেরা চালু (শুধু এই অ্যাপ খোলা থাকলে)"
                        } else {
                            if (isEn) "Camera off — toggle ON anytime" else "ক্যামেরা বন্ধ — চাইলে চালু করুন"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isPresenceEnabled && hasPermission) DemoSafeGreen else TextSecondary
                    )
                }

                Button(
                    onClick = {
                        if (!isPresenceEnabled || !hasPermission || isCapturing) return@Button
                        isCapturing = true
                        imageCapture.takePicture(
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val bmp = decodeUprightFrontFrame(image, maxDimPx = 960)
                                    image.close()
                                    isCapturing = false
                                    if (bmp != null) {
                                        CollaborativeInspectionCoordinator.analyzeUserFrontCamera(bmp)
                                    } else {
                                        onShowMessage(
                                            if (isEn) "Could not capture front camera frame."
                                            else "ক্যামেরার ছবি পড়া যায়নি।"
                                        )
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    isCapturing = false
                                    onShowMessage(
                                        if (isEn) "Front capture failed."
                                        else "ছবি তুলতে ব্যর্থ হয়েছে।"
                                    )
                                }
                            }
                        )
                    },
                    enabled = isPresenceEnabled && hasPermission && !isCapturing && agentStatus != AgentStatus.PROCESSING,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CobaltPrimary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("front_camera_see_me_btn")
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isEn) "Look at Me Now" else "এখন আমাকে দেখে বলো",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun decodeUprightFrontFrame(image: ImageProxy, maxDimPx: Int): Bitmap? {
    return try {
        val buffer = image.planes.firstOrNull()?.buffer ?: return null
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = image.imageInfo.rotationDegrees.toFloat()
        val maxSide = max(raw.width, raw.height).coerceAtLeast(1)
        val scale = if (maxSide > maxDimPx) maxDimPx.toFloat() / maxSide.toFloat() else 1f
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0f) postRotate(rotation)
            postScale(-1f, 1f) // natural mirror orientation for front camera
        }
        val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (transformed !== raw) raw.recycle()
        transformed
    } catch (_: Exception) {
        null
    }
}
