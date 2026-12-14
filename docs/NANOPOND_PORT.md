# NanoPond port

EvoUI is a port of the current NanoPond **Android** application, not of the C sources in its `docs/`
directory. The C files are historical and are not the reference.

## 1. Reference

| Item | Value |
|---|---|
| Repository | <https://github.com/ppareit/NanoPond> |
| Branch | `master` |
| Commit | `a291ca2bdd8a5ee3e2f48381f497554a6a2b6511` |
| Date | 2026-08-22 |
| Version | 3.1.0 (`versionCode` 30100) |
| Toolchain | AGP 9.3.1, Kotlin 2.4.10, Gradle 9.5, Compose BOM 2026.08.00, compileSdk 37, minSdk 27 |

## 2. What was ported

### Simulation core — byte-identical

| File | Lines | Role |
|---|---|---|
| `core/Cell.java` | 90 | `ID`, `parentID`, `lineage`, `generation`, `energy`, `byte[64]` genome, random genome, hex parsing |
| `core/NanoPond.java` | 587 | toroidal pond, VM loop, 16 opcodes, inflow, KILL/SHARE/reproduction, copy-time mutation, statistics |
| `core/MTRandom.java` | 390 | MT19937 (LGPL-2.1, David Beaumont) |
| `core/Instruction.kt` | 16 | opcode enum, one per low nibble |
| `core/GenomeFormat.kt` | 63 | hexdump, disassembly, STOP padding |
| `core/GenomeValidation.kt` | 7 | hex genome validation |
| `android/GameLoopView.kt` | 146 | `SurfaceView` loop with target FPS |
| `android/Utils.kt`, `utils/CharSequenceUtil.kt` | 39 | helpers |

`tools/verify-upstream-parity.sh` diffs these files against the pinned commit; CI fails on any drift.

### GUI — ported, strings localised

`NanoPondActivity.kt`, `NanoPondView.kt`, `NanoPondViewModel.kt`, `NanoPondColors.kt`, `NanoPondTheme.kt`,
`InfoPanels.kt`, `CellEditorDialog.kt`, `TwoSidedModalDrawer.kt`, plus `res/layout`-free Compose UI,
`res/raw/help.html`, `res/raw/lons.np`, themes, manifest and backup rules.

The GUI logic, geometry, viewport maths, colour projection and lifecycle handling are unchanged. The only
edits are user-visible English strings translated to Persian (see §4).

### Tests

All seven upstream JVM test classes are ported unchanged (47 tests): `CellTest`, `GenomeFormatTest`,
`GenomeValidationTest`, `NanoPondTest`, `NanoPondReportTest`, `CellEditorTest`, `NanoPondColorsTest`,
`NanoPondThemeTest`, `NanoPondViewModelTest`. Instrumented tests are ported as well and compile in CI.

## 3. What was removed

The complete EvoUI evolutionary-UI architecture is gone: `Genome`/`Individual`/`Population`,
`EvolutionEngine`, `FitnessEvaluator`, `GenomeMutator`, `GenomeCrossover`, `PhenotypeResolver`,
`PondSampler`, `CandidateFeedback`, the Room database, DataStore preferences, the Compose navigation
shell, the laboratory, the inspector and the `:evolution` Gradle module. No GA code remains in the
repository or on the classpath, and there is no adapter or hybrid path.

The previous EvoUI documents and generated UI posters were deleted because they described software that
no longer exists.

## 4. Intentional differences

| Difference | Reason | Risk to parity |
|---|---|---|
| `applicationId = dev.evoui`, `.debug` suffix for debug builds | EvoUI app identity | none (runtime behaviour unaffected) |
| Launcher label `EvoUI`, EvoUI launcher artwork | Upstream artwork is copyrighted and was not copied | none |
| Persian strings in `res/values/strings.xml`, `InfoPanels`, `CellEditorDialog`, `NanoPondView` | Localisation requirement | text only; no layout or interaction change |
| ABI splits (arm64-v8a + universal) | Sized downloads for phones | none |
| Two added JVM tests (`NanoPondDeterminismTest`) | Reproducibility gate | none; tests only, no production hook |
| `minSdk 27` (EvoUI previously shipped 26) | Matches upstream | none |

No production source of the simulation was modified. The determinism test seeds the RNG through
reflection (`NanoPond.rg`, `Cell.rg`) precisely so that `Cell.java` and `NanoPond.java` stay byte-identical
to upstream.

## 5. Verification

1. **Source parity** — `tools/verify-upstream-parity.sh` (CI step before the build).
2. **Upstream tests** — 47 tests, unchanged, green.
3. **Deterministic trajectory** — `NanoPondDeterminismTest`:
   * both runs of the same seed produce the same digest,
   * different seeds produce different digests,
   * the digest is pinned (`f064e0f96302b9c1f19a748cf32789ff218fcca1abb9637669991f873122239b`).
   The test builds a 40×28 pond, seeds six cells with fixed genomes, advances 4 000 ticks and hashes
   every cell field plus all report counters.
4. **Build** — `:app:assembleDebug` produces installable APKs; `:app:assembleDebugAndroidTest` compiles.

### What is *not* verified here

- Pixel-level screenshot comparison against NanoPond on a device (no emulator in the build environment).
  The renderer, constants and colour algorithm are the upstream files, so any difference would have to
  come from Android/Compose versions, which are pinned to upstream's.
- Instrumented tests were compiled but not executed, for the same reason.

## 6. Reproduction

```bash
git clone https://github.com/ppareit/NanoPond.git
git -C NanoPond checkout a291ca2bdd8a5ee3e2f48381f497554a6a2b6511
diff -r NanoPond/app/src/main/java/be/ppareit/nanopond/core app/src/main/java/be/ppareit/nanopond/core
```

The only expected output is nothing at all.