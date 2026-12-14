package dev.evoui.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.evoui.evolution.engine.GenerationStats
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.components.EvoCard
import dev.evoui.ui.components.SectionHeader
import dev.evoui.ui.theme.LocalEvoSpacing

@Composable
fun HistoryScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    val clipboard = LocalClipboardManager.current
    var exportText by remember { mutableStateOf<String?>(null) }
    var importText by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(spacing.m)) {
        SectionHeader("تاریخچهٔ تکامل", "${state.history.size} نسل روی همین دستگاه ذخیره شده")
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
            OutlinedButton(onClick = {
                viewModel.exportJson { exportText = it }
            }) { Text("برون‌بری") }
            OutlinedButton(onClick = { importText = "" }) { Text("درون‌بری") }
            OutlinedButton(onClick = { viewModel.resetEvolution() }) { Text("بازنشانی") }
        }
        Spacer(Modifier.height(spacing.m))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            items(state.history.sortedByDescending { it.generation }) { generation ->
                GenerationRow(generation, phenotype, onRestore = { viewModel.restoreGeneration(generation.generation) })
            }
        }
    }

    exportText?.let { json ->
        AlertDialog(
            onDismissRequest = { exportText = null },
            title = { Text("برون‌بری شخصی‌سازی") },
            text = {
                Column {
                    Text("این متن را جایی امن نگه دارید. فقط ژنوم‌ها، امتیازها و ترجیحات شما را در بر دارد.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(spacing.s))
                    OutlinedTextField(
                        value = json.take(4000),
                        onValueChange = {},
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("JSON (در پیش‌نمایش کوتاه شده)") },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(json))
                    exportText = null
                }) { Text("رونوشت در حافظه") }
            },
            dismissButton = { TextButton(onClick = { exportText = null }) { Text("بستن") } },
        )
    }

    importText?.let { json ->
        AlertDialog(
            onDismissRequest = { importText = null },
            title = { Text("درون‌بری شخصی‌سازی") },
            text = {
                Column {
                    Text("یک فایل برون‌بری EvoUI را بچسبانید. هر ژنوم پیش از ذخیره اعتبارسنجی می‌شود.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(spacing.s))
                    OutlinedTextField(
                        value = json,
                        onValueChange = { importText = it },
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("JSON") },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.importJson(json)
                    importText = null
                }) { Text("درون‌بری") }
            },
            dismissButton = { TextButton(onClick = { importText = null }) { Text("انصراف") } },
        )
    }
}

@Composable
private fun GenerationRow(generation: GenerationStats, phenotype: UiPhenotype, onRestore: () -> Unit) {
    EvoCard(phenotype) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(
                    "نسل ${generation.generation}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "بهترین ${"%.3f".format(generation.best)} · میانگین ${"%.3f".format(generation.average)} · تنوع ${"%.2f".format(generation.diversity)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "جهش ${"%.2f".format(generation.mutationRate)} · ${generation.rejectedMutations} ردشده",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onRestore) { Text("بازیابی") }
        }
    }
}