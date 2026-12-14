package dev.evoui.evolution.phenotype

import dev.evoui.evolution.engine.Individual
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * تبدیل جمعیت به «موجودهای» حوضچه.
 *
 * هر ویژگی بصری یک موجود از ژنوم همان فرد می‌آید: رنگ از پالت، اندازه از مقیاس
 * تایپوگرافی، سرعت از ژن انیمیشن و چگالی. موقعیت آغازین از هش ژنوم گرفته می‌شود،
 * بنابراین یک جمعیت همیشه همان حوضچه را می‌سازد. این کلاس هیچ وابستگی اندرویدی ندارد
 * و در تست‌های JVM قابل بررسی است.
 */
class PondOrganism(
    val individual: Individual,
    startX: Float,
    startY: Float,
    private val velocityX: Float,
    private val velocityY: Float,
    val radius: Float,
    val colorArgb: Int,
    val phase: Float,
) {
    var x: Float = startX
        private set
    var y: Float = startY
        private set

    /** حرکت روی یک چنبره: موجود از لبه بیرون می‌رود و از سوی دیگر برمی‌گردد. */
    fun step(dt: Float) {
        x += velocityX * dt
        y += velocityY * dt
        if (x < 0.04f) x += 0.92f
        if (x > 0.96f) x -= 0.92f
        if (y < 0.06f) y += 0.88f
        if (y > 0.94f) y -= 0.88f
    }
}

object PondSampler {

    fun sample(individuals: List<Individual>): List<PondOrganism> = individuals.map { individual ->
        val genome = individual.genome
        val seed = individual.id.hashCode()

        fun unit(salt: Int): Float {
            val mixed = (seed * 31 + salt * 2654435761L.toInt()).toLong()
            val value = (mixed xor (mixed ushr 16)).toInt()
            return (value and 0xFFFF).toFloat() / 0xFFFF.toFloat()
        }

        val angle = unit(1) * 2f * PI.toFloat()
        val typeScale = ((genome.typography.scale - 0.85) / 0.45).toFloat().coerceIn(0f, 1f)
        val densityFactor = genome.layout.density.spacingFactor.toFloat()
        val speed = (0.028f + 0.055f * unit(2)) * (0.7f + 0.3f * genome.motion.durationScale.toFloat()) / densityFactor

        PondOrganism(
            individual = individual,
            startX = 0.10f + 0.80f * unit(3),
            startY = 0.12f + 0.72f * unit(4),
            velocityX = cos(angle) * speed,
            velocityY = sin(angle) * speed,
            radius = 0.030f + 0.024f * typeScale,
            colorArgb = PhenotypeResolver.resolvePalette(genome).primary,
            phase = unit(5) * 2f * PI.toFloat(),
        )
    }

    /** پیشروی کل جمعیت برای یک گام زمانی؛ برای تست‌های قطعی و پیش‌نمایش. */
    fun advance(organisms: List<PondOrganism>, seconds: Float, steps: Int = 60) {
        if (steps <= 0) return
        val dt = seconds / steps
        repeat(steps) { organisms.forEach { it.step(dt) } }
    }
}