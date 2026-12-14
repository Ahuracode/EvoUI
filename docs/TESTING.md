# Testing

EvoUI is tested from the inside out: the evolutionary core is a pure JVM module, so the expensive
properties (determinism, validity, elitism, persistence) are verified in milliseconds without a device.
The Compose layer is covered by contract tests that assert a phenotype always renders.

## How to run

```bash
.gradlew :evolution:test                  # 47 tests (48 with the opt-in snapshot renderer)
./gradlew :app:testDebugUnitTest           # 4 tests (repository aggregation)
./gradlew :app:assembleDebugAndroidTest    # compiles the instrumented suite
./gradlew :app:connectedDebugAndroidTest   # runs UI tests on a device/emulator
./gradlew check                            # everything that can run on this machine
```

Test reports: `evolution/build/reports/tests/test/index.html` and
`app/build/reports/tests/testDebugUnitTest/index.html`.

## Inventory

| Suite | Tests | What it protects |
|---|---|---|
| `GenomeCodecTest` | 6 | JSON round trip, canonical encoding, stable SHA-256 identity, default genome validity, malformed and unknown-field rejection, unsupported schema |
| `GenomeValidatorTest` | 7 | unknown identifiers, required features, numeric bounds, repair of broken genomes, idempotent normalisation, warnings for unreachable destinations, WCAG contrast |
| `GenomeOperatorTest` | 7 | 300 sequential mutations stay valid; bounds respected; seed reproducibility; auditable records; crossover mixes whole blocks; order crossover preserves permutations; different seeds explore differently |
| `FitnessEvaluatorTest` | 8 | ratings drive satisfaction, likes/rejections move it, fitness ∈ [0,1], positive feedback raises the same genome's score, weight normalisation, Pareto dominance, accessibility term, behavioural signals cannot substitute for ratings |
| `PhenotypeTest` | 6 | deterministic resolution, hue changes visible colours, navigation bounded with required destinations, feature removal prunes UI, typography/motion carry-through, 50 random genomes all render accessibly |
| `EvolutionEngineTest` | 11 | bootstrap validity and diversity, generation transitions, elitism, strong feedback produces the champion, identical seeds reproduce identical populations, different seeds and different feedback diverge, diversity retained over 8 generations, adaptive mutation moves, population JSON round trip, child/parent distance |
| `EvolutionPerformanceTest` | 2 | 20 generations × 40 individuals within budget; 2 000 genome decodes within budget |
| `PhenotypeSnapshotTest` | 1 (opt-in) | renders `docs/screenshots/*.png` from real evolved genomes; asserts both synthetic users converge |
| `PondSnapshotTest` | 2 (1 opt-in) | deterministic genome→organism sampling, colours differ per genome, positions stay in bounds, renders `docs/screenshots/pond-preview.png` |
| `FeedbackAggregationTest` (app) | 4 | per-genome aggregation of ratings/reactions, pairwise wins and losses, ignored junk input, derived state metrics |

Instrumented (`app/src/androidTest`):

| Suite | Checks |
|---|---|
| `AdaptiveRenderingTest` | three very different phenotypes render; navigation labels render under `LayoutDirection.Rtl` |
| `MainActivityTest` | the app boots and displays the adaptive home dashboard |

These were **not executed** in this development environment (no emulator); they compile and are intended
for `connectedDebugAndroidTest` on a device.

## Properties, not just examples

The suites assert the invariants the product depends on:

* **Validity is closed under evolution** — 300 chained mutations, every one validated.
* **The best genome cannot be lost** — elitism keeps the previous champion's id in the next population.
* **Feedback changes outcomes** — praising the worst individual and rejecting the best one makes the
  praised genome the champion in the next generation.
* **Runs are reproducible** — same seed and same feedback produce identical ids and fitness to 1e-9.
* **Nothing renders unreadable** — every generated palette passes WCAG AA in the phenotype tests.
* **State survives a restart** — a population round-tripped through JSON keeps its genomes, stats and
  generation number.

## Performance budget

The performance test runs 20 generations at population 40 (twice the default) and fails if the run takes
longer than 20 s; typical JVM runs are far below that, and one generation at the default size is a
few milliseconds. The budget exists to catch accidental O(n³) work in distance or fitness computation,
not to benchmark hardware.

## Gaps

1. No instrumented test execution in this environment (documented above).
2. Room DAO behaviour is exercised indirectly; a Robolectric or instrumented DAO test would close that.
3. Screenshot/golden testing is not implemented; the Compose tests assert presence, not pixels.
4. Process-death recovery is verified by construction (last generation committed before state update)
   rather than by an automated kill-and-restart test.

## Adding a test

* Put engine, genome, phenotype and fitness tests in `evolution/src/test`; they must not import Android.
* Put repository or Android-specific tests in `app/src/test` (JVM) or `app/src/androidTest` (device).
* Prefer property-style loops (many seeds, many mutations) over single examples: the engine's bugs hide
  in the tails.