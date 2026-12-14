# Third-party notices and provenance

EvoUI is distributed under GPL-3.0 (`LICENSE`). Unlike earlier versions of this repository, EvoUI 2.0 is a
**derivative work**: its simulation is ported from NanoPond.

## 1. NanoPond (ported)

* Project: **NanoPond** — <https://github.com/ppareit/NanoPond>
* Author: Pieter Pareit; VM originally by Thomas Abeel (Java), based on C code by Adam Ierymenko.
* Licence: **GPL-3.0**; the programs it derives from were GPL-2.
* Reference commit: `a291ca2bdd8a5ee3e2f48381f497554a6a2b6511` (master, version 3.1.0).
* Files ported: `core/{Cell.java, NanoPond.java, MTRandom.java, Instruction.kt, GenomeFormat.kt,
  GenomeValidation.kt}`, `gui/*` (activity, view, view model, colours, theme, panels, editor, drawer),
  `android/GameLoopView.kt`, `android/Utils.kt`, `utils/CharSequenceUtil.kt`, resources except artwork.

Copyright headers are preserved verbatim in every ported file. `Cell.java` carries
"Copyright (c) 2011 - 2018 Pieter Pareit"; `NanoPond.java` carries "Copyright (C) 2007 Thomas Abeel" and
the attribution to Adam Ierymenko's C implementation.

Because EvoUI is GPL-3.0 and NanoPond is GPL-3.0, the port is licence-compatible. If you distribute a
build you must also make the complete corresponding source available and keep these notices.

## 2. MTRandom

`core/MTRandom.java` is a Java MT19937 implementation by **David Beaumont**, Copyright (C) 2005,
distributed under the **LGPL-2.1**. Its header is preserved in full, including the licence reference. The
rest of EvoUI is GPL-3.0; the LGPL component remains under LGPL-2.1 and is used unmodified.

## 3. Artwork

NanoPond's README states that its artwork is copyrighted. EvoUI **does not include any NanoPond artwork**:
the launcher foreground, background colour and monochrome icon are EvoUI originals, and NanoPond's
launcher PNGs, adaptive icon layers and promotional images were deliberately excluded from the port.
Vector action icons (`ic_edit_24`, `ic_play_arrow_24`, `ic_pause_24`, `ic_more_vert_24`) are Android
Material icons (Apache-2.0).

## 4. Runtime dependencies

| Library | Licence |
|---|---|
| AndroidX Core, AppCompat, Activity, ConstraintLayout | Apache-2.0 |
| Jetpack Compose (UI, Material 3, Material Icons) | Apache-2.0 |
| Material Components for Android | Apache-2.0 |
| Kotlin standard library | Apache-2.0 |
| `net.vrallev.android:cat` (logging) | Apache-2.0 |

No analytics, advertising, network or cloud SDK is present. The app declares no `INTERNET` permission.

## 5. Development-only dependencies

JUnit 4 (EPL-1.0), AndroidX Test / Espresso / Compose UI Test (Apache-2.0). Not shipped in the APK.

## 6. Distribution obligations

1. Ship `LICENSE`, this notice and the original copyright headers.
2. Publish the corresponding source for any APK you distribute.
3. Do not add NanoPond artwork without the author's permission.
4. Do not present EvoUI as an official NanoPond release. NanoPond is Pieter Pareit's project; EvoUI is an
   independent application that reuses its GPL-licensed simulation.

## 7. How this audit was produced

* `git clone https://github.com/ppareit/NanoPond`, `git rev-parse HEAD` → the pinned commit above.
* Full read of the core and GUI sources, tests and resources.
* `tools/verify-upstream-parity.sh` compares the ported engine and tests byte-for-byte against that commit
  on every CI run.
* Dependency list reviewed in `gradle/libs.versions.toml`; no proprietary transitive artefacts.
* Artwork check: no NanoPond image or font file exists in this repository.