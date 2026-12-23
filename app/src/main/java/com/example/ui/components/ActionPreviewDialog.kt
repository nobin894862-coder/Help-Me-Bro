package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.agent.ActionPlanPreviewGate
import com.example.core.ai.AgentLanguage
import com.example.ui.theme.LocalAppStrings

@Composable
fun ActionPreviewDialogHost() {
    val plan by ActionPlanPreviewGate.pendingPlan.collectAsStateWithLifecycle()
    val activePlan = plan ?: return

    val strings = LocalAppStrings.current
    val isEn = strings.language == AgentLanguage.ENGLISH
    val title = if (isEn) activePlan.titleEn else activePlan.titleBn
    val steps = if (isEn) activePlan.stepsEn else activePlan.stepsBn

    AlertDialog(
        onDismissRequest = { ActionPlanPreviewGate.cancelPendingPlan() },
        icon = {
            Icon(
                imageVector = Icons.Default.PlaylistAddCheck,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isEn) {
                        "Review the planned steps before the agent proceeds:"
                    } else {
                        "এজেন্ট কাজ শুরু করার আগে প্রস্তাবিত ধাপগুলো যাচাই করুন:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (activePlan.targetAppLabel.isNotBlank()) {
                    StatusPill(
                        text = (if (isEn) "Target: " else "লক্ষ্য অ্যাপ: ") + activePlan.targetAppLabel,
                        color = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        leadingDot = false
                    )
                }

                steps.forEachIndexed { index, stepText ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stepText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { ActionPlanPreviewGate.approvePendingPlan() },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("action_preview_approve_btn")
            ) {
                Text(
                    text = if (isEn) "Approve & Run" else "অনুমোদন ও শুরু করুন",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = { ActionPlanPreviewGate.cancelPendingPlan() },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("action_preview_cancel_btn")
            ) {
                Text(if (isEn) "Cancel" else "বাতিল")
            }
        },
        modifier = Modifier.testTag("action_preview_dialog")
    )
}
