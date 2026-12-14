# Changelog

## Unreleased — WebAssembly web version (نسخهٔ وب)

* EvoUI now runs in the browser: https://ahuracode.github.io/EvoUI/
* New `rust/evoui-wasm` crate: raw `wasm32-unknown-unknown` exports, no
  wasm-bindgen and no dependencies. The world is created/ticked in Rust
  and each frame is rendered by the same Rust pixel renderer as Android
  into an RGBA buffer that JS draws to a canvas, so the pixel look is
  identical.
* `web/index.html`: Persian RTL pixel UI — pause, speed, new world,
  whole-map, mouse-wheel/pinch zoom, drag pan (toroidal wrap), live
  stats and largest villages with traits. Scene and panels never overlap.
* GitHub Actions workflow `pages.yml` builds the `.wasm` and deploys
  GitHub Pages on push to `main`. Android app and version unchanged.
* Smaller map + web performance pass (user feedback: map a bit smaller,
  panning/buttons laggy): default map 256×256 → 192×192 everywhere
  (core, Android, web). The web page now renders only the visible
  window (`render_region` / `evoui_render_view`), previews pan/zoom
  instantly from the current frame, throttles renders, runs ticks in a
  per-frame time budget and does no work while paused/idle. Renderer
  fast paths: row-fill rects, cached village layouts and lineage tints,
  no per-render owner-grid allocation, texture detail only at close LOD.
  Measured (Node, wasm): whole-map frame 41ms → ~7.5ms.

## 3.3.0 — Evolved architecture & pixel UI (معماری تکامل‌یافته)

* Design research applied (principles only, original sprites): buildings
  Necesse, terrain Stardew Valley, layout/territory Songs of Syx,
  inhabitants Necesse + Stardew, defence Necesse, readability RimWorld,
  battle/events RimWorld + Necesse.
* Architecture now follows the genome in both renderers (Rust + Android):
  fertility → farms/gardens/barns/granary, defence → towers/walls/gate,
  expansion → scattered outbuildings + development paths, aggression →
  military camp/banners/training yard, generation/lineage → roof and flag
  variants. New buildings: barn, granary, workshop, shrine/totem, market
  stall, house variants — grid-spaced, no overlaps.
* Villager roles with real routes: farmer home↔field with hoe swing,
  soldier wall patrol, migrant with pack/cart on the development road,
  builder and woodcutter.
* Zoom LOD: close full detail, medium simplified buildings, whole-map
  identity markers (lineage colour, trait icon, flag, largest names).
* Pixel-style UI panels/buttons/icons/stats harmonised with the world;
  Persian text stays readable; scene still clipped away from UI.
* Terrain biome edge blending, texture variation, textured paths.
* Rust: shared building/LOD/role spec in `evoui-core` with tests
  (21 tests), CLI snapshot accepts `close|medium|whole`.

## 3.2.0 — Villages are the app (دهکده‌ها خودِ اپ‌اند)

* The app now opens directly into the pixel-art villages scene.
  `VillageActivity` is the launcher and only screen.
* NanoPond removed entirely: activity, GUI, core engine, tests, resources,
  upstream-parity CI step and docs. No menu entry, no dead code.
* Namespace is now `dev.evoui`; README rewritten — EvoUI is the village world.
* Layout fixed: fixed panels (header / scene / controls / stats) with solid
  backgrounds; the scene is hard-clipped to its box and can never draw over
  the description, speed or other buttons. No scrolling page.
* Visual quality + design pass using pixel village games as reference
  (Stardew Valley tile clarity, Townscaper-like organized placement,
  Age of Empires proportions, RimWorld readability): houses on a spaced
  grid around a central plaza with a well, dirt paths to doors, fields
  outside, walls on the perimeter, trees kept clear of villages,
  door-height stick figures, detailed shaded sprites (chimney, timber,
  outlines, contact shadows), crisp nearest-neighbour pixels at all zooms,
  subtle territory tint. Same layout in the Rust PNG renderer.

## 3.1.0 — Pixel-art villages (دهکدهٔ پیکسلی)

* Villages screen is now a visual pixel-art scene instead of an abstract
  coloured territory map: terrain tiles (water/grass/forest/mountain/sand),
  pixel houses with lineage-coloured roofs (bigger village = more/bigger
  houses), watchtowers and palisades for defensive villages, crop fields.
* Animated stick-figure villagers (آدمک پیکسلی): farmers and wanderers around
  each village, soldiers with swords at battle flashes, settler caravans
  walking the dotted path to a daughter village, fire/smoke on captured
  cells and smoke columns over extinct villages.
* Pinch zoom (whole map ↔ street level) and drag pan on the toroidal map;
  pause/speed/new-world controls and live stats kept.
