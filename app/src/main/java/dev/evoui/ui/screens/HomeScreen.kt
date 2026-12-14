package dev.evoui.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.evoui.evolution.registry.DestinationId
import dev.evoui.evolution.registry.FeatureId
import dev.evoui.evolution.registry.WidgetId
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.components.EvoCard
import dev.evoui.ui.components.FitnessSparkline
import dev.evoui.ui.components.GenomePreview
import dev.evoui.ui.components.SectionHeader
import dev.evoui.ui.components.StatTile
import dev.evoui.ui.theme.LocalEvoSpacing

/**
 * The adaptive home screen. Which cards appear, in which order, with which layout, comes
 * entirely from the active genome: this is the interface that actually evolves.
 */
@Composable
fun HomeScreen(viewModel: EvoViewModel, phenotype: UiPhenotype, onNavigate: (DestinationId) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    var quickCapture by remember { mutableStateOf("") }

    val columns = phenotype.gridColumns.coerceAtLeast(1)
    val twoColumn = phenotype.widgetLayout == dev.evoui.evolution.genome.WidgetLayout.TWO_COLUMN && columns >= 2

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.m),
    ) {
        if (phenotype.showHeader) {
            item {
                Column {
                    Text(
                        "رابط شما در حال تکامل است",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "نسل ${state.generation} · ${phenotype.widgets.size} ویجت · ${phenotype.enabledFeatures.joinToString { it.label }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (twoColumn) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                    phenotype.widgets.chunked(2).forEach { rowWidgets ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s)) {
                            rowWidgets.forEach { widget ->
                                WidgetCard(widget, phenotype, viewModel, quickCapture, { quickCapture = it }, onNavigate, notes.size, tasks)
                            }
                        }
                    }
                }
            }
        } else {
            items(phenotype.widgets) { widget ->
                WidgetCard(widget, phenotype, viewModel, quickCapture, { quickCapture = it }, onNavigate, notes.size, tasks)
            }
        }

        item { Spacer(Modifier.height(spacing.xl)) }
    }
}

@Composable
private fun WidgetCard(
    widget: WidgetId,
    phenotype: UiPhenotype,
    viewModel: EvoViewModel,
    quickCapture: String,
    onQuickCaptureChange: (String) -> Unit,
    onNavigate: (DestinationId) -> Unit,
    noteCount: Int,
    tasks: List<dev.evoui.data.db.TaskEntity>,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    when (widget) {
        WidgetId.EVOLUTION_RECAP -> EvoCard(phenotype) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تکامل", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "بهترین تناسب ${"%.3f".format(state.bestFitness)} · تنوع ${"%.2f".format(state.diversity)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.isEvolving) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(spacing.s))
            FitnessSparkline(
                best = state.history.map { it.best },
                average = state.history.map { it.average },
                height = 72.dp,
            )
            Spacer(Modifier.height(spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                Button(onClick = { viewModel.evolve() }, enabled = !state.isEvolving) {
                    Text(if (state.isEvolving) "در حال تکامل…" else "تکامل همین حالا")
                }
                OutlinedButton(onClick = { onNavigate(DestinationId.LAB) }) { Text("آزمایشگاه") }
            }
        }

        WidgetId.QUICK_CAPTURE -> EvoCard(phenotype) {
            Text("ثبت سریع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            OutlinedTextField(
                value = quickCapture,
                onValueChange = onQuickCaptureChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("چیزی بنویسید") },
                minLines = 2,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = {
                        viewModel.addNote(quickCapture.take(40), quickCapture)
                        onQuickCaptureChange("")
                    },
                    enabled = quickCapture.isNotBlank(),
                ) { Text("ذخیرهٔ یادداشت") }
            }
        }

        WidgetId.TASK_PROGRESS -> {
            val done = tasks.count { it.done }
            EvoCard(phenotype) {
                Text("پیشرفت کارها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (tasks.isEmpty()) "هنوز کاری ثبت نشده" else "$done از ${tasks.size} انجام شده",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(spacing.s))
                LinearProgressIndicator(
                    progress = { if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { onNavigate(DestinationId.TASKS) }) { Text("رفتن به کارها") }
            }
        }

        WidgetId.FOCUS_TIMER -> EvoCard(phenotype) {
            Text("تمرکز", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                formatSeconds(viewModel.focusRemainingSeconds),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                Button(onClick = { viewModel.toggleFocus() }) {
                    Text(if (viewModel.focusRunning) "توقف موقت" else "شروع")
                }
                OutlinedButton(onClick = { onNavigate(DestinationId.FOCUS) }) { Text("جزئیات") }
            }
        }

        WidgetId.RECENT_NOTES -> EvoCard(phenotype) {
            Text("یادداشت‌های اخیر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val recent = viewModel.notes.collectAsStateWithLifecycle().value.take(3)
            if (recent.isEmpty()) {
                Text("هنوز چیزی ثبت نشده", style = MaterialTheme.typography.bodySmall)
            } else {
                recent.forEach { note ->
                    Text("• ${note.title}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
            }
            TextButton(onClick = { onNavigate(DestinationId.NOTES) }) { Text("همهٔ یادداشت‌ها ($noteCount)") }
        }
    }
}

internal fun formatSeconds(total: Int): String {
    val minutes = total / 60
    val seconds = total % 60
    return "%02d:%02d".format(minutes, seconds)
}