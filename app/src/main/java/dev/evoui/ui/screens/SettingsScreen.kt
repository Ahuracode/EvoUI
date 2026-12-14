package dev.evoui.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.evoui.evolution.fitness.FitnessWeights
import dev.evoui.evolution.fitness.Objective
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.components.EvoCard
import dev.evoui.ui.components.SectionHeader
import dev.evoui.ui.theme.LocalEvoSpacing

@Composable
fun SettingsScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    val spacing = LocalEvoSpacing.current

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.m),
    ) {
        SectionHeader("Preferences", "Everything is local to this installation")

        EvoCard(phenotype) {
            Text("Evolution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            Text("Population size: ${settings.populationSize}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = settings.populationSize.toFloat(),
                onValueChange = { viewModel.setPopulationSize(it.toInt()) },
                valueRange = 6f..48f,
                steps = 41,
            )
            Text("Base mutation rate: ${"%.2f".format(settings.mutationRate)}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = settings.mutationRate.toFloat(),
                onValueChange = { viewModel.setMutationRate(it.toDouble()) },
                valueRange = 0.02f..0.8f,
            )
            ToggleRow(
                "Automatic adaptation",
                "Evolve one generation whenever the app starts a new session",
                settings.autoEvolve,
                viewModel::setAutoEvolve,
            )
            ToggleRow(
                "Manual approval",
                "New genomes are proposed in the Laboratory and only applied when you accept them",
                settings.requireApproval,
                viewModel::setRequireApproval,
            )
        }

        EvoCard(phenotype) {
            Text("Fitness weights", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Weights are normalised, so only their ratio matters.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(spacing.s))
            WeightSlider("Satisfaction", settings.weights.satisfaction) { value ->
                viewModel.setWeight { it.copy(satisfaction = value) }
            }
            WeightSlider("Accessibility", settings.weights.accessibility) { value ->
                viewModel.setWeight { it.copy(accessibility = value) }
            }
            WeightSlider("Usability", settings.weights.usability) { value ->
                viewModel.setWeight { it.copy(usability = value) }
            }
            WeightSlider("Efficiency", settings.weights.efficiency) { value ->
                viewModel.setWeight { it.copy(efficiency = value) }
            }
            WeightSlider("Consistency", settings.weights.consistency) { value ->
                viewModel.setWeight { it.copy(consistency = value) }
            }
            WeightSlider("Novelty", settings.weights.novelty) { value ->
                viewModel.setWeight { it.copy(novelty = value) }
            }
            Objective.entries.forEach { objective ->
                Text(
                    "${objective.label}: ${objective.description}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        EvoCard(phenotype) {
            Text("Feedback and privacy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            ToggleRow("Collect explicit feedback", "Ratings, likes and pairwise preferences", settings.feedbackEnabled, viewModel::setFeedbackEnabled)
            ToggleRow(
                "Behavioural signals (off by default)",
                "Optional counters such as feature opens. Kept in memory for this session, never written to disk, never uploaded, never treated as satisfaction.",
                settings.behavioralEnabled,
                viewModel::setBehavioralEnabled,
            )
            Spacer(Modifier.height(spacing.s))
            Text(
                "EvoUI has no account, no network permission and no analytics. Genomes, ratings and history stay in this app's private storage until you delete them or export them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        EvoCard(phenotype) {
            Text("Maintenance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                OutlinedButton(onClick = { viewModel.resetEvolution() }) { Text("Reset evolution") }
                OutlinedButton(onClick = { viewModel.revertToDefault() }) { Text("Reference UI") }
            }
            Spacer(Modifier.height(spacing.s))
            Button(onClick = { viewModel.deletePersonalization() }) { Text("Delete all personalisation data") }
        }

        EvoCard(phenotype) {
            Text("About and attribution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            Text(
                "EvoUI 1.0.0 · an evolutionary, self-adaptive Android application.\n\n" +
                    "Architecture and evolutionary concepts were informed by NanoPond " +
                    "(https://github.com/ppareit/NanoPond), Copyright (C) Pieter Pareit, " +
                    "released under GPL-3.0. EvoUI contains no NanoPond source code, no " +
                    "NanoPond virtual machine and no NanoPond artwork; the artificial-life " +
                    "engine is documented as an isolated reference in docs/NANOPOND_AUDIT.md.\n\n" +
                    "EvoUI itself is distributed under GPL-3.0. See LICENSE and " +
                    "THIRD_PARTY_NOTICES.md for the full provenance audit.",
                style = MaterialTheme.typography.bodySmall,
            )
            HorizontalDivider(Modifier.padding(vertical = spacing.s))
            Text(
                "Population ${settings.populationSize} · mutation ${"%.2f".format(settings.mutationRate)} · seed ${settings.seed} · schema v1",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(spacing.l))
    }
}

@Composable
private fun WeightSlider(label: String, value: Double, onChange: (Double) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.fillMaxWidth(0.42f), style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toDouble()) },
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
        )
        Text("%.2f".format(value), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ToggleRow(label: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}