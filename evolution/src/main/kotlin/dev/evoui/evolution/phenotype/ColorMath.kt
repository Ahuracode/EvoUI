package dev.evoui.evolution.phenotype

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Platform independent colour maths.
 *
 * The evolutionary core must be testable on a plain JVM, so it cannot use
 * `android.graphics.Color`. Every colour is therefore represented as a packed
 * 0xAARRGGBB [Int], exactly the format `androidx.compose.ui.graphics.Color(Int)` accepts.
 */
object ColorMath {

    fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or
            (red.coerceIn(0, 255) shl 16) or
            (green.coerceIn(0, 255) shl 8) or
            blue.coerceIn(0, 255)

    fun alpha(color: Int): Int = (color ushr 24) and 0xFF
    fun red(color: Int): Int = (color ushr 16) and 0xFF
    fun green(color: Int): Int = (color ushr 8) and 0xFF
    fun blue(color: Int): Int = color and 0xFF

    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** Blends [foreground] over [background] using the foreground alpha channel. */
    fun composite(foreground: Int, background: Int): Int {
        val a = alpha(foreground) / 255.0
        if (a >= 1.0) return foreground
        fun mix(f: Int, b: Int) = (f * a + b * (1 - a)).roundToInt()
        return argb(255, mix(red(foreground), red(background)), mix(green(foreground), green(background)), mix(blue(foreground), blue(background)))
    }

    /** HSL (h in degrees, s/l in 0..1) to packed ARGB. */
    fun hslToArgb(hue: Double, saturation: Double, lightness: Double): Int {
        val h = ((hue % 360.0) + 360.0) % 360.0
        val s = saturation.coerceIn(0.0, 1.0)
        val l = lightness.coerceIn(0.0, 1.0)
        if (s == 0.0) {
            val v = (l * 255).roundToInt()
            return argb(255, v, v, v)
        }
        val c = (1 - abs(2 * l - 1)) * s
        val x = c * (1 - abs((h / 60.0) % 2 - 1))
        val m = l - c / 2
        val (r1, g1, b1) = when (h.toInt() / 60) {
            0 -> Triple(c, x, 0.0)
            1 -> Triple(x, c, 0.0)
            2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c)
            4 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        return argb(
            255,
            ((r1 + m) * 255).roundToInt(),
            ((g1 + m) * 255).roundToInt(),
            ((b1 + m) * 255).roundToInt(),
        )
    }

    /** Relative luminance per WCAG 2.1. */
    fun relativeLuminance(color: Int): Double {
        fun channel(value: Int): Double {
            val v = value / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(red(color)) + 0.7152 * channel(green(color)) + 0.0722 * channel(blue(color))
    }

    /** WCAG contrast ratio, always >= 1.0. */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = max(la, lb)
        val darker = min(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** Picks black or white, whichever reaches the better contrast on [background]. */
    fun readableOn(background: Int): Int {
        val dark = argb(255, 0x11, 0x12, 0x14)
        val light = argb(255, 0xFF, 0xFF, 0xFF)
        return if (contrastRatio(light, background) >= contrastRatio(dark, background)) light else dark
    }

    /** Hue in degrees of a packed ARGB colour. */
    fun hueOf(color: Int): Double {
        val r = red(color) / 255.0
        val g = green(color) / 255.0
        val b = blue(color) / 255.0
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        if (delta == 0.0) return 0.0
        val hue = when (maxC) {
            r -> 60 * (((g - b) / delta) % 6)
            g -> 60 * (((b - r) / delta) + 2)
            else -> 60 * (((r - g) / delta) + 4)
        }
        return (hue + 360) % 360
    }
}