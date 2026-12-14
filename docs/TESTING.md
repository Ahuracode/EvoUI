# Testing

EvoUI's test strategy is parity: keep upstream's tests unchanged, verify source identity, and lock the
simulation trajectory.

## How to run

```bash
./gradlew :app:testDebugUnitTest        # 49 JVM tests
./gradlew :app:assembleDebugAndroidTest # compiles the ported instrumented tests
./tools/verify-upstream-parity.sh       # diffs the engine against the pinned commit (network)
./gradlew :app:assembleDebug            # installable APK
```

Reports: `app/build/reports/tests/testDebugUnitTest/index.html`.

## Inventory

Ported unchanged from NanoPond (47):

| Suite | Focus |
|---|---|
| `CellTest` | empty/STOP initialisation, random genome, hex parse round trip, lineage defaults |
| `GenomeFormatTest` | STOP padding, hex dump layout, disassembly alignment |
| `GenomeValidationTest` | accepted/rejected hex drafts, length rules |
| `NanoPondTest` | toroidal neighbours, pond dimensions, seeding, reset, energy accounting |
| `NanoPondReportTest` | report aggregation of active cells, counters, year |
| `CellEditorTest` | keypad insertion, backspace, cursor movement, normalisation |
| `NanoPondColorsTest` | projection stability, lineage continuity, determinism of colours |
| `NanoPondThemeTest` | light/dark scheme contrast and colour derivation |
| `NanoPondViewModelTest` | pond sizing, 5×5 wrapping, reset, run/pause state |

Added by EvoUI (2), in `NanoPondDeterminismTest`:

* `trajectoryIsReproducible` — seeds `NanoPond.rg` and `Cell.rg` through reflection, builds a fixed
  40×28 pond with six seeded genomes, runs 4 000 ticks and hashes every cell field plus the report
  counters. The same seed must produce the pinned digest
  `f064e0f96302b9c1f19a748cf32789ff218fcca1abb9637669991f873122239b`.
* `aDifferentSeedProducesADifferentTrajectory` — guards against a digest that is constant regardless of
  the RNG (which would make the first test meaningless).

The reflection-based seeding keeps `Cell.java` and `NanoPond.java` byte-identical to upstream; there is no
production test hook.

## Source parity check

`tools/verify-upstream-parity.sh` downloads NanoPond at commit `a291ca2` and `diff`s:

* `core/` — all six files, must be identical,
* `GameLoopView.kt`, `Utils.kt`, `CharSequenceUtil.kt` — identical,
* five upstream core test files — identical,
* the four localised GUI files — reports the number of differing lines (string literals only).

CI runs this before building, so an accidental edit to the engine fails the pipeline.

## Coverage gaps

1. **No instrumented execution.** The upstream Compose/Espresso tests are ported and compile, but no
   device or emulator was available in the development environment.
2. **No pixel comparison.** Visual parity is structural: same renderer, same constants, same colour code.
   A device-side screenshot comparison against NanoPond is the next verification step.
3. **No cross-implementation run.** The engine *is* the upstream source, so a differential run against a
   second implementation would compare a program with itself; the parity script is the meaningful check.
4. **RNG seeding for tests** relies on reflection into package-private static fields. If a future upstream
   release renames `rg`, the determinism test fails loudly rather than silently passing.

## Adding a test

Put simulation tests in `app/src/test/java/be/ppareit/nanopond/core` (package-private access to the VM
internals) and GUI logic tests in `.../gui`. Do not add production hooks for testability; seed through the
existing `MTRandom` instances instead.