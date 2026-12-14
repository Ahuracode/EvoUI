package dev.evoui.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.evoui.evolution.fitness.Objective
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.components.EvoCard
import dev.evoui.ui.components.FitnessSparkline
import dev.evoui.ui.components.GenomePreview
import dev.evoui.ui.components.SectionHeader
import dev.evoui.ui.components.StatTile
import dev.evoui.ui.theme.LocalEvoSpacing

@Composable
fun EvolutionScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    val champion = state.champion ?: state.population?.best
    val championPhenotype = champion?.let { PhenotypeResolver.resolve(it.genome) } ?: phenotype

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.m),
    ) {
        SectionHeader(
            "Evolution dashboard",
            "Generation ${state.generation} · population ${state.population?.individuals?.size ?: 0} · seed ${state.settings.seed}",
        )

        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s), modifier = Modifier.fillMaxWidth()) {
            StatTile("generation", state.generation.toString(), Modifier.weight(1f))
            StatTile("best", "%.3f".format(state.bestFitness), Modifier.weight(1f), emphasis = true)
            StatTile("average", "%.3f".format(state.averageFitness), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s), modifier = Modifier.fillMaxWidth()) {
            StatTile("diversity", "%.2f".format(state.diversity), Modifier.weight(1f))
            StatTile("mutation", "%.2f".format(state.mutationRate), Modifier.weight(1f))
            StatTile("ratings", "${state.feedback.values.sumOf { it.ratingCount }}", Modifier.weight(1f))
        }

        EvoCard(phenotype) {
            Text("Fitness over time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "best (solid) and population average (faint)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(spacing.s))
            FitnessSparkline(state.history.map { it.best }, state.history.map { it.average }, height = 120.dp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { viewModel.evolve() }, enabled = !state.isEvolving) {
                if (state.isEvolving) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(spacing.xs))
                }
                Text(if (state.isEvolving) "Working…" else "Evolve generation ${state.generation + 1}")
            }
            OutlinedButton(onClick = { viewModel.revertToDefault() }) { Text("Reference UI") }
        }

        EvoCard(phenotype) {
            Text("Champion genome", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                champion?.shortId ?: "none",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "origin ${champion?.origin?.name ?: "-"} · parents ${champion?.parents?.joinToString { it.take(6) } ?: "-"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(spacing.s))
            GenomePreview(championPhenotype, height = 190.dp)
        }

        EvoCard(phenotype) {
            Text("Objective breakdown", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val vector = champion?.fitness
            if (vector == null) {
                Text("No fitness yet", style = MaterialTheme.typography.bodySmall)
            } else {
                Objective.entries.forEach { objective ->
                    val value = vector[objective]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(objective.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text("%.3f".format(value), style = MaterialTheme.typography.labelMedium)
                    }
                    LinearProgressIndicator(
                        progress = { value.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    )
                }
            }
        }

        EvoCard(phenotype) {
            Text("Population", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            state.population?.individuals?.sortedByDescending { it.scalar }?.take(8)?.forEach { individual ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Spacer(
                        Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .then(Modifier)
                            .padding(0.dp),
                    )
                    Text(
                        individual.shortId,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (individual.id == champion?.id) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    Text(individual.origin.name.lowercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(spacing.s))
                    Text("%.3f".format(individual.scalar), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Text(
            "Everything on this screen is computed on this device. The next generation is drawn from the current " +
                "population using tournament selection, block crossover and validated mutation.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(spacing.l))
    }
}