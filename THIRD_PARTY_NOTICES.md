# Third-party notices and provenance audit

EvoUI is licensed GPL-3.0 (see `LICENSE`). This file records what is inside the APK, what inspired it,
and what obligations follow.

## 1. Foundation repository: NanoPond

* Project: NanoPond — <https://github.com/ppareit/NanoPond>
* Author: Pieter Pareit; VM derived from Thomas Abeel's Java port of Adam Ierymenko's C NanoPond.
* Licence: **GPL-3.0** for the program text. The README states: *"The artwork is copyrighted."*
* `MTRandom.java` inside that repository is a separate **LGPL-2.1** component (Copyright 2005 David
  Beaumont).

**Reuse status in EvoUI: none.** No NanoPond source file, resource, image, font or string is copied into
this repository, and no `be.ppareit.*` package is compiled into the APK. The audit and the reasoning are
in `docs/NANOPOND_AUDIT.md`.

EvoUI's architecture was informed by reading NanoPond (genome-as-data, lineage tracking, decoupled
simulation/render threads, an inspector for the genome). Those are ideas, not copied expression.

EvoUI nevertheless adopts GPL-3.0 for its own code. This is deliberate: it keeps the project compatible
with the ecosystem it was derived from and avoids any ambiguity if a future contributor wants to vendor a
NanoPond component.

## 2. Artwork

* All EvoUI artwork (launcher foreground, launcher background colour) was drawn for this project and is
  covered by EvoUI's GPL-3.0 licence.
* **No NanoPond artwork is used.** NanoPond's launcher icons, promotional images and screenshots are
  copyrighted by their author and are not redistributable under the GPL; they were not copied.

## 3. Runtime dependencies (Android app)

| Library | Licence |
|---|---|
| AndroidX Core, Activity, Lifecycle, Navigation | Apache-2.0 |
| Jetpack Compose (UI, Material 3, Material Icons) | Apache-2.0 |
| AndroidX Room | Apache-2.0 |
| AndroidX DataStore | Apache-2.0 |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization | Apache-2.0 |

No proprietary, network, analytics or advertising SDK is present. The app declares **no INTERNET
permission**.

## 4. Development-only dependencies

JUnit 4 (Eclipse Public License 1.0), Kotlin test (Apache-2.0), AndroidX Test / Espresso / Compose UI Test
(Apache-2.0). These are not shipped in the release APK.

## 5. Fonts

EvoUI ships no font files. `Sans`, `Serif` and `Mono` map to the platform's built-in families; `Rounded`
and `Condensed` currently fall back to the sans family. There are therefore no font licences to satisfy.

## 6. Distribution obligations

If you distribute an APK built from this repository:

1. Provide the complete corresponding source (this repository, at the same version).
2. Keep `LICENSE` and this notice intact.
3. Do not add NanoPond artwork without the author's permission.
4. Do not describe EvoUI as an official NanoPond release; it is an independent application.

## 7. Audit method

* `git clone --depth 1 https://github.com/ppareit/NanoPond`, full file inventory, read of the VM
  (`NanoPond.java`, `Cell.java`), instruction set, genome formatting, GUI, theme, rendering and tests.
* Package-level check: `grep -r "ppareit"` over EvoUI returns no hits in source or build files.
* Dependency list inspected in `gradle/libs.versions.toml`; no transitive proprietary artefacts.
* Licence texts reviewed for the GPL-3.0 program, the LGPL-2.1 random generator and the Apache-2.0
  AndroidX stack.