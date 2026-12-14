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
        SectionHeader("ترجیحات", "همه‌چیز محلی و مخصوص همین نصب است")

        EvoCard(phenotype) {
            Text("تکامل", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            Text("اندازهٔ جمعیت: ${settings.populationSize}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = settings.populationSize.toFloat(),
                onValueChange = { viewModel.setPopulationSize(it.toInt()) },
                valueRange = 6f..48f,
                steps = 41,
            )
            Text("نرخ پایهٔ جهش: ${"%.2f".format(settings.mutationRate)}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = settings.mutationRate.toFloat(),
                onValueChange = { viewModel.setMutationRate(it.toDouble()) },
                valueRange = 0.02f..0.8f,
            )
            ToggleRow(
                "سازگاری خودکار",
                "در هر نشست، یک نسل تکامل پیدا کند",
                settings.autoEvolve,
                viewModel::setAutoEvolve,
            )
            ToggleRow(
                "تأیید دستی",
                "ژنوم‌های تازه در آزمایشگاه پیشنهاد می‌شوند و فقط با پذیرش شما اعمال می‌گردند",
                settings.requireApproval,
                viewModel::setRequireApproval,
            )
        }

        EvoCard(phenotype) {
            Text("وزن اهداف تناسب", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "وزن‌ها نرمال می‌شوند، پس فقط نسبت آن‌ها مهم است.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(spacing.s))
            WeightSlider("رضایت", settings.weights.satisfaction) { value ->
                viewModel.setWeight { it.copy(satisfaction = value) }
            }
            WeightSlider("دسترس‌پذیری", settings.weights.accessibility) { value ->
                viewModel.setWeight { it.copy(accessibility = value) }
            }
            WeightSlider("کاربردپذیری", settings.weights.usability) { value ->
                viewModel.setWeight { it.copy(usability = value) }
            }
            WeightSlider("کارایی", settings.weights.efficiency) { value ->
                viewModel.setWeight { it.copy(efficiency = value) }
            }
            WeightSlider("انسجام", settings.weights.consistency) { value ->
                viewModel.setWeight { it.copy(consistency = value) }
            }
            WeightSlider("نوآوری", settings.weights.novelty) { value ->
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
            Text("بازخورد و حریم خصوصی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            ToggleRow("جمع‌آوری بازخورد صریح", "امتیازها، پسندیدن‌ها و ترجیح‌های جفتی", settings.feedbackEnabled, viewModel::setFeedbackEnabled)
            ToggleRow(
                "سیگنال‌های رفتاری (به‌طور پیش‌فرض خاموش)",
                "شمارنده‌های اختیاری مثل بازشدن ویژگی‌ها. فقط در حافظهٔ همین نشست می‌مانند، ذخیره یا ارسال نمی‌شوند و هرگز معادل رضایت نیستند.",
                settings.behavioralEnabled,
                viewModel::setBehavioralEnabled,
            )
            Spacer(Modifier.height(spacing.s))
            Text(
                "EvoUI حساب کاربری، مجوز اینترنت و هیچ ابزار تحلیلی ندارد. ژنوم‌ها، امتیازها و تاریخچه تا زمانی که حذف یا برون‌بری کنید در حافظهٔ خصوصی برنامه می‌مانند.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        EvoCard(phenotype) {
            Text("نگهداری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                OutlinedButton(onClick = { viewModel.resetEvolution() }) { Text("بازنشانی تکامل") }
                OutlinedButton(onClick = { viewModel.revertToDefault() }) { Text("رابط مرجع") }
            }
            Spacer(Modifier.height(spacing.s))
            Button(onClick = { viewModel.deletePersonalization() }) { Text("حذف همهٔ داده‌های شخصی‌سازی") }
        }

        EvoCard(phenotype) {
            Text("درباره و انتساب", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(spacing.s))
            Text(
                "EvoUI 1.0.0 · یک اپلیکیشن اندرویدی تکاملی و خودسازگار.\n\n" +
                    "معماری و مفاهیم تکاملی با مطالعهٔ NanoPond " +
                    "(https://github.com/ppareit/NanoPond) اثر Pieter Pareit و با مجوز " +
                    "GPL-3.0 شکل گرفته است. EvoUI هیچ کد، هیچ ماشین مجازی و هیچ اثر هنری از " +
                    "NanoPond ندارد؛ موتور زندگی مصنوعی به‌عنوان مرجع جداگانه در " +
                    "docs/NANOPOND_AUDIT.md مستند شده است.\n\n" +
                    "خود EvoUI نیز زیر مجوز GPL-3.0 منتشر می‌شود. برای جزئیات به LICENSE و " +
                    "THIRD_PARTY_NOTICES.md مراجعه کنید.",
                style = MaterialTheme.typography.bodySmall,
            )
            HorizontalDivider(Modifier.padding(vertical = spacing.s))
            Text(
                "جمعیت ${settings.populationSize} · جهش ${"%.2f".format(settings.mutationRate)} · بذر ${settings.seed} · طرح‌وارهٔ v1",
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