package dev.evoui.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeCodec
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.components.EvoCard
import dev.evoui.ui.components.SectionHeader
import dev.evoui.ui.theme.LocalEvoSpacing

/** Visual genome browser: every gene, its value, and the mutations that produced it. */
@Composable
fun InspectorScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    val individuals = state.population?.individuals?.sortedByDescending { it.scalar }.orEmpty()
    var selectedId by remember { mutableStateOf(state.championId) }
    val selected = individuals.firstOrNull { it.id == selectedId } ?: individuals.firstOrNull()
    val genome = selected?.genome ?: state.activeGenome
    val resolved = PhenotypeResolver.resolve(genome)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.m),
    ) {
        SectionHeader("Genetic inspector", "Genome ${GenomeCodec.hash(genome).take(12)}…")

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            individuals.take(6).forEach { individual ->
                FilterChip(
                    selected = individual.id == selected?.id,
                    onClick = { selectedId = individual.id },
                    label = { Text(individual.shortId.take(4)) },
                )
            }
        }

        if (selected != null) {
            EvoCard(phenotype) {
                Text("Individual", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("id ${selected.shortId} · generation ${selected.generation} · origin ${selected.origin.name.lowercase()}",
                    style = MaterialTheme.typography.bodySmall)
                Text("fitness ${"%.4f".format(selected.scalar)}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "parents: ${selected.parents.joinToString(", ") { it.take(8) }.ifEmpty { "none (seed)" }}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        EvoCard(phenotype) {
            Text("Palette", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                listOf(
                    "primary" to resolved.palette.primary,
                    "secondary" to resolved.palette.secondary,
                    "tertiary" to resolved.palette.tertiary,
                    "surface" to resolved.palette.surface,
                    "background" to resolved.palette.background,
                ).forEach { (label, color) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(color)),
                        )
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(spacing.s))
            Text(
                "contrast text/background ${"%.2f".format(resolved.contrast.textOnBackground)} · secondary ${"%.2f".format(resolved.contrast.secondaryTextOnSurface)} · WCAG AA ${if (resolved.contrast.passesWcagAA) "pass" else "fail"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        EvoCard(phenotype) {
            Text("Genes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            GeneRow("typography.family", genome.typography.family.name)
            GeneRow("typography.scale", "%.2f".format(genome.typography.scale))
            GeneRow("typography.weight", genome.typography.weight.name)
            GeneRow("typography.lineHeight", "%.2f".format(genome.typography.lineHeight))
            GeneRow("typography.letterSpacing", "%.3f".format(genome.typography.letterSpacing))
            GeneRow("typography.heading", genome.typography.heading.name)
            HorizontalDivider()
            GeneRow("palette.hue", "%.0f°".format(genome.palette.hue))
            GeneRow("palette.chroma", "%.2f".format(genome.palette.chroma))
            GeneRow("palette.harmony", genome.palette.harmony.name)
            GeneRow("palette.dark", genome.palette.dark.toString())
            GeneRow("palette.neutralTint", "%.2f".format(genome.palette.neutralTint))
            HorizontalDivider()
            GeneRow("layout.density", genome.layout.density.name)
            GeneRow("layout.cornerRadius", "%.0f dp".format(genome.layout.cornerRadius))
            GeneRow("layout.elevation", "%.1f dp".format(genome.layout.elevation))
            GeneRow("layout.cardStyle", genome.layout.cardStyle.name)
            GeneRow("layout.gridColumns", genome.layout.gridColumns.toString())
            GeneRow("layout.spacingScale", "%.2f".format(genome.layout.spacingScale))
            HorizontalDivider()
            GeneRow("navigation.style", genome.navigation.style.name)
            GeneRow("navigation.labels", genome.navigation.showLabels.toString())
            GeneRow("navigation.icons", genome.navigation.iconStyle.name)
            GeneRow("navigation.order", genome.navigation.order.joinToString(" → "))
            HorizontalDivider()
            GeneRow("motion.enabled", genome.motion.animationsEnabled.toString())
            GeneRow("motion.durationScale", "%.2f".format(genome.motion.durationScale))
            GeneRow("motion.transition", genome.motion.transition.name)
            GeneRow("motion.haptics", genome.motion.haptics.toString())
            HorizontalDivider()
            GeneRow("features.enabled", genome.features.enabled.joinToString(", "))
            GeneRow("dashboard.widgets", genome.dashboard.widgets.joinToString(", "))
            GeneRow("dashboard.layout", genome.dashboard.layout.name)
            GeneRow("schema", genome.schema.toString())
        }

        EvoCard(phenotype) {
            Text("Mutation history", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val mutations = selected?.mutations.orEmpty()
            if (mutations.isEmpty()) {
                Text("This individual was carried over without mutation (elite) or is a seed.",
                    style = MaterialTheme.typography.bodySmall)
            } else {
                mutations.forEach { record ->
                    Text(
                        "${record.block}.${record.field}: ${record.before} → ${record.after}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        }

        EvoCard(phenotype) {
            Text("Lineage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val lineage = buildList {
                var cursor = selected
                var depth = 0
                while (cursor != null && depth < 6) {
                    add(cursor)
                    val parentId = cursor.parents.firstOrNull()
                    cursor = individuals.firstOrNull { it.id == parentId }
                    depth++
                }
            }
            lineage.forEachIndexed { index, individual ->
                Text(
                    "${"  ".repeat(index)}${individual.shortId} · gen ${individual.generation} · ${individual.origin.name.lowercase()}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.height(spacing.l))
    }
}

@Composable
private fun GeneRow(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}