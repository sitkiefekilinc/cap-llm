package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.PromptResult
import com.google.mediapipe.examples.llminference.data.PromptResultStore

@Composable
fun DialoguesScreen(modelName: String, onBack: () -> Unit) {
    val results = PromptResultStore.results[modelName]

    Column(modifier = Modifier.fillMaxSize()) {
        if (results.isNullOrEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "No dialogues yet for $modelName.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Run the analysis first.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack) { Text("Back") }
                }
            }
            return
        }

        val chains = results.filter { it.promptItem.type == "chain" }
            .groupBy { it.promptItem.chainId ?: "" }
            .filter { it.key.isNotEmpty() }
        val standalones = results.filter { it.promptItem.type == "standalone" }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            item {
                Text(
                    modelName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${results.size} prompts • ${chains.size} chains • ${standalones.size} standalone",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
                Spacer(Modifier.height(4.dp))
            }

            if (chains.isNotEmpty()) {
                item {
                    Text(
                        "Conversation Chains",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                chains.forEach { (chainId, turns) ->
                    item {
                        ChainCard(chainId = chainId, turns = turns.sortedBy { it.promptItem.chainPos ?: 0 })
                    }
                }
            }

            if (standalones.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Standalone Prompts",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                itemsIndexed(standalones) { _, result ->
                    DialogueCard(result = result)
                }
            }
        }

        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        ) { Text("Back") }
    }
}

@Composable
private fun ChainCard(chainId: String, turns: List<PromptResult>) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Chain: $chainId",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        "${turns.size} turns • ${turns.firstOrNull()?.promptItem?.dataset ?: ""}",
                        fontSize = 11.sp,
                        color = Color.Gray
                    )
                }
                Text(
                    if (expanded) "▲" else "▼",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 14.sp
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    turns.forEachIndexed { i, turn ->
                        if (i > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        TurnBlock(pos = i + 1, result = turn)
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnBlock(pos: Int, result: PromptResult) {
    var outputExpanded by remember { mutableStateOf(false) }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("$pos", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                result.promptItem.subcategory,
                fontSize = 11.sp,
                color = Color.Gray
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "User: ${result.promptItem.prompt}",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(4.dp))
        val outputText = result.output
        val needsTruncate = outputText.length > 300
        Text(
            text = if (needsTruncate && !outputExpanded) outputText.take(300) + "…" else outputText,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (needsTruncate) {
            Text(
                text = if (outputExpanded) "Collapse" else "Show more",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { outputExpanded = !outputExpanded }.padding(top = 2.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        BenchmarkBadges(result)
    }
}

@Composable
private fun DialogueCard(result: PromptResult) {
    var expanded by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    DatasetBadge(result.promptItem.dataset)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        result.promptItem.prompt.let {
                            if (!expanded && it.length > 120) it.take(120) + "…" else it
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    if (expanded) "▲" else "▼",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    HorizontalDivider()
                    Spacer(Modifier.height(6.dp))
                    if (result.promptItem.expected != null) {
                        val correct = result.codeCorrect
                            ?: result.output.contains(result.promptItem.expected, ignoreCase = true)
                        Text(
                            "Expected: ${result.promptItem.expected}  ${if (correct) "✓ Correct" else "✗ Wrong"}",
                            fontSize = 11.sp,
                            color = if (correct) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(result.output, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    BenchmarkBadges(result)
                }
            }
        }
    }
}

@Composable
private fun DatasetBadge(dataset: String) {
    val color = when {
        dataset.contains("mmlu", ignoreCase = true) -> Color(0xFF1565C0)
        dataset.contains("gsm", ignoreCase = true)  -> Color(0xFF2E7D32)
        dataset.contains("human", ignoreCase = true) -> Color(0xFF6A1B9A)
        dataset.contains("lmsys", ignoreCase = true) -> Color(0xFFE65100)
        dataset.contains("tr", ignoreCase = true)    -> Color(0xFFC62828)
        else -> Color(0xFF37474F)
    }
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(dataset, fontSize = 10.sp, color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BenchmarkBadges(result: PromptResult) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "${"%.1f".format(result.benchmark.tps)} TPS",
            fontSize = 10.sp,
            color = Color.Gray
        )
        Text(
            "${result.benchmark.ttftMs}ms TTFT",
            fontSize = 10.sp,
            color = Color.Gray
        )
        Text(
            "+${result.benchmark.ramUsageDeltaMb}MB",
            fontSize = 10.sp,
            color = Color.Gray
        )
    }
}