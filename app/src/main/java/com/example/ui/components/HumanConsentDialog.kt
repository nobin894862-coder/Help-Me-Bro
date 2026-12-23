package com.example.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.safety.AppSecurityManager
import com.example.core.safety.HumanConsentGate
import com.example.ui.theme.LocalAppStrings

@Composable
fun HumanConsentDialogHost() {
    val request by HumanConsentGate.pendingRequest.collectAsStateWithLifecycle()
    val securityConfig by AppSecurityManager.securityConfig.collectAsStateWithLifecycle()
    val activeRequest = request ?: return

    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH

    val hasMasterPin = remember(activeRequest.actionId, securityConfig.isPinEnabled) {
        AppSecurityManager.isPinSet(context)
    }
    val biometricReady = remember(activeRequest.actionId, securityConfig.isBiometricEnabled) {
        securityConfig.isBiometricEnabled && isDeviceBiometricReady(context)
    }
    val requiresPinOrBio = activeRequest.requirePinOrBiometricIfEnabled && (hasMasterPin || biometricReady)

    var pinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeRequest.actionId) {
        pinInput = ""
        errorText = null
    }

    val title = (if (isEn) activeRequest.titleEn else activeRequest.titleBn)
        .ifBlank { strings.consentTitleDefault }
    val message = if (isEn) activeRequest.messageEn else activeRequest.messageBn

    AlertDialog(
        onDismissRequest = { HumanConsentGate.denyPending() },
        icon = {
            Icon(
                imageVector = if (activeRequest.isDestructive) Icons.Default.Warning else Icons.Default.VerifiedUser,
                contentDescription = null,
                tint = if (activeRequest.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (activeRequest.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (requiresPinOrBio) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isEn) {
                                    "Zero-Trust Gate: Biometric or Master PIN authorization required."
                                } else {
                                    "জিরো-ট্রাস্ট অনুমোদন: এগোতে বায়োমেট্রিক বা মাস্টার পিন দিয়ে নিশ্চিত করুন।"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (activeRequest.requirePinOrBiometricIfEnabled && hasMasterPin) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { next ->
                            if (next.length <= 4 && next.all { it.isDigit() }) {
                                pinInput = next
                                errorText = null
                            }
                        },
                        label = { Text(strings.consentPinLabel) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("consent_pin_input")
                    )
                }

                if (activeRequest.requirePinOrBiometricIfEnabled && biometricReady) {
                    OutlinedButton(
                        onClick = {
                            errorText = null
                            launchPlatformBiometricPrompt(
                                context = context,
                                title = title,
                                subtitle = message,
                                cancelLabel = strings.consentCancelBtn,
                                onSuccess = { HumanConsentGate.approvePending() },
                                onFailure = { reason ->
                                    errorText = reason.ifBlank {
                                        if (isEn) "Biometric verification failed." else "বায়োমেট্রিক যাচাই ব্যর্থ হয়েছে।"
                                    }
                                }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("consent_biometric_btn")
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.consentBiometricBtn, fontWeight = FontWeight.SemiBold)
                    }
                }

                errorText?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("consent_error_text")
                    )
                }
            }
        },
        confirmButton = {
            if (activeRequest.requirePinOrBiometricIfEnabled && hasMasterPin) {
                Button(
                    onClick = {
                        if (pinInput.length < 4) {
                            errorText = if (isEn) "Enter your 4-digit Master PIN." else "৪-অঙ্কের মাস্টার পিন দিন।"
                        } else if (AppSecurityManager.verifyPin(context, pinInput)) {
                            HumanConsentGate.approvePending()
                        } else {
                            errorText = if (isEn) "Incorrect PIN." else "ভুল মাস্টার পিন! আবার চেষ্টা করুন।"
                            pinInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeRequest.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("consent_pin_verify_btn")
                ) {
                    Text(strings.consentConfirmBtn, fontWeight = FontWeight.Bold)
                }
            } else if (!requiresPinOrBio) {
                Button(
                    onClick = { HumanConsentGate.approvePending() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeRequest.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("consent_confirm_btn")
                ) {
                    Text(strings.consentConfirmBtn, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { HumanConsentGate.denyPending() },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("consent_cancel_btn")
            ) {
                Text(strings.consentCancelBtn)
            }
        },
        modifier = Modifier.testTag("human_consent_dialog")
    )
}

internal fun isDeviceBiometricReady(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java)
            bm?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } else {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        }
    } catch (_: Exception) {
        false
    }
}

internal fun launchPlatformBiometricPrompt(
    context: Context,
    title: String,
    subtitle: String,
    cancelLabel: String,
    onSuccess: () -> Unit,
    onFailure: (String) -> Unit
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        onFailure("")
        return
    }
    try {
        val executor = context.mainExecutor
        val prompt = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButton(cancelLabel, executor) { _, _ -> }
            .build()

        prompt.authenticate(
            CancellationSignal(),
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                        onFailure(errString?.toString().orEmpty())
                    }
                }

                override fun onAuthenticationFailed() {
                    onFailure("")
                }
            }
        )
    } catch (e: Exception) {
        onFailure(e.localizedMessage.orEmpty())
    }
}
