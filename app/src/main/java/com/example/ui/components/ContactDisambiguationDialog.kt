package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AgentLanguage
import com.example.core.safety.SecretRedactor
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ContactDisambiguationRequest(
    val queryName: String,
    val candidates: List<String>,
    val onSelected: (String) -> Unit,
    val onCancelled: () -> Unit = {}
)

/**
 * Prevents messaging the wrong contact when multiple friends share the same name
 * (e.g., two contacts matching "সানাউল্লাহ"). Redacts phone numbers before displaying.
 */
object ContactDisambiguationGate {
    private val _pending = MutableStateFlow<ContactDisambiguationRequest?>(null)
    val pending: StateFlow<ContactDisambiguationRequest?> = _pending.asStateFlow()

    fun requestSelection(
        queryName: String,
        candidates: List<String>,
        onCancelled: () -> Unit = {},
        onSelected: (String) -> Unit
    ) {
        val safeCandidates = candidates
            .map { SecretRedactor.redact(it.trim()) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)
        if (safeCandidates.isEmpty()) return
        _pending.value = ContactDisambiguationRequest(
            queryName = SecretRedactor.redact(queryName.trim()),
            candidates = safeCandidates,
            onSelected = onSelected,
            onCancelled = onCancelled
        )
    }

    fun selectCandidate(candidate: String) {
        val current = _pending.value ?: return
        _pending.value = null
        current.onSelected(candidate)
    }

    fun cancel() {
        val current = _pending.value ?: return
        _pending.value = null
        current.onCancelled()
    }
}

@Composable
fun ContactDisambiguationDialogHost() {
    val req by ContactDisambiguationGate.pending.collectAsStateWithLifecycle()
    val active = req ?: return
    val isEn = LocalAppStrings.current.language == AgentLanguage.ENGLISH

    AlertDialog(
        onDismissRequest = { ContactDisambiguationGate.cancel() },
        containerColor = Color.White,
        icon = {
            Icon(
                imageVector = Icons.Default.Group,
                contentDescription = null,
                tint = CobaltPrimary
            )
        },
        title = {
            Text(
                text = if (isEn) {
                    "Multiple matches for '${active.queryName}'"
                } else {
                    "'${active.queryName}' নামে একাধিক কন্টাক্ট পাওয়া গেছে"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isEn) {
                        "Select the exact contact to avoid messaging the wrong person:"
                    } else {
                        "ভুল নম্বরে মেসেজ যাওয়া ঠেকাতে সঠিক বন্ধু নির্বাচন করুন:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(2.dp))
                active.candidates.forEachIndexed { idx, candidate ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { ContactDisambiguationGate.selectCandidate(candidate) }
                            .testTag("contact_candidate_$idx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = CobaltPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = candidate,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = { ContactDisambiguationGate.cancel() },
                modifier = Modifier.testTag("contact_disambiguation_cancel_btn")
            ) {
                Text(if (isEn) "Cancel" else "বাতিল করুন")
            }
        }
    )
}
