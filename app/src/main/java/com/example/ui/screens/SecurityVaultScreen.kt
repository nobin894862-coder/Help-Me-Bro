package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.safety.AppSecurityManager
import com.example.core.safety.OwnerProfile
import com.example.core.safety.SecurityConfig
import com.example.ui.components.MetricBox
import com.example.ui.components.PulsingCockpitBeacon
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalAppStrings
import com.example.core.ai.AgentLanguage

@Composable
fun SecurityVaultScreen(
    ownerProfile: OwnerProfile,
    securityConfig: SecurityConfig,
    isPinSet: Boolean,
    onSetPin: (String) -> Unit,
    onRemovePin: () -> Unit,
    onToggleFlagSecure: (Boolean) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleAutoLock: (Boolean) -> Unit,
    onLinkOwner: (email: String, name: String, phone: String, provider: String, photoUri: String) -> Unit,
    onUnlinkOwner: () -> Unit,
    onUpdateOwnerPhoto: (String) -> Unit,
    onUpdateCustomCockpitPhoto: (String) -> Unit,
    onResetCustomCockpitPhoto: () -> Unit,
    onInstantLock: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showPinDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }

    val healthScore = remember(ownerProfile, securityConfig, isPinSet) {
        AppSecurityManager.getSecurityHealthScore(context)
    }

    val ownerPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUpdateOwnerPhoto(uri.toString())
            onShowMessage("মালিকের প্রোফাইল ফটো আপডেট হয়েছে!")
        }
    }

    val themePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUpdateCustomCockpitPhoto(uri.toString())
            onShowMessage("ককপিট থিম ব্যাকগ্রাউন্ড ফটো সফলভাবে সেট হয়েছে!")
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Health Score Banner & Instant Panic Lock
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PulsingCockpitBeacon(
                                color = if (healthScore >= 80) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                                active = true,
                                sizeDp = 12
                            )
                            val strings = LocalAppStrings.current
                            val isEn = strings.language == AgentLanguage.ENGLISH
                            Column {
                                Text(
                                    text = strings.vaultScreenTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isEn) "Device security & custom cockpit theme" else "ডিভাইস সুরক্ষা ও ব্যক্তিগত থিম কাস্টমাইজেশন",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val strings = LocalAppStrings.current
                        val isEn = strings.language == AgentLanguage.ENGLISH
                        StatusPill(
                            text = if (isEn) "$healthScore% Secure" else "$healthScore% সুরক্ষিত",
                            color = if (healthScore >= 80) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                            containerColor = if (healthScore >= 80) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                            leadingDot = false
                        )
                    }

                    val strings = LocalAppStrings.current
                    val isEn = strings.language == AgentLanguage.ENGLISH
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        MetricBox(if (isEn) "Master PIN" else "মাস্টার পিন", if (isPinSet) (if (isEn) "ON" else "সক্রিয়") else (if (isEn) "OFF" else "বন্ধ"), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        MetricBox(if (isEn) "Stealth" else "স্টিলথ মোড", if (securityConfig.flagSecureAntiSnoop) (if (isEn) "ON" else "চালু") else (if (isEn) "OFF" else "বন্ধ"), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        MetricBox(if (isEn) "Owner" else "মালিক প্রোফাইল", if (ownerProfile.isLinked) (if (isEn) "Linked" else "যুক্ত") else (if (isEn) "Empty" else "ফাঁকা"), MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                    }

                    Button(
                        onClick = onInstantLock,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("instant_lock_vault_btn")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isEn) "Instant Lock App" else "তাৎক্ষণিক অ্যাপ লক করুন (Instant Lock)")
                    }
                }
            }
        }

        // 2. Owner Account Profile & Personal Photo Picker
        item {
            SectionCard(
                title = "মালিকের অ্যাকাউন্ট ও প্রোফাইল ফটো",
                icon = Icons.Default.AccountCircle
            ) {
                if (ownerProfile.isLinked) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Circular Photo Avatar with edit badge
                            Box(contentAlignment = Alignment.BottomEnd) {
                                if (ownerProfile.photoUri.isNotBlank()) {
                                    AsyncImage(
                                        model = ownerProfile.photoUri,
                                        contentDescription = "মালিকের ফটো",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clip(CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.AccountCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(48.dp)
                                        )
                                    }
                                }

                                Surface(
                                    onClick = {
                                        ownerPhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = CircleShape,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.AddPhotoAlternate,
                                            contentDescription = "ফটো পরিবর্তন",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = ownerProfile.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                if (ownerProfile.email.isNotBlank()) {
                                    Text("ইমেইল: ${ownerProfile.email}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (ownerProfile.phone.isNotBlank()) {
                                    Text("মোবাইল: ${ownerProfile.phone}", style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(
                                    onClick = {
                                        ownerPhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(if (ownerProfile.photoUri.isBlank()) "নিজের ফটো যুক্ত করুন" else "ফটো বদলান")
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onUnlinkOwner,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("unlink_owner_account_btn")
                    ) {
                        Text("অ্যাকাউন্ট সংযোগ বিচ্ছিন্ন করুন")
                    }
                } else {
                    Text(
                        text = "আপনার জিমেইল বা ফোন নম্বর দিয়ে অ্যাপটির মালিকানা নিশ্চিত করুন এবং নিজের প্রোফাইল ফটো যুক্ত করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = { showAccountDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_link_account_dialog_btn")
                    ) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("জিমেইল বা ফোন নম্বর দিয়ে সাইন-আপ করুন")
                    }
                }
            }
        }

        // 3. Custom Cockpit Theme & Background Photo
        item {
            SectionCard(
                title = "এআই এজেন্ট থিম ও ককপিট ব্যাকগ্রাউন্ড ফটো",
                icon = Icons.Default.Palette
            ) {
                Text(
                    text = "আপনি চাইলে আপনার নিজের যেকোনো পছন্দসই ছবি ড্যাশবোর্ড ও ককপিট ব্যাকগ্রাউন্ড হিসেবে ব্যবহার করতে পারেন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (securityConfig.customCockpitThemePhotoUri.isNotBlank()) {
                            AsyncImage(
                                model = securityConfig.customCockpitThemePhotoUri,
                                contentDescription = "কাস্টম ককপিট ব্যাকগ্রাউন্ড",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            androidx.compose.foundation.Image(
                                painter = painterResource(id = R.drawable.hero_cockpit_bg),
                                contentDescription = "ডিফল্ট ককপিট ব্যাকগ্রাউন্ড",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (securityConfig.customCockpitThemePhotoUri.isNotBlank()) "কাস্টম ফটো থিম সক্রিয়" else "ডিফল্ট সাইবার ককপিট থিম",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (securityConfig.customCockpitThemePhotoUri.isNotBlank()) "আপনার নির্বাচিত ফটো ড্যাশবোর্ডে প্রদর্শিত হচ্ছে।" else "ডিফল্ট নিয়ন ককপিট আর্টওয়ার্ক চলছে।",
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
                    Button(
                        onClick = {
                            themePhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pick_custom_theme_photo_btn")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (securityConfig.customCockpitThemePhotoUri.isBlank()) "নিজের ফটো থিমে দিন" else "ফটো পরিবর্তন")
                    }

                    if (securityConfig.customCockpitThemePhotoUri.isNotBlank()) {
                        OutlinedButton(
                            onClick = onResetCustomCockpitPhoto,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reset_custom_theme_photo_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ডিফল্ট")
                        }
                    }
                }
            }
        }

        // 4. Master PIN & Biometric Lock Controls
        item {
            SectionCard(
                title = "মাস্টার পিন ও বায়োমেট্রিক আনলক",
                icon = Icons.Default.Key
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("৪-ডিজিট মাস্টার পিন", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (isPinSet) "পিন সুরক্ষিত আছে।" else "এখনো কোনো পিন সেট করা হয়নি।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { showPinDialog = true },
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text(if (isPinSet) "পিন বদলান" else "পিন সেট করুন")
                    }
                }

                if (isPinSet) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("বায়োমেট্রিক ফিঙ্গারপ্রিন্ট", style = MaterialTheme.typography.titleSmall)
                            Text("পিন না চেপে আঙুলের ছাপ দিয়ে খুলুন", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = securityConfig.isBiometricEnabled,
                            onCheckedChange = onToggleBiometric
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("অ্যাপ থেকে বের হলে অটো-লক", style = MaterialTheme.typography.titleSmall)
                            Text("হোম স্ক্রিন বা অন্য অ্যাপে গেলেই লক হয়ে যাবে", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = securityConfig.autoLockOnExit,
                            onCheckedChange = onToggleAutoLock
                        )
                    }
                }
            }
        }

        // 5. Stealth Mode (Anti-Snoop FLAG_SECURE)
        item {
            SectionCard(
                title = "স্টিলথ মোড ও অ্যান্টি-স্নুপ গার্ড",
                icon = Icons.Default.VisibilityOff
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("স্ক্রিনশট ও রিসেন্ট অ্যাপ প্রিভিউ বন্ধ", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "চালু থাকলে কেউ অ্যাপের স্ক্রিনশট বা স্ক্রিন রেকর্ড করতে পারবে না এবং অন্য অ্যাপে যাওয়ার সময় এটি গোপন থাকবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = securityConfig.flagSecureAntiSnoop,
                        onCheckedChange = onToggleFlagSecure,
                        modifier = Modifier.testTag("flag_secure_switch")
                    )
                }
            }
        }

        // 6. Anti-Theft & Intruder Protection Info
        item {
            SectionCard(
                title = "চুরি প্রতিরোধ ও লকআউট নীতি",
                icon = Icons.Default.Shield
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "• টানা ৫ বার ভুল পিন দিলে স্বয়ংক্রিয়ভাবে ৩০ সেকেন্ড লকআউট হবে।",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "• সমস্ত OTP, পাসওয়ার্ড ও আর্থিক লেনদেন অন-ডিভাইস Redactor দ্বারা এনক্রিপ্ট ও গোপন থাকে।",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "• ফোন চুরি বা হারিয়ে গেলেও মাস্টার পিন বা ওনার অথ ছাড়া কেউ ট্রেডিং ও মেসেজ গার্ডের তথ্য দেখতে পারবে না।",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    // PIN Setup Dialog
    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        var confirmPinInput by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("৪-ডিজিট মাস্টার পিন সেট করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "অ্যাপ সুরক্ষিত রাখতে একটি গোপন ৪-সংখ্যার পিন দিন:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4) pinInput = it.filter(Char::isDigit) },
                        label = { Text("নতুন পিন") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_pin_input")
                    )
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { if (it.length <= 4) confirmPinInput = it.filter(Char::isDigit) },
                        label = { Text("পিন পুনরায় লিখুন") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("confirm_pin_input")
                    )
                    pinError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pinInput.length != 4) {
                            pinError = "পিন অবশ্যই ঠিক ৪ সংখ্যার হতে হবে।"
                        } else if (pinInput != confirmPinInput) {
                            pinError = "দুটো পিন মেলেনি।"
                        } else {
                            onSetPin(pinInput)
                            showPinDialog = false
                            onShowMessage("মাস্টার পিন সফলভাবে সংরক্ষিত হয়েছে!")
                        }
                    },
                    modifier = Modifier.height(48.dp)
                ) { Text("সংরক্ষণ করুন") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPinDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text("বাতিল") }
            }
        )
    }

    // Owner Account Linking Dialog
    if (showAccountDialog) {
        var emailInput by remember { mutableStateOf("nobin894862@gmail.com") }
        var nameInput by remember { mutableStateOf("নোবিন") }
        var phoneInput by remember { mutableStateOf("+8801700000000") }
        var selectedMethod by remember { mutableStateOf("GOOGLE") }

        AlertDialog(
            onDismissRequest = { showAccountDialog = false },
            title = { Text("মালিকানা লিংক ও সাইন-আপ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "আপনার পরিচয় নির্ধারণ করুন:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.FilterChip(
                            selected = selectedMethod == "GOOGLE",
                            onClick = { selectedMethod = "GOOGLE" },
                            label = { Text("জিমেইল (Google)") }
                        )
                        androidx.compose.material3.FilterChip(
                            selected = selectedMethod == "PHONE",
                            onClick = { selectedMethod = "PHONE" },
                            label = { Text("ফোন নম্বর") }
                        )
                    }

                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("আপনার নাম") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (selectedMethod == "GOOGLE") {
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("জিমেইল অ্যাড্রেস") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it },
                            label = { Text("মোবাইল নম্বর") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onLinkOwner(emailInput, nameInput, phoneInput, selectedMethod, ownerProfile.photoUri)
                        showAccountDialog = false
                        onShowMessage("মালিক প্রোফাইল সফলভাবে সংযুক্ত হয়েছে!")
                    },
                    modifier = Modifier.height(48.dp)
                ) { Text("লিংক সম্পন্ন করুন") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAccountDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text("বাতিল") }
            }
        )
    }
}
