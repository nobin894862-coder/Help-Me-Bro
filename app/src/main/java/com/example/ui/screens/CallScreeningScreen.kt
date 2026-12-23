package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CallScreeningRecord(
    val id: String,
    val callerNumber: String,
    val callerName: String,
    val transcript: String,
    val intentLevel: String, // "GREEN", "YELLOW", "RED"
    val summary: String,
    val timestamp: Long = System.currentTimeMillis(),
    var isResolved: Boolean = false
)

object CallScreeningStateHolder {
    private val _calls = MutableStateFlow(
        listOf(
            CallScreeningRecord(
                id = "c1",
                callerNumber = "+8801812345678",
                callerName = "অপরিচিত নম্বর (Unknown)",
                transcript = "ভাই, আপনার বিকাশ অ্যাকাউন্টে ক্যাশব্যাক এসেছে, পিন কোডটা বলুন।",
                intentLevel = "RED",
                summary = "স্প্যাম বা ওটিপি চুরির চেষ্টা। এজেন্ট সম্পূর্ণ ব্লক করে রেখেছে।"
            ),
            CallScreeningRecord(
                id = "c2",
                callerNumber = "+8801987654321",
                callerName = "করিম ভাই (Colleague)",
                transcript = "আসসালামু আলাইকুম, ট্রেডিং সিগন্যাল কি এখন চালু আছে?",
                intentLevel = "GREEN",
                summary = "সাধারণ কুশল ও কাজের খোঁজ। এজেন্ট ছোট ও স্বাভাবিক উত্তর দিয়েছে।"
            )
        )
    )
    val calls: StateFlow<List<CallScreeningRecord>> = _calls

    fun addCall(call: CallScreeningRecord) {
        _calls.value = listOf(call) + _calls.value
    }

    fun resolveCall(id: String) {
        _calls.value = _calls.value.map { if (it.id == id) it.copy(isResolved = true) else it }
    }
}

@Composable
fun CallScreeningScreen(
    onNavigateBack: () -> Unit = {}
) {
    val calls by CallScreeningStateHolder.calls.collectAsState()

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("call_screening_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "পেছনে", tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "ভয়েস ও কল গার্ড",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "অপরিচিত কল ও স্প্যাম স্ক্রিনিং সাব-এজেন্ট",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text("LIVE", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Status Banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PhoneInTalk, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = "কল গার্ড সক্রিয় রয়েছে",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "লাল স্তরের যেকোনো নম্বর বা ওটিপি কোড চাওয়া কল এজেন্ট নিজে থেকে রিসিভ করবে না এবং আপনাকে তাৎক্ষণিক সতর্ক করবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Call List
            Text(
                text = "সাম্প্রতিক কল ও স্ক্রিনিং লগ (${calls.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(calls) { call ->
                    CallRecordCard(call = call) {
                        CallScreeningStateHolder.resolveCall(call.id)
                    }
                }
            }
        }
    }
}

@Composable
fun CallRecordCard(call: CallScreeningRecord, onResolve: () -> Unit) {
    val levelColor = when (call.intentLevel) {
        "GREEN" -> MaterialTheme.colorScheme.secondary
        "YELLOW" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, levelColor.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = levelColor.copy(alpha = 0.2f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (call.intentLevel) {
                                    "GREEN" -> Icons.Default.CheckCircle
                                    "YELLOW" -> Icons.Default.Warning
                                    else -> Icons.Default.Block
                                },
                                contentDescription = null,
                                tint = levelColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = call.callerName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = call.callerNumber,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = levelColor.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = call.intentLevel,
                        color = levelColor,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "কথা: \"${call.transcript}\"",
                style = MaterialTheme.typography.bodyMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "এজেন্ট বিশ্লেষণ: ${call.summary}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!call.isResolved) {
                    Button(
                        onClick = onResolve,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("নিশ্চিত ও সংরক্ষণ করুন", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 12.sp)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("রক্ষা করা হয়েছে", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
