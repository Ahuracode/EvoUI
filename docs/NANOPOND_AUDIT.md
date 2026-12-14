# NanoPond audit and reuse decision

Repository audited: <https://github.com/ppareit/NanoPond> (branch `main`, cloned during development).
Licence: GPL-3.0 for the code; the README states explicitly that **the artwork is copyrighted**; the
virtual machine descends from GPL-2 code by Thomas Abeel and Adam Ierymenko.

## 1. What the repository actually contains

It is not only a C program: it is an Android application (Kotlin/Compose UI on top of a Java VM core).

```
app/src/main/java/be/ppareit/nanopond/core/
    NanoPond.java          587 lines   pond, VM loop, energy, replication, kill/share
    Cell.java               90 lines   genome byte[64], generation, lineage, energy
    Instruction.kt          16 lines   16 opcodes (ZERO…STOP), one per low nibble
    MTRandom.java          390 lines   MT19937 port (LGPL-2.1, David Beaumont)
    GenomeFormat.kt         63 lines   hexdump/disassembly/padding helpers
    GenomeValidation.kt      7 lines   validation of a hand-edited genome
app/src/main/java/be/ppareit/nanopond/gui/
    NanoPondActivity.kt    534 lines   Compose activity, two-sided drawer, view hosting
    NanoPondView.kt        237 lines   SurfaceView rendering, pan/zoom matrix, cell colours
    NanoPondColors.kt      241 lines   lineage/hash/k-mer projection colour schemes
    NanoPondTheme.kt        98 lines   light/dark Material 3 schemes for the simulator
    InfoPanels.kt, CellEditorDialog.kt, TwoSidedModalDrawer.kt, NanoPondViewModel.kt
app/src/main/java/be/ppareit/android/
    GameLoopView.kt        146 lines   SurfaceView game loop with target FPS and FPS counter
app/src/test, app/src/androidTest    unit tests for VM/format/validation/theme, UI smoke tests
```

Build: AGP 9.3.1, Kotlin 2.4.10, Compose BOM 2026.08.00, `compileSdk 37`, `minSdk 27`.

## 2. How the simulation works

* **Substrate** – `Cell[][] pond`, each cell holds `energy`, `generation`, `ID`, `parentID`, `lineage`
  and a fixed `byte[64]` genome (one instruction per nibble, `STOP` = `0xf` padding).
* **Execution** – `singleStep()` picks a random cell and interprets its genome with a register, a
  tape pointer, a loop stack and a 64-byte output buffer. Every instruction costs one energy unit.
* **Reproduction** – when the buffer's first byte is not `STOP`, the buffer is copied into a
  neighbouring cell if the neighbour has energy and access is permitted. `generation` increments and
  the lineage id is inherited.
* **Mutation** – two mechanisms: a `MUTATION_RATE` of `5e-6` applied to VM state during execution
  (instruction replacement, register corruption, skip/duplicate), and a faulty copy during
  replication (replace / duplicate / skip).
* **Selection** – implicit and ecological: energy, KILL/SHARE instructions and random inflow. There is
  no fitness function, no generation-synchronous loop, no elitism. Selection is survival in a pond.
* **Lifecycle** – `run()` starts one `Thread` that calls `singleStep()` in a loop (yielding every 1013
  steps); `pauze()` joins it. The rendering loop lives in a separate `GameLoopView` thread with a
  `SurfaceView`, so simulation and drawing are already decoupled.
* **Rendering** – `NanoPondView.onDraw` paints the pond as rectangles sized from the view matrix;
  colours come from lineage counter, genome hash or a k-mer projection that keeps lineages visually
  related (`NanoPondColors`).

## 3. What is genuinely reusable

| Component | Reusable for EvoUI? | Reason |
|---|---|---|
| `Genome`/instruction model | **No** | A 64-byte nibble program is a Turing-ish tape, not a bounded UI description. Using it would force UI parameters into an instruction stream and require interpreting arbitrary genome bytes — the opposite of the safety requirement. |
| `MTRandom` (MT19937) | **No, replaced** | LGPL-2.1 licensed; EvoUI needs a documented, tiny, seedable PRNG with no extra licence obligations. `EvoRandom` (xorshift64*) is 80 lines and reproducible. |
| Reproduction with faulty copy | **Concept only** | The idea (copy with replace/duplicate/skip) informed the mutation operator, but UI genes are typed and bounded, so "skip an instruction" has no analogue. |
| Ecological selection | **No** | Requires a pond, energy and spatial interaction; EvoUI needs generation-synchronous selection with explicit fitness. |
| Threaded simulation loop | **Pattern only** | The separation of simulation thread and render loop is mirrored by a Compose `viewModelScope` + `Dispatchers.Default` split. |
| SurfaceView rendering | **No** | Compose renders the UI; no custom surface needed. |
| `GameLoopView`, `NanoPondView`, `NanoPondColors` | **No** | Simulator-specific (and `NanoPondColors` is tied to genomes of nibbles). |
| `GenomeFormat` hexdump/disassembly | **No** | Depends on the nibble instruction set. The *idea* of an auditable dump is kept: EvoUI has a genetic inspector and JSON export. |
| Compose theme/drawer patterns | **Inspiration** | Confirms a Compose-first Android app is viable at this scale; EvoUI's theme is generated from data instead of being fixed. |
| Test approach (JVM unit tests + UI smoke tests) | **Yes, pattern** | Adopted: pure engine on the JVM, Compose tests for rendering contracts. |

## 4. Decision

**Approach B: preserve NanoPond as an isolated reference and implement a dedicated evolutionary
optimisation engine for UI configurations.**

Rationale:

1. **Correctness.** NanoPond's fitness is emergent survival; EvoUI's fitness is an explicit,
   multi-objective function of user ratings. Forcing the pond VM to optimise UI parameters would mean
   encoding floats and enums into nibbles and inventing a selection pressure — a fragile translation
   with no benefit.
2. **Safety.** The requirement is that a genome can never execute code or reference capabilities the
   app does not ship. A byte-program genome is precisely the wrong representation for that guarantee.
   EvoUI genomes are typed records validated against a fixed feature registry.
3. **Maintainability.** Removing the VM also removes a JNI-free but intricate interpreter, a spatial
   simulation, energy bookkeeping and a custom renderer from the critical path. The remaining engine
   is ~1,500 lines of pure Kotlin with 46 tests.
4. **Licensing hygiene.** No GPL-2/GPL-3 code and no copyrighted artwork is copied into EvoUI, so the
   provenance is unambiguous (EvoUI is still released under GPL-3.0 in the spirit of the original).

Nothing from NanoPond is compiled into EvoUI. The dependency graph contains no `be.ppareit.*` package.
`THIRD_PARTY_NOTICES.md` records this audit and the obligations that would apply if any component were
ever vendored.

## 5. What was learned from NanoPond and kept

* A genome must be **small, inspectable and dumpable** — hence the genetic inspector and JSON export.
* Variation needs **more than point mutation** — hence crossover, list reordering, feature toggling and
  repair-aware mutation (the analogue of NanoPond's replace/duplicate/skip copy faults).
* Simulation and rendering must be **decoupled** — hence the engine runs on `Dispatchers.Default` and
  the UI only observes immutable snapshots.
* Lineage matters — hence parent ids, per-individual mutation logs and generation snapshots.