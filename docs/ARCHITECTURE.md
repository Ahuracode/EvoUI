# Architecture

EvoUI is a pixel-art village world. The simulation lives in Rust; Android is a
renderer and control surface. Dependency direction is one-way: the UI reads
world snapshots and events, the core knows nothing about Android.

```
┌──────────────────────────── app (Android) ────────────────────────────┐
│  VillageActivity (launcher, only screen, Compose)                     │
│  ├─ Canvas pixel scene: terrain, houses, stick figures, events      │
│  ├─ pinch zoom / drag pan on the toroidal map                        │
│  └─ controls: pause, speed, new world, whole map; live stats         │
└───────────────────────────────┬───────────────────────────────────────┘
                                │ JNI (dev.evoui.villages.VillageEngine)
┌───────────────────────────────▼───────────────────────────────────────┐
│  rust/evoui-jni   cdylib bridge: world handle, grids, villages,      │
│                   events, stats                                      │
├───────────────────────────────────────────────────────────────────────┤
│  rust/evoui-core  simulation, no dependencies, deterministic/seed    │
│  ├─ 256×256 toroidal map, fertility → terrain grid                   │
│  ├─ villages: behavioural genome, lineage, population, energy        │
│  ├─ tick: harvest, upkeep, growth/starvation, expansion, drift       │
│  ├─ colonization: settlers found daughter villages (mutated traits)  │
│  ├─ battles: border-cell attacks, casualties, capture, extinction    │
│  └─ render.rs: same pixel sprites → RGB buffer / PNG (CLI demo)      │
└───────────────────────────────────────────────────────────────────────┘
```

## Rules in brief

* Traits (aggression, fertility, defence, expansion, mutation rate) are 0–1;
  daughters inherit them with mutation, and slow drift keeps old villages
  changing.
* Colonization needs population and energy thresholds; 30% of the parent
  leaves as settlers.
* Battle force = frontier population density × trait × luck; both sides take
  casualties, the winner captures the contested cell.
* Extinct villages free their territory. Recent visible events (battle,
  capture, colonize, extinction) are kept in a ring for animation.
