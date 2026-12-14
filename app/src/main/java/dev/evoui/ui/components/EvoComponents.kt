package dev.evoui.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.evoui.evolution.genome.CardStyle
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.theme.LocalEvoSpacing
import kotlin.math.max
import kotlin.math.min

/** A card that follows the genome's card style: filled, outlined, elevated or flat. */
@Composable
fun EvoCard(
    phenotype: UiPhenotype,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(phenotype.shapes.cornerRadiusDp.dp)
    val elevation = phenotype.shapes.elevationDp.dp
    when (phenotype.shapes.cardStyle) {
        CardStyle.OUTLINED -> OutlinedCard(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) { Column(Modifier.padding(LocalEvoSpacing.current.m), content = content) }

        CardStyle.FLAT -> Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ) { Column(Modifier.padding(LocalEvoSpacing.current.m), content = content) }

        CardStyle.FILLED -> Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) { Column(Modifier.padding(LocalEvoSpacing.current.m), content = content) }

        CardStyle.ELEVATED -> Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        ) { Column(Modifier.padding(LocalEvoSpacing.current.m), content = content) }
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(LocalEvoSpacing.current.xs))
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, emphasis: Boolean = false) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(
                if (emphasis) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            )
            .padding(LocalEvoSpacing.current.s),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (emphasis) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (emphasis) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Fitness history. Two series: best (primary) and average (outline). */
@Composable
fun FitnessSparkline(
    best: List<Double>,
    average: List<Double>,
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val w = size.width
        val h = size.height
        drawLine(grid, Offset(0f, h), Offset(w, h), strokeWidth = 2f)
        if (best.size < 2) return@Canvas

        fun pathFor(values: List<Double>): Path {
            val path = Path()
            val minValue = min(values.min(), average.minOrNull() ?: values.min()) - 0.02
            val maxValue = max(values.max(), average.maxOrNull() ?: values.max()) + 0.02
            val range = (maxValue - minValue).coerceAtLeast(0.01)
            values.forEachIndexed { index, value ->
                val x = index.toFloat() / (values.size - 1) * w
                val y = (h - ((value - minValue) / range * h)).toFloat()
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            return path
        }

        if (average.size >= 2) {
            drawPath(pathFor(average), color = secondary.copy(alpha = 0.6f), style = Stroke(width = 4f))
        }
        drawPath(pathFor(best), color = primary, style = Stroke(width = 6f))
        // Mark the latest best value.
        val last = best.last()
        val minValue = min(best.min(), average.minOrNull() ?: best.min()) - 0.02
        val maxValue = max(best.max(), average.maxOrNull() ?: best.max()) + 0.02
        val range = (maxValue - minValue).coerceAtLeast(0.01)
        drawCircle(primary, radius = 7f, center = Offset(w, (h - ((last - minValue) / range * h)).toFloat()))
    }
}

/**
 * A compact, faithful rendering of a candidate phenotype.
 *
 * This is how the Laboratory shows what a genome would look like: the same palette,
 * corner radius, spacing and navigation arrangement the real application would use.
 */
@Composable
fun GenomePreview(phenotype: UiPhenotype, modifier: Modifier = Modifier, height: Dp = 180.dp) {
    val palette = phenotype.palette
    val spacing = (phenotype.shapes.spacing * 8).dp
    val radius = (phenotype.shapes.cornerRadiusDp * 0.6).dp
    Column(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape((phenotype.shapes.cornerRadiusDp).dp))
            .background(Color(palette.background))
            .border(1.dp, Color(palette.outline).copy(alpha = 0.3f), RoundedCornerShape(phenotype.shapes.cornerRadiusDp.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(palette.primary))
                .padding(horizontal = spacing, vertical = spacing / 2),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("EvoUI", color = Color(palette.onPrimary), style = MaterialTheme.typography.labelMedium)
            Text("نسل ${phenotype.widgets.size}", color = Color(palette.onPrimary).copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
        }
        Column(Modifier.padding(spacing), verticalArrangement = Arrangement.spacedBy(spacing / 2)) {
            Box(
                Modifier
                    .fillMaxWidth(0.6f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(radius))
                    .background(Color(palette.onBackground).copy(alpha = 0.8f)),
            )
            Box(
                Modifier
                    .fillMaxWidth(0.9f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(radius))
                    .background(Color(palette.onSurfaceVariant).copy(alpha = 0.5f)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing / 2)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(radius))
                        .background(Color(palette.primaryContainer)),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(radius))
                        .background(Color(palette.surfaceVariant)),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(palette.surface))
                .padding(horizontal = spacing, vertical = spacing / 2),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            phenotype.navigation.items.take(5).forEachIndexed { index, item ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(if (index == 0) palette.primary else palette.outline)),
                    )
                    if (phenotype.navigation.showLabels) {
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(palette.onSurfaceVariant),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}