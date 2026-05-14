package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.PromptResult
import com.google.mediapipe.examples.llminference.data.PromptResultStore

@Composable
fun DialogueChatScreen(modelName: String, onBack: () -> Unit) {
    val results = PromptResultStore.results[modelName]

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    modelName,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    "Chat view • ${results?.size ?: 0} messages",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
            }
        }

        if (results.isNullOrEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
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
                }
            }
        } else {
            val chains = results
                .filter { it.promptItem.type == "chain" }
                .groupBy { it.promptItem.chainId ?: "" }
                .filter { it.key.isNotEmpty() }
                .mapValues { (_, v) -> v.sortedBy { it.promptItem.chainPos ?: 0 } }
            val standalones = results.filter { it.promptItem.type == "standalone" }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                chains.forEach { (chainId, turns) ->
                    item {
                        ChatSectionDivider(
                            "Chain: $chainId • ${turns.size} turns • ${turns.firstOrNull()?.promptItem?.dataset.orEmpty()}"
                        )
                    }
                    items(turns) { turn ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            UserBubble(turn.promptItem.prompt, turn.promptItem.subcategory)
                            ModelBubble(turn)
                        }
                    }
                }

                if (standalones.isNotEmpty()) {
                    if (chains.isNotEmpty()) {
                        item { ChatSectionDivider("Standalone Prompts") }
                    }
                    items(standalones) { result ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            UserBubble(result.promptItem.prompt, result.promptItem.subcategory)
                            ModelBubble(result)
                        }
                    }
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
private fun ChatSectionDivider(label: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f))
        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                label,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun UserBubble(text: String, subcategory: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            if (subcategory.isNotBlank()) {
                Text(
                    subcategory,
                    fontSize = 10.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(end = 4.dp, bottom = 2.dp)
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = 16.dp,
                    bottomEnd = 4.dp
                )
            ) {
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ModelBubble(result: PromptResult) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Column(modifier = Modifier.fillMaxWidth(0.85f)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = 4.dp,
                    bottomEnd = 16.dp
                )
            ) {
                Text(
                    text = result.output,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            Row(
                modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${"%.1f".format(result.benchmark.tps)} TPS", fontSize = 10.sp, color = Color.Gray)
                Text("${result.benchmark.ttftMs}ms TTFT", fontSize = 10.sp, color = Color.Gray)
                Text("+${result.benchmark.ramUsageDeltaMb}MB", fontSize = 10.sp, color = Color.Gray)
            }

            result.promptItem.expected?.let { expected ->
                val correct = result.codeCorrect
                    ?: result.output.contains(expected, ignoreCase = true)
                Text(
                    text = "Expected: $expected  ${if (correct) "✓ Correct" else "✗ Wrong"}",
                    fontSize = 10.sp,
                    color = if (correct) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 8.dp, top = 2.dp)
                )
            }
        }
    }
}
