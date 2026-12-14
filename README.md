# EvoUI

[![Android CI](https://github.com/Ahuracode/EvoUI/actions/workflows/android.yml/badge.svg)](https://github.com/Ahuracode/EvoUI/actions/workflows/android.yml)

**An evolutionary, self-adaptive Android application.** Two phones with the same APK end up with different interfaces, because the interface itself is a genome and it evolves from each user's feedback.

EvoUI is not a theme picker and not a simulation of evolution. It runs a real genetic algorithm over a structured, validated UI genome and renders the winning phenotype with Jetpack Compose. Every generation is persisted, every mutation is auditable, and every candidate is checked before it is allowed on screen.

```
Generation 0   Sans · blue · bottom bar · elevated cards · 1 column
Generation 3   Serif · teal · rail · outlined cards · 2 columns · Focus enabled
Generation 7   Mono · amber · tabs · flat cards · compact · Search enabled
```

Those rows are produced by the engine, not by a hard-coded script: they are three samples from a run whose seed and ratings are recorded.

## Download and install

GitHub Actions builds this repository on every push and attaches the APK to the release:

**[Download EvoUI-debug.apk](https://github.com/Ahuracode/EvoUI/releases/latest/download/EvoUI-debug.apk)** (18 MB, `dev.evoui.debug`, minSdk 26, version 1.1.0)

For modern phones there is an explicitly labelled arm64 build:
**[EvoUI-arm64-v8a.apk](https://github.com/Ahuracode/EvoUI/releases/latest/download/EvoUI-arm64-v8a.apk)**.
The only native code in the app is two small AndroidX support libraries used by Compose path rendering
and DataStore's shared counter (about 17 KB in total). The arm64 artefact ships just the
`lib/arm64-v8a` slice, so it is the right download for modern phones; `EvoUI-debug.apk` is the
universal build and also carries `armeabi-v7a`, `x86` and `x86_64` slices.

* Open the file on the phone and allow installation from this source, or
* `adb install -r EvoUI-debug.apk`

Nothing needs to be installed on your computer to get the APK: the build runs on GitHub's runners
([workflow](.github/workflows/android.yml), [runs](https://github.com/Ahuracode/EvoUI/actions)). The same
APK is also available as a workflow artifact (`evoui-debug-apk`) for 90 days per run. The debug build is
signed with the CI debug key, so uninstall an earlier debug build if Android refuses to update it.

---

## What is in the box

| Capability | Where |
|---|---|
| Structured genotype (typography, palette, layout, navigation, motion, features, dashboard) | `evolution/.../genome/Genome.kt` |
| Genotype → phenotype resolver (pure, JVM testable) | `evolution/.../phenotype/PhenotypeResolver.kt` |
| Validation, repair and safe mutation | `evolution/.../genome/GenomeValidator.kt`, `GenomeMutator.kt` |
| Genetic algorithm (tournament selection, elitism, block crossover, adaptive mutation) | `evolution/.../engine/EvolutionEngine.kt` |
| Multi-objective fitness (satisfaction, accessibility, usability, efficiency, consistency, novelty) | `evolution/.../fitness/FitnessEvaluator.kt` |
| Adaptive Compose theme, navigation shell and screens (Persian, RTL-first) | `app/.../ui/` |
| Pond renderer (genome → organism) | `evolution/.../phenotype/PondSampler.kt`, `PondScreen.kt` |
| Evolution dashboard, laboratory, genetic inspector, history | `app/.../ui/screens/` |
| Room persistence, DataStore preferences, crash recovery | `app/.../data/` |
| 52 JVM tests and instrumented rendering tests | `evolution/src/test`, `app/src/test`, `app/src/androidTest` |

## Screens

* **Home** – the adaptive dashboard. Widgets, their order, the column count and even the navigation style come from the active genome.
* **Pond (حوضچه)** – a live environment where every individual of the population is an organism: colour from its palette, size from its type scale, speed from its motion gene. Tap one to inspect and apply it. It is the same population the engine selects from, not a decorative simulation.
* **Evolution dashboard** – generation, population, best/average fitness, diversity, mutation rate, objective breakdown, fitness history.
* **Laboratory** – preview candidates, rate individual properties, like/dislike/reject, compare two candidates side by side, apply one.
* **Genetic inspector** – every gene and its value, mutation log, parents, lineage chain, contrast measurements.
* **History** – all generations with their metrics, one-tap restore, JSON export/import.
* **Notes, Tasks, Focus** – the functional content of the app (Room-backed, offline).
* **Settings** – population size, mutation rate, approval mode, fitness weights, privacy switches, data deletion.

## Build and run

Requirements: JDK 17, Android SDK 35.

```bash
./gradlew :evolution:test          # fast, no device needed (48 tests)
./gradlew :app:testDebugUnitTest   # repository/aggregation tests
./gradlew :app:assembleDebug       # produces app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:connectedDebugAndroidTest   # requires a device/emulator
```

Install with `adb install -r app/build/outputs/apk/debug/app-debug.apk`, or open the project in Android Studio.

First launch: generation 0 is bootstrapped on the device (18 genomes). Tap **Evolve now** on Home, rate candidates in the Laboratory, and watch the champion change. To see divergence between installations, clear app data and repeat with different ratings.

## Phenotype snapshots

These panels are drawn from real `UiPhenotype` values produced by the engine (not emulator screenshots): the
reference generation 0, and two runs that evolved toward opposite tastes. Regenerate them with
`./gradlew :evolution:test --tests "*PhenotypeSnapshotTest*" -Devoui.snapshots=true`.

![Phenotype comparison](docs/screenshots/phenotype-comparison.png)

The pond, drawn from the same `PondSampler` the app uses (24 genomes, generation 4):

![Pond preview](docs/screenshots/pond-preview.png)

## Architecture at a glance

```
┌────────────────────────────── app (Android) ─────────────────────────────┐
│  Compose UI ── UiPhenotype ── EvoTheme / EvoShell / screens               │
│         ▲                                      │                          │
│         │ StateFlow                            │ feedback, apply, restore │
│  EvoViewModel ────────────── EvolutionRepository ── Room + DataStore      │
└──────────────────────────────────┬───────────────────────────────────────┘
                                   │ pure Kotlin calls (Dispatchers.Default)
┌──────────────────────────────────▼──────────── evolution (JVM) ───────────┐
│ Genome · GenomeCodec · GenomeValidator · GenomeMutator · GenomeCrossover  │
│ FitnessEvaluator · EvolutionEngine · Population · EvoRandom (seeded)      │
│ PhenotypeResolver · ColorMath  (no Android imports at all)                │
└───────────────────────────────────────────────────────────────────────────┘
```

The evolutionary engine has **no Android dependency** and is tested on a plain JVM. The Compose layer contains no genetic logic; it only consumes `UiPhenotype`.

## How a generation is produced

1. Score every individual with the multi-objective evaluator (explicit ratings dominate, structural quality and novelty keep the population healthy).
2. Sort; copy the elites unchanged.
3. Breed children: tournament selection → block crossover (85%) → safe mutation (adaptive, 6–50% per gene block).
4. Normalise and validate every child; reject unsafe genomes and fall back to a mutated parent.
5. Re-score the new population (novelty is measured against the new gene pool).
6. Persist the generation, update statistics and the next mutation rate.

Details, formulas and every configurable parameter are documented in [docs/EVOLUTION.md](docs/EVOLUTION.md).

## Safety and privacy

* Every genome is validated before rendering: bounded numeric genes, known feature/widget/destination identifiers, required capabilities, WCAG AA contrast, sane navigation size.
* Mutations are repaired, never executed. A genome cannot contain code or reference a capability the app does not ship.
* The last known good genome is stored separately; on start-up an invalid or unrenderable genome falls back to the champion, then to the hand-written reference genome.
* No internet permission, no account, no analytics. Genomes, ratings and history stay in app-private storage until deleted or explicitly exported.

## Documentation

* [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) – modules, data flow, persistence, threading, extension points
* [docs/EVOLUTION.md](docs/EVOLUTION.md) – operators, fitness model, parameters, reproducibility
* [docs/NANOPOND_AUDIT.md](docs/NANOPOND_AUDIT.md) – audit of the foundation repository and the reuse decision
* [docs/TESTING.md](docs/TESTING.md) – test strategy, coverage and how to run everything
* [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) – licence and provenance audit

## Status

Working debug APK 1.1.0, 52 JVM tests green (plus instrumented tests that need a device). The evolutionary engine, persistence, feedback loop and all screens are implemented. Known limitations and next steps are listed at the end of [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Licence

GPL-3.0. EvoUI reuses no NanoPond source code or artwork; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the full audit. NanoPond itself is GPL-3.0 with copyrighted artwork, and the GPL text is preserved in [LICENSE](LICENSE).