* Rust core: terrain grid (percentile thresholds from fertility), recent
  visible-event ring (battle/capture/colonize/extinction), village houses/
  centroid helpers, and `render.rs` — the same sprites rendered to a PNG
  snapshot by the CLI demo (`cargo run -p evoui-core -- 1400 42 256 out.png`),
  no external assets or dependencies. 12 Rust tests.
* JNI/Kotlin: `nativeTerrainGrid` + `nativeEvents`; village centres now parsed.
* NanoPond untouched.

## 3.0.0 — Rust village world

* Bigger 256×256 toroidal map; villages with behavioural genomes mutate,
  found daughter villages and battle for land. Rust core + JNI bridge +
  Compose screen, CI-built native library in the APKs.

## 2.0.0 — NanoPond

* EvoUI now runs the actual NanoPond Android simulation, ported from NanoPond 3.1.0
  (upstream commit a291ca2bdd8a5ee3e2f48381f497554a6a2b6511) under the EvoUI identity.
* Removed the entire evolutionary-UI engine: genome/fitness/population classes, the
  `:evolution` module, Room and DataStore, the laboratory, inspector, history and the
  Compose navigation shell. No GA code remains on the classpath.
* Ported the 64-instruction genome, all 16 opcodes, toroidal pond, energy inflow,
  KILL/SHARE/reproduction, copy-time mutation, MT19937, the GENOME_PROJECTION colour
  algorithm, the SurfaceView renderer, pan/zoom/selection, the two-sided report and
  detail drawers, the cell editor and the 5×5 neighbourhood preview.
* Persian interface; layout geometry and interaction semantics unchanged.
* 49 JVM tests: the 47 upstream tests unchanged plus two deterministic-trajectory
  tests that lock a 4 000-tick digest.
* CI verifies byte-identical parity of the engine against the pinned upstream commit.


## 1.1.0 — Persian UI and the pond

* رابط کاربری کامل فارسی و راستبهچپ: همهٔ صفحهها، برچسبهای ناوبری، ویژگیها، ویجتها،
  اهداف تناسب و پیامهای وضعیت ترجمه شدهاند و `EvoTheme` جهت چیدمان را RTL تثبیت میکند.
* صفحهٔ «حوضچه»: نمایش زندهٔ جمعیت روی Canvas کامپوز؛ هر موجود از ژنوم خودش ساخته میشود
  (رنگ از پالت، اندازه از مقیاس تایپوگرافی، سرعت از ژن انیمیشن)، قابل لمس برای دیدن و اعمال.
* `PondSampler` در ماژول تکاملی: تبدیل قطعی جمعیت به موجودها، قابل تست روی JVM.
* نسخه ۱.۱.۰، versionCode 2؛ انتشار خودکار v1.1.0 و v1.1.0-arm64-v8a در GitHub Releases.


## 1.0.0 — EvoUI

First complete, runnable implementation.

### Evolutionary engine (`:evolution`, pure Kotlin)

* Structured, serialisable UI genome with seven gene blocks; canonical JSON and SHA-256 identity.
* Validator with hard constraints (bounds, known identifiers, required capabilities, WCAG AA contrast,
  navigation size) and a deterministic repair pass.
* Safe mutator (typed, bounded edits; rejected mutations roll back) and block/order crossover.
* Multi-objective fitness over satisfaction, accessibility, usability, efficiency, consistency and
  novelty, with configurable normalised weights.
* Genetic algorithm with tournament selection, elitism, stagnation-triggered adaptive mutation,
  diversity-aware acceleration and a diversity floor.
* Seeded xorshift64* PRNG, deterministic tie-breaking, reproducible generations.
* Genomic distance, diversity metrics, Pareto helpers.

### Application (`:app`)

* Jetpack Compose Material 3 application with a fully data-driven theme, navigation shell and dashboard.
* Adaptive shell: bottom bar, rail, drawer or tabs, promotional rail on wide windows.
* Evolution dashboard, laboratory (preview, rate, like/dislike/reject, pairwise compare, apply),
  genetic inspector (genes, palette, contrast, mutation log, lineage), history with restore and
  JSON export/import, settings with weights and privacy controls.
* Functional Notes, Tasks and Focus screens backed by Room; offline, no account, no network permission.
* Room persistence of generations (full population snapshots), feedback, comparisons, notes and tasks;
  DataStore preferences; last-known-good genome and crash recovery.
* Manual approval vs. automatic adaptation; reference-UI fallback; data deletion.

### Tests and documentation

* 51 JVM tests (47 engine + 4 app), including performance budgets and an
  identical-seed/different-feedback divergence test.
* Instrumented Compose tests for rendering and RTL (compile-verified, device-run pending).
* Architecture, evolution, audit, testing and provenance documentation; CI workflow.
* Debug APK builds successfully with AGP 8.7.3 / Kotlin 2.0.21 / compileSdk 35.