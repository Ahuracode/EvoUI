# Architecture

## 1. Module layout and dependency rule

```
:app  ──────────►  :evolution
(Android, Compose, Room, DataStore)   (pure Kotlin/JVM)
```

`:evolution` must never import `android.*` or `androidx.*`. This is what makes the genetic algorithm
testable in milliseconds and impossible to entangle with the UI lifecycle. `:app` depends on
`:evolution`; the reverse dependency does not exist.

```
evolution/src/main/kotlin/dev/evoui/evolution/
├── genome/      Genome, GenomeCodec, GenomeValidator, GenomeMutator, GenomeCrossover,
│                GenomeDistance, MutationRecord
├── phenotype/   UiPhenotype, PhenotypeResolver, ColorMath, PondSampler
├── fitness/     FitnessWeights, FitnessVector, FitnessEvaluator, CandidateFeedback
├── engine/      EvolutionConfig, EvolutionEngine, Population, Individual, GenerationStats
├── registry/    FeatureRegistry (features, widgets, destinations)
└── util/        EvoRandom (xorshift64*), Hashing (SHA-256)
```

```
app/src/main/java/dev/evoui/
├── EvoUiApplication.kt, MainActivity.kt    entry points, manual DI container
├── data/
│   ├── db/EvoDatabase.kt                   Room entities + DAO
│   ├── prefs/SettingsRepository.kt         DataStore preferences
│   ├── EvolutionRepository.kt              evolutionary state owner + persistence + export
│   └── ContentRepository.kt                notes and tasks
└── ui/
    ├── EvoViewModel.kt                     state exposure, user intents, focus timer
    ├── EvoShell.kt                         adaptive navigation shell + NavHost
    ├── theme/EvoTheme.kt                   palette/typography/shape/spacing → Material 3
    ├── components/EvoComponents.kt         cards, sparkline, genome preview, stat tiles
    └── screens/                            Home, Evolution, Lab, Inspector, History,
                                            Notes/Tasks/Focus, Settings
```

## 2. Genotype

`Genome` is a `@Serializable` data class of seven gene blocks. Every field is bounded; every enum is
part of the shipped binary. No field stores a class name, a lambda, a layout AST or code.

| Block | Genes |
|---|---|
| `TypographyGene` | family (Sans/Serif/Mono/Rounded/Condensed), scale 0.85–1.30, weight, line height 1.05–1.60, letter spacing −0.02–0.10 em, heading treatment |
| `PaletteGene` | hue 0–360, chroma 0–0.9, harmony (analogous/complementary/split/triadic/monochrome), dark flag, neutral tint 0–0.6 |
| `LayoutGene` | density, corner radius 0–32 dp, elevation 0–10 dp, card style, grid columns 1–3, spacing 0.8–1.3 |
| `NavigationGene` | style (bottom bar/rail/drawer/tabs), labels on/off, icon style, ordered destinations |
| `MotionGene` | animations on/off, duration scale 0.5–1.6, transition kind, haptics |
| `FeaturesGene` | ordered feature identifiers + enabled set (required features enforced) |
| `DashboardGene` | ordered widget identifiers, widget layout, header visibility |

Canonical encoding: JSON with `encodeDefaults = true`, `ignoreUnknownKeys = false`. The SHA-256 of that
canonical JSON is the individual's identity, so feedback attached to a genome survives re-creation in a
later generation.

## 3. Phenotype

`PhenotypeResolver.resolve(genome)` is a total function (never throws for a decodable genome) producing
`UiPhenotype`:

* `ResolvedPalette` – 17 concrete ARGB colours derived from HSL tonal ranges (light and dark ramps).
* `ResolvedTypography`, `ResolvedShapes` – type scale multipliers, corner radius, elevation, spacing.
* `NavModel` – ordered `NavItem`s, capped at five, required destinations re-inserted.
* `widgets`, `widgetLayout`, `showHeader`, `enabledFeatures`, `gridColumns`.
* `ResolvedMotion` – concrete transition durations in milliseconds.
* `ContrastReport` – WCAG ratios for text on background, secondary text, and on-primary.

`isRenderable(phenotype)` re-checks that home/settings exist, at least one widget is present and
contrast passes AA. The repository refuses to activate a genome that fails either validation or
renderability.

Unknown identifiers are dropped rather than trusted; required capabilities (Notes, Home, Lab,
Settings, an essential widget) are always restored. This is why a corrupted or hostile genome degrades
into a simpler interface instead of a broken one.

## 4. Rendering pipeline

```
Room snapshot ─► EvolutionRepository.state ─► EvoViewModel.phenotype (StateFlow)
     ─► EvoTheme (MaterialTheme) ─► EvoShell (nav style) ─► screens (widgets, order)
```

* `EvoTheme` builds a Material 3 `ColorScheme`, `Typography`, `Shapes` and a `LocalEvoSpacing`
  composition local from the phenotype. Screens read spacing from `LocalEvoSpacing`, never from
  hard-coded dp values.
* `EvoShell` chooses bottom bar, rail, drawer or scrollable tabs from `NavigationGene.style`; on wide
  windows a bottom bar is promoted to a rail (placement adapts, content still comes from the genome).
