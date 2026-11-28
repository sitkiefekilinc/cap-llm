package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.BenchmarkSet
import com.google.mediapipe.examples.llminference.data.PromptItem
import com.google.mediapipe.examples.llminference.data.Prompts
import com.google.mediapipe.examples.llminference.ui.theme.BrandBlue
import com.google.mediapipe.examples.llminference.ui.theme.BrandOrange
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple
import com.google.mediapipe.examples.llminference.ui.theme.BrandTeal

@Composable
fun PromptsPreviewScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val allPrompts = remember { Prompts.items(context) }
    val grouped = remember { allPrompts.groupBy { it.dataset } }
    val datasets = remember { BenchmarkSet.ids }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(
                Brush.verticalGradient(
                    listOf(
                        BrandBlue.copy(alpha = 0.06f),
                        BrandPurple.copy(alpha = 0.02f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0f)
                    )
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Benchmark Prompts",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "${allPrompts.size} prompts across ${grouped.size} datasets",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            datasets.forEach { dataset ->
                val items = grouped[dataset] ?: return@forEach

                item {
                    DatasetSection(dataset = dataset, prompts = items)
                }
            }

            item {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) { Text("Back", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** One accent colour per benchmark set, shared by the prompt list and the model cards. */
@Composable
internal fun datasetColor(dataset: String): Color = when (dataset) {
    BenchmarkSet.GSM8K.id        -> BrandBlue
    BenchmarkSet.HUMAN_EVAL.id   -> BrandPurple
    BenchmarkSet.MMLU_STEM.id    -> BrandOrange
    BenchmarkSet.TR_BENCHMARK.id -> MaterialTheme.colorScheme.tertiary
    BenchmarkSet.MEDICAL.id      -> BrandTeal
    else                         -> MaterialTheme.colorScheme.primary
}

@Composable
private fun DatasetSection(dataset: String, prompts: List<PromptItem>) {
    val accent = datasetColor(dataset)
    val datasetLabel = BenchmarkSet.labelOf(dataset)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = accent.copy(alpha = 0.18f)
            ) {
                Text(
                    dataset.uppercase(),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = accent
                )
            }
            Text(
                datasetLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${prompts.size}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        prompts.forEachIndexed { i, prompt ->
            PromptCard(index = i + 1, prompt = prompt, accentColor = accent)
        }
    }
}

@Composable
private fun PromptCard(
    index: Int,
    prompt: PromptItem,
    accentColor: androidx.compose.ui.graphics.Color
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentColor.copy(alpha = 0.12f)
                ) {
                    Text(
                        "#$index",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
                if (prompt.subcategory.isNotBlank()) {
                    Text(
                        prompt.subcategory,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (prompt.chainId != null) {
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            "chain ${prompt.chainPos}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Text(
                prompt.prompt,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 19.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )

            if (prompt.expected != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                    Text(
                        "Expected:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                    Text(
                        prompt.expected,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
