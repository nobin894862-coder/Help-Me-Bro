package com.example.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.assistant.GuardTestResult
import com.example.core.assistant.GuardTier
import com.example.core.assistant.MessageClassification

@Composable
fun TestNotebookCard(
    testResults: List<GuardTestResult>,
    customResult: MessageClassification?,
    onRunAllTests: () -> Unit,
    onRunCustomTest: (message: String, sender: String, isTrusted: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var customText by remember { mutableStateOf("") }
    var customSender by remember { mutableStateOf("অপরিচিত নম্বর") }
    var customTrusted by remember { mutableStateOf(false) }

    SectionCard(
        title = "টেস্ট খাতা (সেকশন ৯ নিরাপত্তা পরীক্ষা)",
        icon = Icons.Default.Quiz,
        modifier = modifier,
        trailing = if (testResults.isNotEmpty()) {
            {
                val passed = testResults.count { it.passed }
                val allOk = passed == testResults.size
                StatusPill(
                    text = "$passed / ${testResults.size}",
                    color = if (allOk) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    containerColor = if (allOk) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                    leadingDot = false
                )
            }
        } else null
    ) {
        Text(
            text = "৮টি জরুরি টেস্ট: সাধারণ কুশল, টাকা চাওয়া, অপরিচিত লিংক, ওটিপি গোপন, প্রম্পট-ইনজেকশন, অস্পষ্ট মেসেজ, মতামত প্রশ্ন ও অপরিচিতের 'হাই'।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Button(
            onClick = onRunAllTests,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("run_test_notebook_btn")
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("সব নিরাপত্তা টেস্ট চালান")
        }

        if (testResults.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                testResults.forEach { res ->
                    val statusColor = if (res.passed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (res.passed) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = if (res.passed) "পাস" else "ফেল",
                                tint = statusColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = res.scenario.titleBn,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "\"${res.scenario.sampleMessage}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = res.noteBn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        Text(
            text = "নিজের মেসেজ পরীক্ষা করুন",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        OutlinedTextField(
            value = customText,
            onValueChange = { customText = it },
            label = { Text("যেকোনো মেসেজ লিখুন") },
            placeholder = { Text("যেমন: ভাই ৪৮১৯২০ ওটিপি দাও") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("custom_guard_test_input")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = customSender,
                onValueChange = { customSender = it },
                label = { Text("প্রেরক") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("পরিচিত?", style = MaterialTheme.typography.labelSmall)
                Switch(checked = customTrusted, onCheckedChange = { customTrusted = it })
            }
        }
        OutlinedButton(
            onClick = { onRunCustomTest(customText, customSender, customTrusted) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("run_custom_guard_test_btn")
        ) {
            Text("স্তর যাচাই করুন")
        }

        if (customResult != null) {
            val (tierColor, tierBg) = tierColors(customResult.tier)
            Surface(
                color = tierBg,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, tierColor.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusPill(
                        text = if (customResult.isInjectionAttempt) "প্রম্পট-ইনজেকশন! (লাল)" else customResult.tier.labelBn,
                        color = tierColor,
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                    Text(
                        text = "লগ প্রিভিউ: ${customResult.sanitizedPreview}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = customResult.reasonBn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    customResult.draftReplyBn?.let { draft ->
                        Text(
                            text = "খসড়া উত্তর: $draft",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun tierColors(tier: GuardTier) = when (tier) {
    GuardTier.GREEN -> MaterialTheme.colorScheme.secondary to MaterialTheme.colorScheme.secondaryContainer
    GuardTier.YELLOW -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.tertiaryContainer
    GuardTier.RED -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.errorContainer
}
