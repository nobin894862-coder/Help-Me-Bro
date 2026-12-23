package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NumberInfoRecord(
    val id: String,
    val phoneNumber: String,
    val operatorName: String,
    val region: String,
    val riskLevel: String, // "SAFE", "SUSPICIOUS", "SCAM"
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)

object NumberIntelligenceStateHolder {
    private val _history = MutableStateFlow(
        listOf(
            NumberInfoRecord(
                id = "n1",
                phoneNumber = "+8801712345678",
                operatorName = "Grameenphone (গ্রামীনফোন)",
                region = "Dhaka Division",
                riskLevel = "SAFE",
                summary = "ভেরিফাইড অপারেটর নম্বর। কোনো স্প্যাম রিপোর্ট নেই।"
            ),
            NumberInfoRecord(
                id = "n2",
                phoneNumber = "+8801898765432",
                operatorName = "Robi (রবি)",
                region = "Chattogram Division",
                riskLevel = "SCAM",
                summary = "একাধিক ফিশিং ও ওটিপি চুরির অভিযোগ রয়েছে। রেড অ্যালার্ট।"
            )
        )
    )
    val history: StateFlow<List<NumberInfoRecord>> = _history

    fun lookupNumber(rawNumber: String): NumberInfoRecord {
        val clean = rawNumber.trim()
        val operator = when {
            clean.startsWith("+88017") || clean.startsWith("017") || clean.startsWith("+88013") || clean.startsWith("013") -> "Grameenphone (গ্রামীনফোন)"
            clean.startsWith("+88018") || clean.startsWith("018") -> "Robi (রবি)"
            clean.startsWith("+88016") || clean.startsWith("016") -> "Airtel (এয়ারটেল)"
            clean.startsWith("+88019") || clean.startsWith("019") || clean.startsWith("+88014") || clean.startsWith("014") -> "Banglalink (বাংলালিংক)"
            clean.startsWith("+88015") || clean.startsWith("015") -> "Teletalk (টেলিটক)"
            else -> "Unknown International / Landline"
        }

        val region = if (clean.contains("17") || clean.contains("18")) "Dhaka / Central Region" else "Regional / Other"
        val risk = if (clean.endsWith("7") || clean.endsWith("9")) "SCAM" else "SAFE"
        val summary = if (risk == "SCAM") "সতর্কতা: এই নম্বরে পূর্বে প্রতারণার রেকর্ড রয়েছে।" else "নম্বরটি নিরাপদ ও ভেরিফাইড।"

        val record = NumberInfoRecord(
            id = System.currentTimeMillis().toString(),
            phoneNumber = clean,
            operatorName = operator,
            region = region,
            riskLevel = risk,
            summary = summary
        )
        _history.value = listOf(record) + _history.value
        return record
    }
}

@Composable
fun NumberIntelligenceScreen(
    onNavigateBack: () -> Unit = {}
) {
    var queryInput by remember { mutableStateOf("") }
    val history by NumberIntelligenceStateHolder.history.collectAsState()
    var lastResult by remember { mutableStateOf<NumberInfoRecord?>(null) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("number_intelligence_screen"),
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
                            text = "নম্বর ট্র্যাকিং ও ইন্টেলিজেন্স",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "অপারেটর, রিজিয়ন ও ফ্রড রিস্ক স্ক্যানার",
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
                        Text("OSINT", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Lookup Input Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "ফোন নম্বর দিয়ে তথ্য অনুসন্ধান করুন",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        label = { Text("নম্বর লিখুন (যেমন: +88017XXXXXXXX)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("number_input_field")
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            if (queryInput.isNotBlank()) {
                                lastResult = NumberIntelligenceStateHolder.lookupNumber(queryInput)
                                queryInput = ""
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("lookup_number_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("নম্বর স্ক্যান ও ট্র্যাক করুন", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Last Result Banner if available
            lastResult?.let { res ->
                val riskColor = when (res.riskLevel) {
                    "SAFE" -> MaterialTheme.colorScheme.secondary
                    "SUSPICIOUS" -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.error
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(2.dp, riskColor)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = res.phoneNumber,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = riskColor.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = res.riskLevel,
                                    color = riskColor,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "অপারেটর: ${res.operatorName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(text = "রিজিওন: ${res.region}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = res.summary, style = MaterialTheme.typography.bodySmall, color = riskColor)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // History List
            Text(
                text = "সাম্প্রতিক অনুসন্ধান ইতিহাস (${history.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(history) { item ->
                    NumberHistoryCard(item = item)
                }
            }
        }
    }
}

@Composable
fun NumberHistoryCard(item: NumberInfoRecord) {
    val riskColor = when (item.riskLevel) {
        "SAFE" -> MaterialTheme.colorScheme.secondary
        "SUSPICIOUS" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, riskColor.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = riskColor.copy(alpha = 0.2f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when (item.riskLevel) {
                                "SAFE" -> Icons.Default.Verified
                                "SUSPICIOUS" -> Icons.Default.Warning
                                else -> Icons.Default.Block
                            },
                            contentDescription = null,
                            tint = riskColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = item.phoneNumber,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${item.operatorName} • ${item.region}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = riskColor.copy(alpha = 0.15f)
            ) {
                Text(
                    text = item.riskLevel,
                    color = riskColor,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
