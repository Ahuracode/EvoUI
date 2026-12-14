package dev.evoui.ui

import dev.evoui.evolution.engine.Origin

/** نام فارسی خاستگاه یک فرد، برای نمایش در رابط کاربری. */
fun Origin.fa(): String = when (this) {
    Origin.SEED -> "بذری"
    Origin.MUTATION -> "جهش‌یافته"
    Origin.CROSSOVER -> "ترکیبی"
    Origin.ELITE -> "برگزیده"
    Origin.RESTORED -> "بازیابی‌شده"
}