* Navigation is a single `NavHost`; the visible items are the genome's ordered destinations. Screens
  for hidden destinations still exist so a restored history link keeps working.
* Insets: `enableEdgeToEdge()` plus `Scaffold` padding; `android:supportsRtl="true"` and Compose's
  layout direction handle RTL without direction-specific code.
* Motion: `ResolvedMotion` controls `NavHost` enter/exit transitions and exposes durations for
  components. With animations disabled, transitions are `EnterTransition.None`.
* Localisation: the interface is Persian and RTL-first. `EvoTheme` provides
  `LocalLayoutDirection.Rtl`, all engine-side labels (destinations, features, widgets, objectives,
  properties) are Persian, and navigation mirroring comes from Compose rather than manual layout.
* Pond: `PondScreen` draws the live population on a Compose `Canvas`. `PondSampler` (pure Kotlin)
  turns each `Individual` into a `PondOrganism` — colour from its palette, radius from its type
  scale, speed from its motion gene and density, position from a hash of the genome. The frame loop
  runs in `withFrameNanos`; tapping an organism opens its genome summary with an *apply* action.

## 5. State, persistence and recovery

Room (schema v1, exported to `app/schemas/`):

| Table | Purpose |
|---|---|
| `generations` | one row per generation: metrics, seed, rejected mutation count, champion hash, **full population JSON** |
| `feedback` | per-genome ratings (`UiProperty`) and reactions (`LIKE`/`DISLIKE`/`REJECT`) |
| `comparisons` | pairwise preferences (`winnerHash`, `loserHash`) |
| `notes`, `tasks` | functional content, independent of evolution |

DataStore holds: population size, base mutation rate, approval/auto-evolve flags, feedback and
behavioural switches, the six fitness weights, the evolution seed, the active genome and the last known
good genome.

Start-up (`EvolutionRepository.initialize`):

1. Load generations, aggregate feedback and comparisons per genome hash.
2. Decode the latest population snapshot and re-score it (ratings may have arrived since).
3. Resolve the active genome: stored active → last known good → champion → reference genome. Each step
   validates and checks renderability.
4. If nothing exists, bootstrap generation 0 and persist it.

Process death mid-generation is safe: the previous generation row is already committed and no partial
population is ever written. `fallbackToDestructiveMigration()` is acceptable at schema v1; migrations
are listed as a roadmap item.

## 6. Threading and budgets

* All engine calls run in `EvolutionRepository` on `Dispatchers.Default`, guarded by a `Mutex`; the
  main thread only observes `StateFlow`.
* One generation at population 18 costs single-digit milliseconds of engine time; the persisted JSON
  snapshot is the dominant cost (tens of KB).
* Population size is bounded to 6–48, elite count to half the population, and child breeding to
  `populationSize × 40` attempts, so a degenerate genome cannot stall the loop.
* No `WorkManager` job is used on purpose: evolution is feedback-driven and the app has no permission
  to run in the background. "Automatic adaptation" means one generation per app session, on demand.

## 7. Safety layers

1. **Registry** – a genome can only name features/widgets/destinations that exist in the APK.
2. **Validator** – ranges, duplicates, unknown ids, required capabilities, contrast, nav size.
3. **Repair** – deterministic `normalize()` clamps, deduplicates and restores essentials before a child
   is validated.
4. **Rollback** – a mutation that cannot be repaired is discarded and the parent genome is kept; the
   rejection is counted per generation.
5. **Activation guard** – `apply()` re-validates and refuses invalid genomes.
6. **Last known good** – stored separately from the active genome; on a bad start-up EvoUI falls back
   to the champion, then to the hand-written reference interface.
7. **No code in genomes** – the only executable path is the renderer reading typed fields.

## 8. Extension points

* `FitnessEvaluator` takes `FitnessWeights`; adding an objective means adding an enum entry plus a
  weighted term, and the UI renders it automatically.
* `EvolutionEngine` is constructed with explicit collaborators, so a second engine (island model,
  NSGA-II ranking, novelty search) can be introduced without touching persistence or UI: both speak
  `Population`/`Individual`.
* `Genome` blocks are independent; a new gene block requires a default, a mutator case, a distance term
  and a renderer mapping.
* The export format is versioned (`EvoExport.schema`), so import can migrate older files.

## 9. Known limitations and next steps

1. **No on-device UI test run in this environment.** Instrumented tests compile and are included, but
   were not executed against an emulator; JVM tests cover the engine, phenotype mapping and repository
   aggregation.
2. **Font families are approximations.** Sans/Serif/Mono use platform families; Rounded and Condensed
   fall back to Sans to keep the APK offline and small. A downloadable-font variant would make these
   genes fully distinct.
3. **Single population.** Island model, Pareto-ranked selection (the Pareto helper exists but is not
   wired into selection) and novelty search are designed for but not enabled.
4. **Migration.** Room uses destructive fallback at v1; a real migration path is needed before v2.
5. **Accessibility beyond contrast.** Touch-target sizing is enforced by Material defaults rather than
   measured per genome; a dedicated accessibility objective term would strengthen this.
6. **No share-sheet for export.** Export copies JSON to the clipboard; a `FileProvider` share target is
   a small follow-up.