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
        SectionHeader("Evolution history", "${state.history.size} generations stored locally")
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
            OutlinedButton(onClick = {
                viewModel.exportJson { exportText = it }
            }) { Text("Export") }
            OutlinedButton(onClick = { importText = "" }) { Text("Import") }
            OutlinedButton(onClick = { viewModel.resetEvolution() }) { Text("Reset") }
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
            title = { Text("Export personalisation") },
            text = {
                Column {
                    Text("Copy this and keep it somewhere safe. It contains your genomes, ratings and preferences, and nothing else.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(spacing.s))
                    OutlinedTextField(
                        value = json.take(4000),
                        onValueChange = {},
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("JSON (truncated in preview)") },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(json))
                    exportText = null
                }) { Text("Copy to clipboard") }
            },
            dismissButton = { TextButton(onClick = { exportText = null }) { Text("Close") } },
        )
    }

    importText?.let { json ->
        AlertDialog(
            onDismissRequest = { importText = null },
            title = { Text("Import personalisation") },
            text = {
                Column {
                    Text("Paste an EvoUI export. Every genome is validated before it is stored.",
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
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { importText = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun GenerationRow(generation: GenerationStats, phenotype: UiPhenotype, onRestore: () -> Unit) {
    EvoCard(phenotype) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(
                    "Generation ${generation.generation}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "best ${"%.3f".format(generation.best)} · avg ${"%.3f".format(generation.average)} · diversity ${"%.2f".format(generation.diversity)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "mutation ${"%.2f".format(generation.mutationRate)} · ${generation.rejectedMutations} rejected",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onRestore) { Text("Restore") }
        }
    }
}