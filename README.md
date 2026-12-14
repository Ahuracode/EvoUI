# EvoUI — دهکده‌های پیکسلی (Pixel Villages)

**EvoUI is a pixel-art village world.** The app opens directly into the villages
scene: a 192×192 toroidal map (edges wrap) inhabited by villages that mutate,
found daughter villages and battle each other for land. The simulation core is
written in **Rust**; the Android app (Jetpack Compose) renders it as a living
pixel-art scene with a Persian interface.

[![Android CI](https://github.com/Ahuracode/EvoUI/actions/workflows/android.yml/badge.svg)](https://github.com/Ahuracode/EvoUI/actions/workflows/android.yml)

## Play in the browser (WebAssembly)

**https://ahuracode.github.io/EvoUI/** — the same Rust core compiled to
WebAssembly, rendered by the same Rust pixel renderer into a canvas.
Pause, speed, new world, mouse-wheel/pinch zoom and drag pan, live stats
and largest villages, Persian RTL pixel UI. No install needed.

## Download

- **arm64-v8a:** [EvoUI-arm64-v8a.apk](https://github.com/Ahuracode/EvoUI/releases/latest/download/EvoUI-arm64-v8a.apk)
- **universal:** [EvoUI-debug.apk](https://github.com/Ahuracode/EvoUI/releases/latest/download/EvoUI-debug.apk)

Package `dev.evoui.debug` · minSdk 27 · targetSdk 37 · no network permission · Persian (RTL-aware) UI.

```bash
adb install -r EvoUI-debug.apk
```

Every push to `main` is built by GitHub Actions and attached to the release, so no local toolchain is
needed to obtain the APK.

## The world

- Each village carries a behavioural genome — aggression, fertility, defence,
  expansion, mutation rate (all 0–1) — plus a Persian name, lineage and generation.
- Every tick a village harvests energy from its territory's fertility, pays
  upkeep, grows (or starves), expands into empty land, and its traits drift
  slowly through mutation.
- **Colonization:** when population and energy pass thresholds, 30% of the
  village leaves as settlers and founds a daughter village on empty land; the
  daughter inherits mutated traits and the parent's lineage.
- **Battles:** villages attack neighbouring border cells. Force = frontier
  population density × trait (aggression/defence) × luck; both sides bleed, the
  winner captures the cell. A village with no land or almost no people goes
  extinct and frees its territory.
- Lineages diverge through mutation, so the map fills with related-but-different
  cultures that fight whoever is adjacent.

## Pixel-art scene

- Terrain tiles: water with waves, grass, pine forest, snow-capped mountains,
  sand — with biome edge blending, texture variation and textured paths
  (Stardew Valley as terrain reference).
- **Architecture evolves with the genome** (Necesse as building reference):
  high fertility → farms, gardens, barns, granary; high defence → towers,
  palisade/stone walls, gate; high expansion → scattered outbuildings and
  development paths; high aggression → military camp, banners, training
  yard; generation/lineage → roof and flag variants. Building variety
  includes house variants, barn, granary, workshop, shrine/totem and market
  stall, all original in-code pixel sprites on a spaced grid.
- Animated stick-figure villagers with roles (آدمک پیکسلی): farmers swing a
  hoe in the fields, soldiers march the wall patrol with swords, migrants
  walk the development road with pack and cart, builders and woodcutters
  work their routes; settler caravans found daughter villages, and
  fire/smoke marks captured cells and extinct villages.
- **Zoom LOD** (RimWorld readability): close = full detail, medium =
  simplified buildings, whole map = village identity markers (lineage
  colour, dominant-trait icon, flag, name labels for the largest).
- Pinch to zoom (whole map ↔ street level), drag to pan on the toroidal map;
  the scene starts zoomed on the largest village. Pause / speed / new-world /
  whole-map controls, live stats and the largest villages with their traits.
- Layout follows pixel village / city-builder games (Necesse, Stardew
  Valley, Songs of Syx, RimWorld): houses on a spaced grid around a central
  plaza with a well, dirt paths to doors, fields outside, walls on the
  perimeter, trees kept clear of villages, door-height villagers —
  proportionate sizes, no overlaps, nothing messy. Panels, buttons and
  stats use a pixel visual language harmonised with the world; UI panels
  are fixed with solid backgrounds and the scene is clipped to its own box,
  so sprites never draw over the description or buttons.

## Code

- `rust/evoui-core` — the simulation, no dependencies, deterministic per seed
  (internal xoshiro256++ RNG). Also exposes the terrain grid and a ring of
  recent visible events (battle, capture, colonize, extinction) so renderers
  animate the real simulation, and `render.rs` draws the same pixel sprites to
  an RGB buffer with a dependency-free PNG encoder.
- `rust/evoui-jni` — JNI bridge (`cdylib`) exposing the world to
  `dev.evoui.villages.VillageEngine`.
- `rust/evoui-wasm` — raw `wasm32-unknown-unknown` exports (no
  wasm-bindgen, no dependencies): create/tick the world, render an RGBA
  frame with the core pixel renderer, read stats JSON from linear memory.
- `web/index.html` — the browser front-end (canvas + Persian RTL pixel UI).
  GitHub Actions (`.github/workflows/pages.yml`) builds the `.wasm` and
  deploys GitHub Pages on every push to `main`.
- `app/src/main/java/dev/evoui/villages/VillageActivity.kt` — the launcher
  activity and only screen: Compose Canvas pixel scene, pinch zoom / pan,
  stats. If the native library is missing in a local build, the screen
  explains instead of crashing.
- Headless demo and tests:

```bash
cd rust
cargo test --workspace                    # mutation, colonization, battles, determinism, wrap
cargo run --release -p evoui-core -- 1400 42 192 villages.png  # + pixel-art PNG snapshot
```

- Android native build: CI installs the NDK and runs `tools/build-rust-android.sh`
  (cargo-ndk, arm64-v8a + armeabi-v7a + x86_64 into `app/src/main/jniLibs/`), so
  release APKs carry `libevoui_jni.so`.

## Build

JDK 17, Android SDK 37.

```bash
./gradlew :app:assembleDebug         # app/build/outputs/apk/debug/
cd rust && cargo test --workspace    # simulation tests
```

Web version locally:

```bash
rustup target add wasm32-unknown-unknown
cargo build --release --manifest-path rust/Cargo.toml \
  -p evoui-wasm --target wasm32-unknown-unknown
cp rust/target/wasm32-unknown-unknown/release/evoui_wasm.wasm web/
python3 -m http.server -d web 8000   # http://localhost:8000
```

## History

EvoUI 2.0–3.1 also contained a NanoPond port as the main screen with villages
behind a menu. **3.2 removed NanoPond entirely** — code, tests, parity check
and navigation — and the pixel villages became the whole app.

## Documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Rust core, JNI bridge, Compose scene
- [docs/TESTING.md](docs/TESTING.md) — test inventory and how to run
- [CHANGELOG.md](CHANGELOG.md)
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)

## Licence

GPL-3.0 (`LICENSE`).
