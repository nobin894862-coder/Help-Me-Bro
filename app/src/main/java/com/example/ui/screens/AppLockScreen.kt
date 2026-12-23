package com.example.ui.screens

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ai.AgentLanguage
import com.example.core.safety.AppSecurityManager
import com.example.core.safety.OwnerProfile
import com.example.core.safety.SecurityConfig
import com.example.ui.components.PulsingCockpitBeacon
import com.example.ui.components.StatusPill
import com.example.ui.components.isDeviceBiometricReady
import com.example.ui.components.launchPlatformBiometricPrompt
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun AppLockScreen(
    ownerProfile: OwnerProfile,
    securityConfig: SecurityConfig,
    lockoutUntilMs: Long,
    failedAttempts: Int,
    onPinSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val shakeOffset = remember { Animatable(0f) }

    var remainingLockoutSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(lockoutUntilMs) {
        while (true) {
            val now = System.currentTimeMillis()
            if (now < lockoutUntilMs) {
                remainingLockoutSec = (lockoutUntilMs - now) / 1000L + 1L
                delay(500L)
            } else {
                remainingLockoutSec = 0L
                break
            }
        }
    }

    fun handlePinDigit(digit: String) {
        if (remainingLockoutSec > 0) return
        if (enteredPin.length < 4) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val next = enteredPin + digit
            enteredPin = next
            errorMessage = null

            if (next.length == 4) {
                val ok = AppSecurityManager.verifyPin(context, next)
                if (ok) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPinSuccess()
                } else {
                    haptic.performHapticFeedback(HapticFeedbackType.Reject)
                    errorMessage = if (AppSecurityManager.failedAttempts.value >= 5) {
                        if (isEn) "5 failed attempts! Locked for 30 seconds." else "৫ বার ভুল পিন! ৩০ সেকেন্ড লকআউট।"
                    } else {
                        if (isEn) "Incorrect Master PIN! Try again." else "ভুল মাস্টার পিন! আবার চেষ্টা করুন।"
                    }
                    scope.launch {
                        enteredPin = ""
                        shakeOffset.animateTo(20f, tween(50))
                        shakeOffset.animateTo(-20f, tween(50))
                        shakeOffset.animateTo(10f, tween(50))
                        shakeOffset.animateTo(-10f, tween(50))
                        shakeOffset.animateTo(0f, tween(50))
                    }
                }
            }
        }
    }

    fun handleBackspace() {
        if (enteredPin.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            enteredPin = enteredPin.dropLast(1)
            errorMessage = null
        }
    }

    fun handleBiometric() {
        if (remainingLockoutSec > 0) return
        if (!securityConfig.isBiometricEnabled) {
            errorMessage = if (isEn) {
                "Biometric unlock is disabled in Security Vault."
            } else {
                "সিকিউরিটি ভল্টে বায়োমেট্রিক আনলক বন্ধ রাখা আছে।"
            }
            return
        }
        if (!isDeviceBiometricReady(context)) {
            errorMessage = if (isEn) {
                "No biometric enrolled on this device. Please use your 4-digit PIN."
            } else {
                "এই ডিভাইসে কোনো বায়োমেট্রিক সেট করা নেই — অনুগ্রহ করে ৪-অঙ্কের পিন দিন।"
            }
            return
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        errorMessage = null
        launchPlatformBiometricPrompt(
            context = context,
            title = if (isEn) "Unlock Help Me Bro" else "Help Me Bro আনলক করুন",
            subtitle = if (isEn) "Verify fingerprint or face to open your vault" else "সিকিউরিটি ভল্ট খুলতে বায়োমেট্রিক যাচাই করুন",
            cancelLabel = if (isEn) "Use PIN" else "পিন ব্যবহার করুন",
            onSuccess = {
                AppSecurityManager.unlockViaBiometric()
                onPinSuccess()
            },
            onFailure = { reason ->
                errorMessage = reason.ifBlank {
                    if (isEn) "Biometric verification failed." else "বায়োমেট্রিক যাচাই ব্যর্থ হয়েছে।"
                }
            }
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Header & Owner Badge
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 24.dp)
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    if (ownerProfile.photoUri.isNotBlank()) {
                        coil.compose.AsyncImage(
                            model = ownerProfile.photoUri,
                            contentDescription = "মালিকের ফটো",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "লক",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    if (ownerProfile.photoUri.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "HELP ME BRO",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 2.sp
                )

                Text(
                    text = if (isEn) "Security Guard & Privacy Vault" else "সিকিউরিটি গার্ড ও প্রাইভেসি ভল্ট",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (ownerProfile.isLinked) {
                    StatusPill(
                        text = (if (isEn) "Owner: " else "মালিক: ") + ownerProfile.name.ifBlank { ownerProfile.email },
                        color = MaterialTheme.colorScheme.secondary,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        leadingDot = true
                    )
                }
            }

            // 2. PIN Dots & Lockout Countdown
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
            ) {
                if (remainingLockoutSec > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Text(
                            text = if (isEn) {
                                "Too many attempts! Wait: ${remainingLockoutSec}s"
                            } else {
                                "অতিরিক্ত ভুল পিন! অপেক্ষা করুন: $remainingLockoutSec সেকেন্ড"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    Text(
                        text = if (isEn) "Enter 4-digit Master PIN" else "৪-ডিজিট মাস্টার পিন দিন",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // 4 PIN Dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until 4) {
                        val filled = i < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .then(
                                    if (filled) Modifier
                                    else Modifier.background(
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    )
                                )
                        )
                    }
                }

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 3. Cyber Numeric Keypad
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val keypadRows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("BIO", "0", "DEL")
                )

                keypadRows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        row.forEach { key ->
                            when (key) {
                                "BIO" -> {
                                    KeypadIconButton(
                                        icon = Icons.Default.Fingerprint,
                                        contentDescription = "বায়োমেট্রিক",
                                        onClick = { handleBiometric() },
                                        testTag = "keypad_bio"
                                    )
                                }
                                "DEL" -> {
                                    KeypadIconButton(
                                        icon = Icons.AutoMirrored.Filled.Backspace,
                                        contentDescription = "মুছুন",
                                        onClick = { handleBackspace() },
                                        testTag = "keypad_del"
                                    )
                                }
                                else -> {
                                    KeypadNumberButton(
                                        number = key,
                                        onClick = { handlePinDigit(key) },
                                        testTag = "keypad_$key"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadNumberButton(
    number: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(72.dp)
            .testTag(testTag),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = number,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun KeypadIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(72.dp)
            .testTag(testTag),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
