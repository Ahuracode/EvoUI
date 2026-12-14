package dev.evoui.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import dev.evoui.evolution.engine.Individual
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.components.EvoCard
import dev.evoui.ui.components.GenomePreview
import dev.evoui.ui.components.SectionHeader
import dev.evoui.ui.fa
import dev.evoui.ui.theme.LocalEvoSpacing
import dev.evoui.data.Reaction

/**
 * The Laboratory is where the user meets the candidates: preview, rate, compare, apply.
 * It is the only place where a genome becomes the live interface when manual approval is
 * enabled.
 */
@Composable
fun LabScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    var mode by remember { mutableStateOf(0) }
    var ratingTarget by remember { mutableStateOf<Individual?>(null) }
    var left by remember { mutableStateOf<Individual?>(null) }
    var right by remember { mutableStateOf<Individual?>(null) }

    val candidates = state.population?.individuals?.sortedByDescending { it.scalar }.orEmpty()

    Column(Modifier.fillMaxSize().padding(spacing.m)) {
        SectionHeader(
            "آزمایشگاه تکامل",
            "نسل ${state.generation} · ${candidates.size} نامزد · تأیید دستی ${if (state.settings.requireApproval) "روشن" else "خاموش"}",
        )

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("نامزدها", "مقایسه").forEachIndexed { index, label ->
                SegmentedButton(
                    selected = mode == index,
                    onClick = { mode = index },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(spacing.m))

        if (mode == 0) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
                items(candidates, key = { it.id }) { individual ->
                    CandidateCard(
                        individual = individual,
                        phenotype = phenotype,
                        isActive = individual.genome == state.activeGenome,
                        onRate = { ratingTarget = individual },
                        onLike = { viewModel.react(individual.id, Reaction.LIKE) },
                        onDislike = { viewModel.react(individual.id, Reaction.DISLIKE) },
                        onReject = { viewModel.react(individual.id, Reaction.REJECT) },
                        onApply = { viewModel.applyCandidate(individual) },
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(
                    "دو نامزد را انتخاب کنید، کنار هم ببینید و آن را که بیشتر می‌پسندید برگزینید. " +
                        "این انتخاب به‌صورت یک برد جفتی به مرحلهٔ گزینش برمی‌گردد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(spacing.s))
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                    CandidatePicker(candidates, left, Modifier.weight(1f)) { left = it }
                    CandidatePicker(candidates, right, Modifier.weight(1f)) { right = it }
                }
                Spacer(Modifier.height(spacing.m))
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                    left?.let { candidate ->
                        Column(Modifier.weight(1f)) {
                            GenomePreview(PhenotypeResolver.resolve(candidate.genome), height = 220.dp)
                            Spacer(Modifier.height(spacing.xs))
                            Text(candidate.shortId, style = MaterialTheme.typography.labelMedium)
                            Button(
                                onClick = { right?.let { viewModel.compare(candidate, it) } },
                                enabled = right != null,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("این را ترجیح می‌دهم") }
                        }
                    }
                    right?.let { candidate ->
                        Column(Modifier.weight(1f)) {
                            GenomePreview(PhenotypeResolver.resolve(candidate.genome), height = 220.dp)
                            Spacer(Modifier.height(spacing.xs))
                            Text(candidate.shortId, style = MaterialTheme.typography.labelMedium)
                            Button(
                                onClick = { left?.let { viewModel.compare(candidate, it) } },
                                enabled = left != null,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("این را ترجیح می‌دهم") }
                        }
                    }
                }
                Spacer(Modifier.height(spacing.m))
                Text(
                    "ترجیح‌های جفتی بر پایهٔ هش ژنوم جمع می‌شوند و پس از راه‌اندازی دوباره باقی می‌مانند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    ratingTarget?.let { individual ->
        RatingDialog(
            individual = individual,
            onDismiss = { ratingTarget = null },
            onSubmit = { property, score ->
                viewModel.rate(individual.id, property, score)
            },
        )
    }
}

@Composable
private fun CandidateCard(
    individual: Individual,
    phenotype: UiPhenotype,
    isActive: Boolean,
    onRate: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onReject: () -> Unit,
    onApply: () -> Unit,
) {
    val candidatePhenotype = PhenotypeResolver.resolve(individual.genome)
    EvoCard(phenotype) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    individual.shortId,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "${individual.origin.fa()} · تناسب ${"%.3f".format(individual.scalar)} · والدین ${individual.parents.joinToString { it.take(4) }.ifEmpty { "-" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isActive) {
                Text("فعال", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(LocalEvoSpacing.current.xs))
        GenomePreview(candidatePhenotype, height = 170.dp)
        Spacer(Modifier.height(LocalEvoSpacing.current.s))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${candidatePhenotype.typography.family.label} · ${if (candidatePhenotype.palette.dark) "تیره" else "روشن"} · رنگ ${individual.genome.palette.hue.toInt()}° · ${candidatePhenotype.navigation.style.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onLike) { Icon(Icons.Filled.ThumbUp, contentDescription = "پسندیدن") }
            IconButton(onClick = onDislike) { Icon(Icons.Filled.ThumbDown, contentDescription = "نپسندیدن") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(LocalEvoSpacing.current.s)) {
            FilledTonalButton(onClick = onRate) { Text("امتیاز") }
            OutlinedButton(onClick = onReject) { Text("رد") }
            Button(onClick = onApply, enabled = !isActive) { Text(if (isActive) "اعمال‌شده" else "استفاده از این") }
        }
    }
}

@Composable
private fun CandidatePicker(
    candidates: List<Individual>,
    selected: Individual?,
    modifier: Modifier = Modifier,
    onSelect: (Individual) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selected?.shortId ?: "انتخاب نامزد")
        }
        if (expanded) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)) {
                candidates.take(12).forEach { candidate ->
                    Text(
                        "${candidate.shortId} · ${"%.3f".format(candidate.scalar)}",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(candidate)
                                expanded = false
                            }
                            .padding(6.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(onClick = { expanded = false }) { Text("بستن") }
            }
        }
    }
}

@Composable
private fun RatingDialog(
    individual: Individual,
    onDismiss: () -> Unit,
    onSubmit: (UiProperty, Int) -> Unit,
) {
    var property by remember { mutableStateOf(UiProperty.OVERALL) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("امتیاز به ${individual.shortId}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("یک ویژگی را انتخاب کنید، سپس امتیاز ۱ (ضعیف) تا ۵ (عالی) بدهید.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                UiProperty.entries.forEach { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { property = item }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (property == item) MaterialTheme.colorScheme.primary else Color.Transparent),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(item.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("امتیاز برای ${property.label}", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { score ->
                        FilledTonalButton(
                            onClick = {
                                onSubmit(property, score)
                                onDismiss()
                            },
                            modifier = Modifier.size(48.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        ) { Text("$score") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } },
    )
}