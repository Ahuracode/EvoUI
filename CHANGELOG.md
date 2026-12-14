# Changelog

## 1.1.0 — Persian UI and the pond

* رابط کاربری کامل فارسی و راستبهچپ: همهٔ صفحهها، برچسبهای ناوبری، ویژگیها، ویجتها،
  اهداف تناسب و پیامهای وضعیت ترجمه شدهاند و `EvoTheme` جهت چیدمان را RTL تثبیت میکند.
* صفحهٔ «حوضچه»: نمایش زندهٔ جمعیت روی Canvas کامپوز؛ هر موجود از ژنوم خودش ساخته میشود
  (رنگ از پالت، اندازه از مقیاس تایپوگرافی، سرعت از ژن انیمیشن)، قابل لمس برای دیدن و اعمال.
* `PondSampler` در ماژول تکاملی: تبدیل قطعی جمعیت به موجودها، قابل تست روی JVM.
* نسخه ۱.۱.۰، versionCode 2؛ انتشار خودکار v1.1.0 و v1.1.0-arm64-v8a در GitHub Releases.


## 1.0.0 — EvoUI

First complete, runnable implementation.

### Evolutionary engine (`:evolution`, pure Kotlin)

* Structured, serialisable UI genome with seven gene blocks; canonical JSON and SHA-256 identity.
* Validator with hard constraints (bounds, known identifiers, required capabilities, WCAG AA contrast,
  navigation size) and a deterministic repair pass.
* Safe mutator (typed, bounded edits; rejected mutations roll back) and block/order crossover.
* Multi-objective fitness over satisfaction, accessibility, usability, efficiency, consistency and
  novelty, with configurable normalised weights.
* Genetic algorithm with tournament selection, elitism, stagnation-triggered adaptive mutation,
  diversity-aware acceleration and a diversity floor.
* Seeded xorshift64* PRNG, deterministic tie-breaking, reproducible generations.
* Genomic distance, diversity metrics, Pareto helpers.

### Application (`:app`)

* Jetpack Compose Material 3 application with a fully data-driven theme, navigation shell and dashboard.
* Adaptive shell: bottom bar, rail, drawer or tabs, promotional rail on wide windows.
* Evolution dashboard, laboratory (preview, rate, like/dislike/reject, pairwise compare, apply),
  genetic inspector (genes, palette, contrast, mutation log, lineage), history with restore and
  JSON export/import, settings with weights and privacy controls.
* Functional Notes, Tasks and Focus screens backed by Room; offline, no account, no network permission.
* Room persistence of generations (full population snapshots), feedback, comparisons, notes and tasks;
  DataStore preferences; last-known-good genome and crash recovery.
* Manual approval vs. automatic adaptation; reference-UI fallback; data deletion.

### Tests and documentation

* 51 JVM tests (47 engine + 4 app), including performance budgets and an
  identical-seed/different-feedback divergence test.
* Instrumented Compose tests for rendering and RTL (compile-verified, device-run pending).
* Architecture, evolution, audit, testing and provenance documentation; CI workflow.
* Debug APK builds successfully with AGP 8.7.3 / Kotlin 2.0.21 / compileSdk 35.