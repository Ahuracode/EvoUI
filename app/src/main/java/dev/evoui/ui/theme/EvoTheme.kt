package dev.evoui.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.evoui.evolution.genome.FontFamilyKey
import dev.evoui.evolution.genome.HeadingTreatment
import dev.evoui.evolution.phenotype.ResolvedMotion
import dev.evoui.evolution.phenotype.ResolvedPalette
import dev.evoui.evolution.phenotype.UiPhenotype

/**
 * Density dependent spacing. Every screen reads spacing from here, never from hard-coded
 * dp values, which is what allows the genome to change visual rhythm at all.
 */
data class EvoSpacing(
    val xs: Dp,
    val s: Dp,
    val m: Dp,
    val l: Dp,
    val xl: Dp,
) {
    companion object {
        fun of(scale: Double): EvoSpacing {
            val factor = scale.coerceIn(0.7, 1.6).toFloat()
            return EvoSpacing(
                xs = (4 * factor).dp,
                s = (8 * factor).dp,
                m = (16 * factor).dp,
                l = (24 * factor).dp,
                xl = (32 * factor).dp,
            )
        }
    }
}

val LocalEvoSpacing = staticCompositionLocalOf { EvoSpacing.of(1.0) }
val LocalEvoMotion = staticCompositionLocalOf { ResolvedMotion(true, 1.0, dev.evoui.evolution.genome.Transition.FADE, true) }

/** Single adaptive theme. There is no second, "themed" app: this *is* the app's theme. */
@Composable
fun EvoTheme(phenotype: UiPhenotype, content: @Composable () -> Unit) {
    val palette = phenotype.palette
    val colorScheme = remember(palette) { palette.toColorScheme() }
    val typography = remember(phenotype.typography) { buildTypography(phenotype) }
    val shapes = remember(phenotype.shapes.cornerRadiusDp) {
        val radius = phenotype.shapes.cornerRadiusDp.dp
        val half = (phenotype.shapes.cornerRadiusDp / 2).dp
        Shapes(
            extraSmall = RoundedCornerShape(half),
            small = RoundedCornerShape(half + 2.dp),
            medium = RoundedCornerShape(radius),
            large = RoundedCornerShape(radius + 4.dp),
            extraLarge = RoundedCornerShape(radius + 8.dp),
        )
    }
    val spacing = remember(phenotype.shapes.spacing) { EvoSpacing.of(phenotype.shapes.spacing) }

    CompositionLocalProvider(
        LocalEvoSpacing provides spacing,
        LocalEvoMotion provides phenotype.motion,
        // رابط کاربری فارسی است، پس جهت چیدمان راستبهچپ تثبیت میشود؛ این کار
        // آینهسازی ناوبری و آیکونها را مستقل از زبان دستگاه تضمین میکند.
        LocalLayoutDirection provides LayoutDirection.Rtl,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}

fun ResolvedPalette.toColorScheme(): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(primary),
        onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer),
        onPrimaryContainer = Color(onPrimaryContainer),
        secondary = Color(secondary),
        onSecondary = Color(onSecondary),
        tertiary = Color(tertiary),
        background = Color(background),
        onBackground = Color(onBackground),
        surface = Color(surface),
        onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant),
        onSurfaceVariant = Color(onSurfaceVariant),
        outline = Color(outline),
        error = Color(error),
        onError = Color(onError),
        inverseSurface = Color(onSurface),
        inverseOnSurface = Color(surface),
    )
}

private fun fontFamilyFor(key: FontFamilyKey): FontFamily = when (key) {
    FontFamilyKey.SANS -> FontFamily.SansSerif
    FontFamilyKey.SERIF -> FontFamily.Serif
    FontFamilyKey.MONO -> FontFamily.Monospace
    // Rounded and Condensed are approximated with the platform sans family: EvoUI ships
    // no downloaded fonts, so the APK stays small and offline-first.
    FontFamilyKey.ROUNDED -> FontFamily.SansSerif
    FontFamilyKey.CONDENSED -> FontFamily.SansSerif
}

internal fun buildTypography(phenotype: UiPhenotype): Typography {
    val base = Typography()
    val family = fontFamilyFor(phenotype.typography.family)
    val weight = FontWeight(phenotype.typography.weight.materialWeight)
    val scale = phenotype.typography.scale.toFloat()
    val lineHeightFactor = phenotype.typography.lineHeight.toFloat()
    val spacing = phenotype.typography.letterSpacing.toFloat()

    fun TextStyle.evo(emphasis: Float = 1f): TextStyle = copy(
        fontFamily = family,
        fontWeight = weight,
        fontSize = fontSize * scale * emphasis,
        lineHeight = (fontSize.value * lineHeightFactor * scale * emphasis).sp,
        letterSpacing = (fontSize.value * spacing).sp,
    )

    val headingEmphasis = when (phenotype.typography.heading) {
        HeadingTreatment.EMPHASISED -> 1.08f
        HeadingTreatment.STANDARD -> 1.0f
        HeadingTreatment.COMPACT -> 0.92f
    }

    return base.copy(
        displayLarge = base.displayLarge.evo(headingEmphasis),
        displayMedium = base.displayMedium.evo(headingEmphasis),
        displaySmall = base.displaySmall.evo(headingEmphasis),
        headlineLarge = base.headlineLarge.evo(headingEmphasis),
        headlineMedium = base.headlineMedium.evo(headingEmphasis),
        headlineSmall = base.headlineSmall.evo(headingEmphasis),
        titleLarge = base.titleLarge.evo(),
        titleMedium = base.titleMedium.evo(),
        titleSmall = base.titleSmall.evo(),
        bodyLarge = base.bodyLarge.evo(),
        bodyMedium = base.bodyMedium.evo(),
        bodySmall = base.bodySmall.evo(),
        labelLarge = base.labelLarge.evo(),
        labelMedium = base.labelMedium.evo(),
        labelSmall = base.labelSmall.evo(),
    )
}