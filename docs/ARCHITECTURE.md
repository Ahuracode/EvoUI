# Architecture

EvoUI is a thin application shell around an unmodified NanoPond simulation. The dependency direction is
one-way: the GUI reads simulation state, the simulation knows nothing about Android.

```
┌──────────────────────────── app (Android) ────────────────────────────┐
│  NanoPondActivity (Compose + two-sided drawers)                       │
│  ├─ NanoPondViewModel  ── owns NanoPond, run/pause, reset, snapshots   │
│  ├─ NanoPondView       ── SurfaceView canvas, matrix pan/zoom          │
│  ├─ InfoPanels         ── Report and Detail drawers                    │
│  └─ CellEditorDialog   ── hex genome editor + 5×5 preview              │
└───────────────────────────────┬───────────────────────────────────────┘
                                │ direct calls on the simulation thread
┌───────────────────────────────▼───── core (Java/Kotlin) ──────────────┐
│  NanoPond      toroidal Cell[][], clock, VM loop, statistics          │
│  Cell          64-nibble genome, energy, lineage, ids                 │
│  Instruction   16 opcodes                                             │
│  MTRandom      MT19937 (LGPL-2.1)                                     │
└───────────────────────────────────────────────────────────────────────┘
```

## 1. Cell model

* `byte[64]` genome, one instruction per nibble, `0xF` (STOP) padding.
* `ID`, `parentID`, `lineage`, `generation`, `energy`.
* `setRandomGenome()` fills all 64 nibbles; `setGenome(hex)` parses a draft and pads with STOP.
* Empty cells are all-STOP so they never produce output.

## 2. Virtual machine

`NanoPond.singleStep()` picks one random cell and interprets its genome with:

* `reg` (byte), `pointer` (tape index, wraps at 64), `loopStack[]` and `falseLoopDepth`,
* a 64-byte output buffer initialised to STOP,
* one energy unit consumed per executed instruction,
* a `MUTATION_RATE` of 5×10⁻⁶ chance per instruction of a faulty event (replace instruction, corrupt
  register, duplicate execution, skip execution),
* full opcode semantics for `ZERO, FWD, BACK, INC, DEC, READG, WRITEG, READB, WRITEB, LOOP, REP, TURN,
  XCHG, KILL, SHARE, STOP`,
* `accessAllowed()` comparing the neighbour's four-nibble logo against the register with the original
  `BITS` table, with separate rules for destructive and cooperative access and the original random
  threshold for cells whose `parentID == 0`.

## 3. Reproduction and ecology

When the output buffer is non-`STOP`, the cell attempts to copy into the selected neighbour:

* neighbour must have energy and grant access,
* the child receives a new `ID`, `parentID` = parent `ID`, the parent's `lineage`, `generation + 1`,
* copying is faulty: replace / duplicate / skip instructions at `MUTATION_RATE`.

`KILL` resets a neighbour's biological state and halves the attacker's energy if the kill fails
(`FAILED_KILL_PENALTY`). `SHARE` equalises energy. Energy and random genomes flow in every
`INFLOW_FREQUENCY` ticks.

## 4. Pond geometry

`Cell[][] pond` of size `pondSizeX × pondSizeY`. Neighbours are `(x ± 1, y)` and `(x, y ± 1)` with
`Math.floorMod`, so the world is a torus. `NanoPondViewModel` sizes the pond from the viewport with a
target cell size of 4 dp: `(width / (4 × density), height / (4 × density))`.

## 5. Rendering

* `GameLoopView` (SurfaceView) drives a fixed-FPS loop on its own thread.
* `NanoPondView.onDraw` fills the canvas grey, paints the pond black and draws one rectangle per active
  cell; a cell is active only when `generation > 2 && energy > 0`.
* Colours come from `NanoPondColors` with the `GENOME_PROJECTION` scheme: k-mer windows, FNV hashing,
  vector accumulation, mean subtraction, hue projection and Oklch conversion with gamut clamping.
* The selection marker is a cyan (`#00FFFF`) inset rectangle.
* The viewport matrix supports one-finger pan, pinch zoom (1×…40×) around the gesture focus and tap
  selection through the inverse matrix.

## 6. Lifecycle

* `NanoPondViewModel` owns the pond and starts/pauses its single worker thread (`NanoPond.run()/pauze()`),
  which joins the thread on pause — no duplicated loops, no leaked threads.
* Pond size is fixed on first layout; rotation and configuration changes keep the simulation because the
  view model survives them.
* `onCleared()` pauses the pond.
* Reset pauses, discards the pond and creates a new one of the same dimensions, then resumes if it was
  running.
* Genome editing pauses the simulation, seeds the edited genome, and resumes afterwards.

## 7. UI structure

`NanoPondActivity` hosts a Compose `Scaffold` with:

* top app bar: play/pause, edit, overflow (help, feedback, about, reset),
* a two-sided modal drawer: report on one side, detail on the other,
* the pond surface as the workspace, wrapped in `BoxWithConstraints` for responsive sizing,
* dialogs: reset confirmation, about, help, cell editor.

Persian strings replace the English text; geometry, drawer sides and interaction thresholds are unchanged.

## 8. Deliberate omissions

The former EvoUI evolutionary engine (genomes as JSON UI descriptions, fitness, selection, Room history,
laboratory, inspector) is not present. There is no secondary evolution model, no cloud component and no
network permission.