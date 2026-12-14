package dev.evoui.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.evoui.evolution.engine.Individual
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.PondSampler
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.fa
import dev.evoui.ui.theme.LocalEvoSpacing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * «حوضچه»: نمایش زندهٔ جمعیت.
 *
 * هر موجود یک فرد واقعی از جمعیت است و ظاهرش از ژنوم همان فرد ساخته میشود:
 * رنگ از پالت، اندازه از تایپوگرافی، سرعت از ژن انیمیشن و چگالی. این صفحه شبیهسازی
 * تزئینی نیست؛ همان جمعیتی است که موتور تکاملی میسازد و انتخاب میکند.
 */
@Composable
fun PondScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    val palette = phenotype.palette
    val individuals = state.population?.individuals.orEmpty()
    val signature = individuals.joinToString(",") { it.id }
    val organisms = remember(signature) { PondSampler.sample(individuals) }
    val bestId = state.population?.best?.id

    var selectedId by remember { mutableStateOf<String?>(null) }
    var clock by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(organisms) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                if (dt > 0f) {
                    organisms.forEach { it.step(dt) }
                    clock += dt
                }
            }
        }
    }

    val selected = individuals.firstOrNull { it.id == selectedId }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(organisms) {
                    detectTapGestures { offset ->
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        val reference = min(width, height)
                        val hit = organisms.minByOrNull { organism ->
                            val dx = organism.x * width - offset.x
                            val dy = organism.y * height - offset.y
                            dx * dx + dy * dy
                        }
                        val hitRadius = (hit?.radius ?: 0f) * reference * 2.4f
                        val hitDistance = if (hit == null) Float.MAX_VALUE else {
                            val dx = hit.x * width - offset.x
                            val dy = hit.y * height - offset.y
                            dx * dx + dy * dy
                        }
                        if (hit != null && hitDistance <= hitRadius * hitRadius) {
                            selectedId = if (selectedId == hit.individual.id) null else hit.individual.id
                        } else {
                            selectedId = null
                        }
                    }
                },
        ) {
            val width = size.width
            val height = size.height
            val reference = min(width, height)
            val time = clock

            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(palette.background), Color(palette.surfaceVariant)),
                    start = Offset.Zero,
                    end = Offset(width, height),
                ),
            )

            // امواج ثابت حوضچه
            val rippleCount = 5
            repeat(rippleCount) { index ->
                val phase = index * 1.7f
                val cx = width * (0.2f + 0.6f * ((sin(phase) + 1f) / 2f))
                val cy = height * (0.15f + 0.7f * ((cos(phase * 1.3f) + 1f) / 2f))
                val radius = reference * (0.10f + 0.05f * index)
                drawCircle(
                    color = Color(palette.outline),
                    radius = radius + sin(time * 0.6f + phase) * reference * 0.006f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.5f),
                    alpha = 0.12f,
                )
            }

            organisms.forEach { organism ->
                val center = Offset(organism.x * width, organism.y * height)
                val base = organism.radius * reference
                val pulse = 1f + 0.06f * sin(time * 1.8f + organism.phase)
                val radius = base * pulse
                val color = Color(organism.colorArgb)

                drawCircle(color = color, radius = radius * 2.1f, center = center, alpha = 0.10f)
                drawCircle(color = color, radius = radius, center = center, alpha = 0.92f)
                drawCircle(
                    color = Color(palette.background),
                    radius = radius * 0.30f,
                    center = center,
                    alpha = 0.55f,
                )

                if (organism.individual.id == bestId) {
                    drawCircle(
                        color = Color(palette.tertiary),
                        radius = radius * 1.55f,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
                if (organism.individual.id == selectedId) {
                    drawCircle(
                        color = Color(palette.onBackground),
                        radius = radius * 1.9f,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
        }

        Column(Modifier.align(Alignment.TopStart).padding(spacing.m)) {
            Text(
                "حوضچهٔ تکامل",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "نسل ${state.generation} · ${individuals.size} موجود · بهترین ${"%.3f".format(state.bestFitness)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            "هر موجود یک ژنوم واقعی است: رنگ از پالت، اندازه از تایپوگرافی، سرعت از ژن انیمیشن.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = spacing.m, top = spacing.xl + spacing.l)
                .padding(end = spacing.xl),
        )

        if (selected != null) {
            SelectedOrganism(
                individual = selected,
                phenotype = phenotype,
                onApply = { viewModel.applyCandidate(selected) },
                onClose = { selectedId = null },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(spacing.m),
            )
        } else {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(spacing.m),
                horizontalArrangement = Arrangement.spacedBy(spacing.s),
            ) {
                OutlinedButton(
                    onClick = { viewModel.revertToDefault() },
                    modifier = Modifier.clip(RoundedCornerShape(50)),
                ) { Text("رابط مرجع") }
                Button(onClick = { viewModel.evolve() }, enabled = !state.isEvolving) {
                    Text(if (state.isEvolving) "در حال تکامل…" else "تکامل نسل ${state.generation + 1}")
                }
            }
        }
    }
}

@Composable
private fun SelectedOrganism(
    individual: Individual,
    phenotype: UiPhenotype,
    onApply: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val candidate = PhenotypeResolver.resolve(individual.genome)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(Modifier.padding(LocalEvoSpacing.current.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(14.dp)
                        .background(Color(candidate.palette.primary), RoundedCornerShape(50)),
                )
                Text(
                    "  ${individual.shortId}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "  ·  تناسب ${"%.3f".format(individual.scalar)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(LocalEvoSpacing.current.xs))
            Text(
                "خانواده ${candidate.typography.family.label} · رنگ ${individual.genome.palette.hue.toInt()}° · " +
                    (if (candidate.palette.dark) "تیره" else "روشن") +
                    " · ${candidate.navigation.style.label} · ${individual.origin.fa()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(LocalEvoSpacing.current.s))
            Row(horizontalArrangement = Arrangement.spacedBy(LocalEvoSpacing.current.s)) {
                Button(onClick = onApply) { Text("اعمال این رابط") }
                OutlinedButton(onClick = onClose) { Text("بستن") }
            }
        }
    }
}
