# EvoUI

**EvoUI has two worlds.** The main screen is NanoPond: a direct port of
[NanoPond](https://github.com/ppareit/NanoPond) 3.1.0 (Android), pinned at
commit [`a291ca2`](https://github.com/ppareit/NanoPond/commit/a291ca2bdd8a5ee3e2f48381f497554a6a2b6511) —
its virtual machine, 64-instruction genomes, toroidal pond, energy economy and colour projection,
with a Persian interface.

The second world, **دهکده‌ها (Villages)**, is new in 3.0 and written in **Rust**: a much bigger
256×256 toroidal map inhabited by villages. Since 3.1 it is a living **pixel-art scene**:
terrain tiles (water, grass, forest, mountain, sand), pixel houses with lineage-coloured
roofs, watchtowers and palisades for defensive villages, fields, and animated stick-figure
villagers (آدمک پیکسلی) — farmers, soldiers at battle flashes, settler caravans founding new
villages, smoke over captured and dying villages. Pinch to zoom, drag to pan. Each village carries a behavioural genome
(aggression, fertility, defence, expansion, mutation rate), harvests energy from its territory,
grows, claims empty land, sends out settlers that **found daughter villages with mutated traits**,
and **battles neighbouring villages** for contested cells. Lineages diverge through mutation, so
the map fills with related-but-different cultures that fight whoever is adjacent. Open it from the
⋮ menu → «دهکده‌ها (Rust)».

[![Android CI](https://github.com/Ahuracode/EvoUI/actions/workflows/android.yml/badge.svg)](https://github.com/Ahuracode/EvoUI/actions/workflows/android.yml)

## Download

- **arm64-v8a:** [EvoUI-arm64-v8a.apk](https://github.com/Ahuracode/EvoUI/releases/latest/download/EvoUI-arm64-v8a.apk)
- **universal:** [EvoUI-debug.apk](https://github.com/Ahuracode/EvoUI/releases/latest/download/EvoUI-debug.apk)

Package `dev.evoui.debug` · minSdk 27 · targetSdk 37 · no network permission · Persian (RTL-aware) UI.

```bash
adb install -r EvoUI-debug.apk
```

Every push to `main` is built by GitHub Actions and attached to the release, so no local toolchain is
needed to obtain the APK.

## What the app does

- Runs the NanoPond VM: 16 opcodes (`ZERO … STOP`), register, tape pointer, loop stack, output buffer,
  energy-driven execution, faulty execution and faulty copy.
- Maintains a toroidal `Cell[][]` pond with `ID`, `parentID`, `lineage`, `generation`, `energy` and a
  64-nibble genome.
- Seeds energy and random genomes periodically, lets cells infect neighbours, KILL, SHARE and reproduce.
- Colours every active cell from its own genome (`GENOME_PROJECTION`: k-mers → FNV → hue vector → Oklch),
  exactly like NanoPond.
- Renders with a `SurfaceView` game loop: black cells, grey canvas, cyan selection inset, pinch zoom
  (1×–40×), one-finger pan.
- Provides the two-sided drawer (Report / Detail), the report counters, the detail panel, the 5×5
  neighbourhood preview and the hex genome editor with instruction keypad.
- Play/Pause, Edit, Reset, Help, Feedback and About, matching the reference interaction model.

## Villages (Rust core)

- `rust/evoui-core` — the simulation, no dependencies, deterministic per seed.
  Rules per tick: harvest energy from territory fertility, pay upkeep, grow (or starve),
  expand into empty land, colonize when population and energy pass thresholds (30% of the
  parent leaves as settlers; the daughter inherits mutated traits and the parent's lineage),
  and battle border cells (force = frontier population density × trait × luck; both sides
  bleed, the winner captures the cell). Villages with no land or almost no people go extinct
  and free their territory. Slow trait drift keeps even long-lived villages mutating.
- `rust/evoui-core/src/render.rs` — pixel-art renderer (terrain, houses, towers, fields,
  stick figures, battle/settler/smoke events) to an RGB buffer and a dependency-free PNG
  encoder; the core also exposes the terrain grid and a ring of recent visible events
  (battle, capture, colonize, extinction) so renderers animate the real simulation.
- `rust/evoui-jni` — JNI bridge (`cdylib`) exposing the world (owner/terrain grids, villages,
  events, stats) to `dev.evoui.villages.VillageEngine`; the Compose screen
  (`dev.evoui.villages.VillageActivity`) draws the same pixel sprites on a Canvas with
  pinch zoom / pan, live stats and the largest villages.
- Headless demo and tests:

```bash
cd rust
cargo test --workspace                    # mutation, colonization, battles, determinism, wrap
cargo run --release -p evoui-core -- 1400 42 256 villages.png  # + pixel-art PNG snapshot
```

- Android native build: CI installs the NDK and runs `tools/build-rust-android.sh`
  (cargo-ndk, arm64-v8a + armeabi-v7a + x86_64 into `app/src/main/jniLibs/`), so release APKs
  carry `libevoui_jni.so`. A local build without that step still runs NanoPond; the Villages
  screen explains the missing library instead of crashing.

## Parity

The engine files are **byte-identical** to upstream. `./tools/verify-upstream-parity.sh` downloads the
pinned commit and diffs them in CI; any drift fails the build.

```
app/src/main/java/be/ppareit/nanopond/core/{Cell.java, NanoPond.java, MTRandom.java,
    Instruction.kt, GenomeFormat.kt, GenomeValidation.kt}
app/src/main/java/be/ppareit/android/{GameLoopView.kt, Utils.kt}
app/src/main/java/be/ppareit/nanopond/utils/CharSequenceUtil.kt
```

The upstream test suite (47 tests) is ported unchanged and runs on every build. Two additional tests seed
`NanoPond.rg` and `Cell.rg` through reflection and hash every cell after 4 000 ticks, producing a
digest (`f064e0f9…`) that locks the trajectory without touching the ported sources.

Details, including every intentional difference: [docs/NANOPOND_PORT.md](docs/NANOPOND_PORT.md).

## Localisation

The interface is Persian. Only string literals and `strings.xml` were translated; layout geometry,
navigation semantics, drawer sides, canvas geometry and interaction thresholds are untouched. Device
layout direction still follows the system, so the pond canvas is never mirrored.

## Build

JDK 17, Android SDK 37 (the project uses AGP 9.3.1, Kotlin 2.4.10 and Compose BOM 2026.08.00, matching
upstream).

```bash
./gradlew :app:testDebugUnitTest     # 49 JVM tests
./gradlew :app:assembleDebug         # app/build/outputs/apk/debug/
./gradlew :app:assembleDebugAndroidTest
./tools/verify-upstream-parity.sh    # requires network
```

## Documentation

- [docs/NANOPOND_PORT.md](docs/NANOPOND_PORT.md) — reference commit, file mapping, intentional differences
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — core, runtime, rendering and lifecycle
- [docs/TESTING.md](docs/TESTING.md) — test inventory, determinism and parity verification
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) — attribution and GPL obligations

## Licence

GPL-3.0. The simulation code is derived from NanoPond by Pieter Pareit (GPL-3.0), whose VM descends from
Thomas Abeel's Java port of Adam Ierymenko's C NanoPond; `MTRandom.java` is LGPL-2.1 by David Beaumont.
Original copyright headers are preserved in every ported file. NanoPond's artwork is copyrighted by its
author and is **not** included; EvoUI keeps its own launcher artwork.

## Known limitations

- Visual parity was verified structurally (same renderer, same geometry constants), not by pixel
  comparison: no emulator/device was available in the development environment.
- Persian translation covers all user-visible strings but not `res/raw/help.html`, which remains the
  upstream English help text.
- The app is a debug-signed sideload build, not a Play Store artefact.