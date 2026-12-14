//! EvoUI village simulation core.
//!
//! A large toroidal map inhabited by villages. Each village carries a
//! genome of behavioural traits (aggression, fertility, defence, expansion,
//! mutation rate). Villages harvest energy from their territory, grow,
//! expand into empty land, send out settlers that found daughter villages
//! with mutated traits, and battle neighbouring villages for contested
//! cells. Lineages diverge through mutation, so over time the map fills
//! with related-but-different cultures that cooperate with nobody and
//! fight whoever is adjacent.
//!
//! The simulation is fully deterministic for a given seed: the same seed
//! always produces the same history (see [`World::state_hash`]).

pub mod render;

/// Deterministic RNG (xoshiro256++ seeded through splitmix64).
#[derive(Clone, Debug)]
pub struct Rng {
    s: [u64; 4],
}

impl Rng {
    pub fn new(seed: u64) -> Self {
        let mut z = seed.wrapping_add(0x9E37_79B9_7F4A_7C15);
        let mut next = move || {
            z = z.wrapping_add(0x9E37_79B9_7F4A_7C15);
            let mut x = z;
            x = (x ^ (x >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
            x = (x ^ (x >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
            x ^ (x >> 31)
        };
        Rng { s: [next(), next(), next(), next()] }
    }

    pub fn next_u64(&mut self) -> u64 {
        let result = (self.s[0].wrapping_add(self.s[3])).rotate_left(23).wrapping_add(self.s[0]);
        let t = self.s[1] << 17;
        self.s[2] ^= self.s[0];
        self.s[3] ^= self.s[1];
        self.s[1] ^= self.s[2];
        self.s[0] ^= self.s[3];
        self.s[2] ^= t;
        self.s[3] = self.s[3].rotate_left(45);
        result
    }

    /// Uniform in [0, 1).
    pub fn f32(&mut self) -> f32 {
        (self.next_u64() >> 40) as f32 / (1u64 << 24) as f32
    }

    /// Uniform in [lo, hi).
    pub fn range(&mut self, lo: f32, hi: f32) -> f32 {
        lo + self.f32() * (hi - lo)
    }

    pub fn below(&mut self, n: usize) -> usize {
        if n == 0 { 0 } else { (self.next_u64() % n as u64) as usize }
    }

    pub fn chance(&mut self, p: f32) -> bool {
        self.f32() < p
    }
}

/// Behavioural genome of a village. Every trait is in [0, 1].
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Traits {
    /// How often the village attacks neighbours and how hard it hits.
    pub aggression: f32,
    /// Population growth rate.
    pub fertility: f32,
    /// How well the village holds contested cells.
    pub defense: f32,
    /// How fast the village claims empty land.
    pub expansion: f32,
    /// How strongly daughter villages (and slow drift) mutate.
    pub mutation_rate: f32,
}

impl Traits {
    pub fn random(rng: &mut Rng) -> Self {
        Traits {
            aggression: rng.range(0.15, 0.85),
            fertility: rng.range(0.2, 0.9),
            defense: rng.range(0.15, 0.85),
            expansion: rng.range(0.2, 0.9),
            mutation_rate: rng.range(0.05, 0.45),
        }
    }

    /// A mutated copy: every trait is perturbed by up to
    /// `mutation_rate * 0.6`, then clamped back into [0, 1]. With a
    /// mutation rate of 0 the copy is identical.
    pub fn mutated(&self, rng: &mut Rng) -> Self {
        let m = self.mutation_rate;
        let mut perturb = |v: f32| (v + rng.range(-1.0, 1.0) * m * 0.6).clamp(0.0, 1.0);
        Traits {
            aggression: perturb(self.aggression),
            fertility: perturb(self.fertility),
            defense: perturb(self.defense),
            expansion: perturb(self.expansion),
            mutation_rate: perturb(self.mutation_rate).clamp(0.01, 0.9),
        }
    }

    /// Slow in-place drift, applied rarely so a long-lived village still
    /// changes through mutation even without founding daughters.
    pub fn drift(&mut self, rng: &mut Rng) {
        *self = Traits {
            mutation_rate: self.mutation_rate,
            ..self.mutated(rng)
        };
        // Drift is gentler than founding mutation: pull halfway back is
        // implicit in the small call probability; keep values bounded.
    }
}

#[derive(Clone, Debug)]
pub struct Village {
    pub id: u32,
    /// Parent village id, or `None` for a founding village.
    pub parent: Option<u32>,
    /// Id of the founding ancestor; villages sharing a lineage are kin.
    pub lineage: u32,
    pub generation: u32,
    pub name: String,
    /// Centre of the founding site (map coordinates).
    pub center: (usize, usize),
    pub population: f32,
    pub energy: f32,
    pub traits: Traits,
    pub age_ticks: u64,
    pub alive: bool,
    /// Owned cell indices (into the world grid).
    cells: Vec<usize>,
    /// Sum of cell fertility over the territory, maintained incrementally.
    fertility_sum: f32,
}

impl Village {
    pub fn territory(&self) -> usize {
        self.cells.len()
    }

    /// How many pixel houses the village cluster shows: grows with
    /// population and territory, capped so huge villages stay readable.
    pub fn houses(&self) -> usize {
        let by_pop = (self.population / 260.0) as usize;
        let by_land = self.cells.len() / 90;
        (2 + by_pop + by_land).clamp(2, 26)
    }

    /// Radius (in map cells) of the built-up cluster around the plaza.
    /// Shared by renderers so layout, walls and patrols agree.
    pub fn cluster_radius(&self) -> f32 {
        // Capped: a huge territory becomes a denser city, not a sparse
        // sprawl that merges into neighbouring villages.
        ((self.territory() as f32 / std::f32::consts::PI).sqrt() * 0.62).clamp(2.6, 9.0)
    }

    /// Territory centroid in map coordinates, unwrapped around the
    /// founding centre so toroidal villages do not smear across the map.
    pub fn centroid(&self, width: usize, height: usize) -> (f32, f32) {
        if self.cells.is_empty() {
            return (self.center.0 as f32, self.center.1 as f32);
        }
        let (cx, cy) = (self.center.0 as i32, self.center.1 as i32);
        let (mut sx, mut sy) = (0i64, 0i64);
        for &cell in &self.cells {
            let (mut x, mut y) = ((cell % width) as i32, (cell / width) as i32);
            if x - cx > width as i32 / 2 { x -= width as i32; }
            if cx - x > width as i32 / 2 { x += width as i32; }
            if y - cy > height as i32 / 2 { y -= height as i32; }
            if cy - y > height as i32 / 2 { y += height as i32; }
            sx += x as i64;
            sy += y as i64;
        }
        let n = self.cells.len() as f32;
        (
            (sx as f32 / n).rem_euclid(width as f32),
            (sy as f32 / n).rem_euclid(height as f32),
        )
    }

    /// Colour hue in [0, 1) derived from lineage, so kin look alike.
    pub fn hue(&self) -> f32 {
        let mut h = (self.lineage as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15);
        h ^= h >> 29;
        (h % 360) as f32 / 360.0
    }
}


// --- Genome-evolved architecture (shared spec for Rust + Android) --------
//
// Design principles only (original sprites, no copied assets): building
// variety in the spirit of Necesse, village layout/growth in the spirit of
// Songs of Syx, defence in the spirit of Necesse, territory/identity
// readability in the spirit of RimWorld. A village's genome visibly shapes
// its architecture:
//
//   fertility  high -> farms, gardens, barns, granary
//   defense    high -> watchtowers, palisade walls, a gate
//   expansion  high -> scattered outbuildings beyond the ring + paths
//   aggression high -> military camp, banners, training yard
//   generation/lineage -> roof variant (0..4) and flag variant (0..4),
//                         so kin villages look related but not identical
//
// `village_buildings` is the composition (what exists); `village_layout`
// places it on the spaced plaza grid (where). Both are pure functions of
// the village, so every renderer mirrors the same village.

/// Kinds of building a village cluster can show.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum BuildingKind {
    House,
    Barn,
    Granary,
    Farm,
    Garden,
    Workshop,
    Shrine,
    MarketStall,
    Tower,
    Wall,
    Gate,
    MilitaryCamp,
    Banner,
    TrainingYard,
    Outbuilding,
}

impl BuildingKind {
    /// Footprint in map cells (width, height). Every footprint fits the
    /// 3.0 x 2.7 layout grid, so distinct slots can never overlap.
    pub fn footprint(&self) -> (f32, f32) {
        match self {
            BuildingKind::Farm | BuildingKind::Garden | BuildingKind::TrainingYard => (2.7, 2.0),
            BuildingKind::Tower | BuildingKind::Shrine | BuildingKind::Banner => (1.4, 2.4),
            BuildingKind::Gate => (2.2, 2.0),
            BuildingKind::Wall => (2.7, 0.8),
            _ => (2.6, 2.2),
        }
    }
    /// True for buildings that belong on the outer ring / perimeter.
    pub fn is_outer(&self) -> bool {
        matches!(
            self,
            BuildingKind::Farm
                | BuildingKind::Garden
                | BuildingKind::Tower
                | BuildingKind::Gate
                | BuildingKind::MilitaryCamp
                | BuildingKind::TrainingYard
                | BuildingKind::Outbuilding
        )
    }
}

/// One building in a village composition. `variant` (0..4) selects the
/// roof/flag/sprite variant derived from lineage + generation.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct BuildingSpec {
    pub kind: BuildingKind,
    pub variant: u8,
}

/// A building placed on the plaza grid. `dx`/`dy` are offsets in map cells
/// from the village centroid (plaza centre); the footprint is centred on
/// `(dx, dy)` horizontally and its base sits at `dy`.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct PlacedBuilding {
    pub kind: BuildingKind,
    pub variant: u8,
    pub dx: f32,
    pub dy: f32,
}

impl PlacedBuilding {
    /// Axis-aligned rect (x0, y0, x1, y1) in cell offsets, for overlap tests.
    pub fn rect(&self) -> (f32, f32, f32, f32) {
        let (w, h) = self.kind.footprint();
        (self.dx - w / 2.0, self.dy - h, self.dx + w / 2.0, self.dy)
    }
}

/// Roof variant 0..4 from lineage + generation: kin share a family look,
/// later generations drift to neighbouring variants.
pub fn roof_variant(v: &Village) -> u8 {
    ((v.lineage.wrapping_add(v.generation.wrapping_mul(1))) % 4) as u8
}

/// Flag/banner variant 0..4 from lineage alone (stable across generations,
/// so a lineage's banner is recognisable on the whole map).
pub fn flag_variant(v: &Village) -> u8 {
    ((v.lineage.wrapping_mul(7).wrapping_add(1)) % 4) as u8
}

/// Deterministic building composition for a village, from its genome,
/// generation, lineage, population and territory. Special (non-house)
/// buildings come first in priority order; houses fill the rest.
/// Thresholds (trait in [0,1]):
///   fertility  >= .55 farm+garden, >= .70 +barn+granary+2nd farm,
///              >= .85 +2nd garden+2nd barn
///   defense    >= .55 tower, >= .70 +gate+wall, >= .85 +2nd tower
///   aggression >= .55 2 banners, >= .70 +camp+training yard, >= .85 +2 banners
///   expansion  >= .60 1 outbuilding, >= .75 3, >= .90 5
///   workshop: pop > 600 or land > 80; shrine: gen >= 2 or pop > 900;
///   market stall: pop > 1000, or (expansion >= .65 and pop > 600).
pub fn village_buildings(v: &Village) -> Vec<BuildingSpec> {
    let t = &v.traits;
    let rv = roof_variant(v);
    let fv = flag_variant(v);
    let mut out: Vec<BuildingSpec> = Vec::new();
    let mut push = |kind: BuildingKind, n: usize, variant: u8| {
        for i in 0..n {
            out.push(BuildingSpec { kind, variant: (variant + i as u8) % 4 });
        }
    };
    // Civic core first (nearest the plaza in layout).
    if v.generation >= 2 || v.population > 900.0 {
        push(BuildingKind::Shrine, 1, fv);
    }
    if v.population > 1000.0 || (t.expansion >= 0.65 && v.population > 600.0) {
        push(BuildingKind::MarketStall, 1, rv);
    }
    if v.population > 600.0 || v.territory() > 80 {
        push(BuildingKind::Workshop, 1, rv);
    }
    // Fertility -> food architecture.
    if t.fertility >= 0.55 {
        push(BuildingKind::Farm, 1, rv);
        push(BuildingKind::Garden, 1, rv);
    }
    if t.fertility >= 0.70 {
        push(BuildingKind::Barn, 1, rv);
        push(BuildingKind::Granary, 1, rv);
        push(BuildingKind::Farm, 1, rv + 1);
    }
    if t.fertility >= 0.85 {
        push(BuildingKind::Garden, 1, rv + 1);
        push(BuildingKind::Barn, 1, rv + 1);
    }
    // Defense -> towers, gate, palisade.
    if t.defense >= 0.55 {
        push(BuildingKind::Tower, 1, fv);
    }
    if t.defense >= 0.70 {
        push(BuildingKind::Gate, 1, fv);
        push(BuildingKind::Wall, 1, fv);
    }
    if t.defense >= 0.85 {
        push(BuildingKind::Tower, 1, fv + 1);
    }
    // Aggression -> military architecture.
    if t.aggression >= 0.55 {
        push(BuildingKind::Banner, 2, fv);
    }
    if t.aggression >= 0.70 {
        push(BuildingKind::MilitaryCamp, 1, fv);
        push(BuildingKind::TrainingYard, 1, fv);
    }
    if t.aggression >= 0.85 {
        push(BuildingKind::Banner, 2, fv + 1);
    }
    // Expansion -> scattered outbuildings beyond the ring.
    let outbuildings = if t.expansion >= 0.90 {
        5
    } else if t.expansion >= 0.75 {
        3
    } else if t.expansion >= 0.60 {
        1
    } else {
        0
    };
    push(BuildingKind::Outbuilding, outbuildings, rv);
    // Houses last; layout caps the total to the slots that fit.
    push(BuildingKind::House, v.houses(), rv);
    out
}

/// Count of one kind in a composition (Android-mirror friendly).
pub fn building_count(specs: &[BuildingSpec], kind: BuildingKind) -> usize {
    specs.iter().filter(|b| b.kind == kind).count()
}

/// Place a village's buildings on the spaced plaza grid: slots every
/// 3.0 x 2.7 cells (footprints fit inside, so no two placed buildings
/// overlap), plaza slot kept clear, civic buildings nearest the plaza,
/// farms/towers/camp on the outer ring, outbuildings scattered beyond it
/// (expansion villages reach further). Deterministic jitter from village
/// id + slot keeps villages from looking stamped, without breaking the
/// spacing guarantee (jitter <= 0.12 cells, grid slack >= 0.3 cells).
pub fn village_layout(v: &Village) -> Vec<PlacedBuilding> {
    let specs = village_buildings(v);
    let radius = v.cluster_radius();
    let reach = radius + if v.traits.expansion >= 0.60 { 3.4 } else { 1.2 };
    // Candidate slots, nearest first.
    let mut slots: Vec<(f32, f32)> = Vec::new();
    let grid_r = (reach / 2.7) as i32 + 2;
    for gy in -grid_r..=grid_r {
        for gx in -grid_r..=grid_r {
            if gx == 0 && gy == 0 {
                continue; // plaza + well
            }
            if gx == 0 && gy == 1 {
                continue; // south approach: tall sprites here would cover the plaza
            }
            let seed = (v.id as u64).wrapping_mul(131)
                .wrapping_add(((gx * 17 + gy * 41) as i64) as u64);
            let jx = (crate::render::prand_pub(seed) - 0.5) * 0.24;
            let jy = (crate::render::prand_pub(seed ^ 0x9E37) - 0.5) * 0.16;
            let (dx, dy) = (gx as f32 * 3.0 + jx, gy as f32 * 2.7 + jy);
            if (dx * dx + dy * dy).sqrt() <= reach {
                slots.push((dx, dy));
            }
        }
    }
    slots.sort_by(|a, b| {
        (a.0 * a.0 + a.1 * a.1).partial_cmp(&(b.0 * b.0 + b.1 * b.1)).unwrap()
    });
    // Zone preference: inner kinds take nearest slots, outer kinds take the
    // farthest slots that still sit inside the ring, outbuildings the
    // farthest of all. Wall is drawn as a perimeter arc by renderers, so
    // it is composition-only and takes no slot.
    let mut used = vec![false; slots.len()];
    let mut placed: Vec<PlacedBuilding> = Vec::new();
    let take_slot = |used: &mut Vec<bool>, outer: bool, far: bool| -> Option<(f32, f32)> {
        let idxs: Vec<usize> = if far || outer {
            (0..slots.len()).rev().collect()
        } else {
            (0..slots.len()).collect()
        };
        for i in idxs {
            if used[i] {
                continue;
            }
            let (dx, dy) = slots[i];
            let d = (dx * dx + dy * dy).sqrt();
            let ok = if far {
                d > radius + 0.8
            } else if outer {
                d > radius * 0.45
            } else {
                true
            };
            if ok {
                used[i] = true;
                return Some((dx, dy));
            }
        }
        // Fallback: any free slot (small villages still show their genome).
        for i in 0..slots.len() {
            if !used[i] {
                used[i] = true;
                return Some(slots[i]);
            }
        }
        None
    };
    for spec in &specs {
        if spec.kind == BuildingKind::Wall {
            continue;
        }
        let far = spec.kind == BuildingKind::Outbuilding;
        let outer = spec.kind.is_outer() && !far;
        // Houses yield slots to genome buildings: stop once slots run out,
        // but always keep at least the specials already placed.
        if let Some((dx, dy)) = take_slot(&mut used, outer, far) {
            placed.push(PlacedBuilding { kind: spec.kind, variant: spec.variant, dx, dy });
        }
    }
    placed
}

// --- Zoom level-of-detail ---------------------------------------------------
//
// Readability at every zoom (RimWorld principle): close shows full pixel
// sprites and role animation, medium simplifies buildings to silhouettes,
// whole-map keeps only identity markers (flag + colour blob) per village.

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Lod {
    Close,
    Medium,
    WholeMap,
}

impl Lod {
    /// From render scale in screen pixels per map cell.
    /// `>= 8` Close, `>= 3.5` Medium, below that WholeMap.
    pub fn from_scale(px_per_cell: f32) -> Lod {
        if px_per_cell >= 8.0 {
            Lod::Close
        } else if px_per_cell >= 3.5 {
            Lod::Medium
        } else {
            Lod::WholeMap
        }
    }
    pub fn from_tile(tile: usize) -> Lod {
        Lod::from_scale(tile as f32)
    }
}

// --- Villager roles ---------------------------------------------------------
//
// Role animation principles (Necesse + Stardew): each role walks a route
// tied to its job instead of orbiting the plaza — farmers home<->field
// with a tool swing, soldiers patrol the wall, migrants walk the road out
// of the village with a pack/cart, builders go plaza<->workshop/houses,
// woodcutters head to the treeline.

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum VillagerRole {
    Farmer,
    Soldier,
    Migrant,
    Builder,
    Woodcutter,
    Villager,
}

/// Deterministic role for the `index`-th animated villager of a village.
/// The first roles are guaranteed so every village reads as alive; extra
/// soldiers/farmers appear with high aggression/defense/fertility.
pub fn villager_role(v: &Village, index: usize) -> VillagerRole {
    let t = &v.traits;
    match index {
        0 => VillagerRole::Farmer,
        1 => {
            if t.aggression >= 0.40 || t.defense >= 0.50 {
                VillagerRole::Soldier
            } else {
                VillagerRole::Builder
            }
        }
        2 => VillagerRole::Migrant,
        3 => VillagerRole::Builder,
        4 => VillagerRole::Woodcutter,
        5 => {
            if t.aggression >= 0.65 {
                VillagerRole::Soldier
            } else if t.fertility >= 0.60 {
                VillagerRole::Farmer
            } else {
                VillagerRole::Villager
            }
        }
        6 => {
            if t.fertility >= 0.70 {
                VillagerRole::Farmer
            } else {
                VillagerRole::Villager
            }
        }
        _ => VillagerRole::Villager,
    }
}

#[derive(Clone, Debug)]
pub struct Config {
    pub width: usize,
    pub height: usize,
    pub initial_villages: usize,
    pub max_villages: usize,
    pub seed: u64,
}

impl Default for Config {
    fn default() -> Self {
        Config {
            width: 192,
            height: 192,
            initial_villages: 16,
            max_villages: 260,
            seed: 42,
        }
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Stats {
    pub tick: u64,
    pub villages_alive: usize,
    pub villages_founded: u64,
    pub battles: u64,
    pub cells_captured: u64,
    pub extinctions: u64,
    pub total_population: f32,
    pub claimed_cells: usize,
}

/// Terrain tile kinds, derived from land fertility at world creation.
/// The numeric values are part of the JNI/rendering contract.
pub mod terrain {
    pub const WATER: u8 = 0;
    pub const GRASS: u8 = 1;
    pub const FOREST: u8 = 2;
    pub const MOUNTAIN: u8 = 3;
    pub const SAND: u8 = 4;
}

/// Something visible happened in the world. Renderers (Android pixel-art
/// scene, CLI PNG) animate these: battle flashes, marching soldiers,
/// settler caravans, smoke over a dying village.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum EventKind {
    Battle = 0,
    Capture = 1,
    Colonize = 2,
    Extinction = 3,
}

#[derive(Clone, Copy, Debug)]
pub struct Event {
    pub kind: EventKind,
    pub tick: u64,
    /// Where it happened (battle/capture cell, new village, dead village).
    pub x: usize,
    pub y: usize,
    /// Origin for movement events (parent village centre for Colonize,
    /// attacker centre for Battle); equal to (x, y) otherwise.
    pub from_x: usize,
    pub from_y: usize,
    pub village: u32,
    pub other: u32,
}

pub(crate) const EMPTY: u32 = u32::MAX;
/// People one territory cell can support.
const CAPACITY_PER_CELL: f32 = 12.0;
/// Population needed before a village sends out settlers.
const COLONIZE_POPULATION: f32 = 600.0;
/// Energy a founding expedition costs the parent.
const COLONIZE_ENERGY: f32 = 350.0;
/// Fraction of the parent population that leaves as settlers.
const SETTLER_FRACTION: f32 = 0.3;

const NAME_A: &[&str] = &[
    "آباد", "شهر", "ده", "قلعه", "باغ", "چشمه", "کوه", "دشت", "رود", "خورشید", "ماه", "ستاره",
    "گل", "سنگ", "باد", "آتش", "برف", "جنگل", "صحرا", "دریا",
];
const NAME_B: &[&str] = &[
    "نو", "کهنه", "بزرگ", "کوچک", "سبز", "سرخ", "زرین", "سیمین", "آرام", "تند", "بلند", "ژرف",
    "روشن", "تاریک", "آزاد", "استوار",
];

fn village_name(rng: &mut Rng) -> String {
    format!(
        "{}‌{}",
        NAME_A[rng.below(NAME_A.len())],
        NAME_B[rng.below(NAME_B.len())]
    )
}

pub struct World {
    config: Config,
    rng: Rng,
    /// Owner village id per cell, or EMPTY.
    owner: Vec<u32>,
    /// Position of each cell inside its owner's `cells` vec (for O(1) removal).
    pos_in_owner: Vec<i32>,
    /// Static land fertility per cell in [0.2, 1.4].
    fertility: Vec<f32>,
    /// Terrain kind per cell (see [`terrain`]).
    terrain: Vec<u8>,
    /// Recent visible events, oldest first, capped.
    events: Vec<Event>,
    villages: Vec<Village>,
    stats: Stats,
}

impl World {
    pub fn new(config: Config) -> Self {
        let mut rng = Rng::new(config.seed);
        let n = config.width * config.height;
        // Fertility: coarse random blobs smoothed by neighbour averaging,
        // so some regions are worth fighting over.
        let mut fertility: Vec<f32> = (0..n).map(|_| rng.range(0.2, 1.4)).collect();
        for _ in 0..2 {
            let prev = fertility.clone();
            for y in 0..config.height {
                for x in 0..config.width {
                    let i = y * config.width + x;
                    let l = prev[y * config.width + (x + config.width - 1) % config.width];
                    let r = prev[y * config.width + (x + 1) % config.width];
                    let u = prev[((y + config.height - 1) % config.height) * config.width + x];
                    let d = prev[((y + 1) % config.height) * config.width + x];
                    fertility[i] = (prev[i] * 2.0 + l + r + u + d) / 6.0;
                }
            }
        }
        // Terrain from fertility + deterministic speckle: dry lowlands are
        // water/sand, rich land grows forest, the richest ridges are rock.
        // Percentile thresholds: smoothing narrows the fertility range, so
        // fixed cut-offs would make water/mountains vanish on some seeds.
        let mut sorted = fertility.clone();
        sorted.sort_by(|a, b| a.partial_cmp(b).unwrap());
        let pct = |p: f32| sorted[((sorted.len() as f32 * p) as usize).min(sorted.len() - 1)];
        let (water_t, sand_t, forest_t, mountain_t) = (pct(0.07), pct(0.13), pct(0.82), pct(0.94));
        let terrain: Vec<u8> = fertility
            .iter()
            .enumerate()
            .map(|(i, &f)| {
                let mut h = (i as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15) ^ config.seed;
                h ^= h >> 29;
                let speckle = (h % 100) as f32 / 100.0;
                if f <= water_t {
                    terrain::WATER
                } else if f <= sand_t {
                    terrain::SAND
                } else if f >= mountain_t && speckle < 0.8 {
                    terrain::MOUNTAIN
                } else if f >= forest_t && speckle < 0.85 {
                    terrain::FOREST
                } else {
                    terrain::GRASS
                }
            })
            .collect();
        let mut world = World {
            owner: vec![EMPTY; n],
            pos_in_owner: vec![-1; n],
            fertility,
            terrain,
            events: Vec::new(),
            villages: Vec::new(),
            stats: Stats::default(),
            rng,
            config,
        };
        for _ in 0..world.config.initial_villages {
            if let Some((x, y)) = world.find_empty_site(6) {
                let traits = Traits::random(&mut world.rng);
                world.found_village(x, y, None, traits, 220.0, 500.0);
            }
        }
        world.refresh_stats();
        world
    }

    pub fn config(&self) -> &Config {
        &self.config
    }

    pub fn stats(&self) -> Stats {
        self.stats
    }

    pub fn villages(&self) -> &[Village] {
        &self.villages
    }

    pub fn alive_villages(&self) -> impl Iterator<Item = &Village> {
        self.villages.iter().filter(|v| v.alive)
    }

    /// Owner grid as village ids, -1 for empty land. Row-major.
    /// Raw owner ids (`EMPTY` = unclaimed); renderer fast path, no alloc.
    pub(crate) fn owner_raw(&self) -> &[u32] {
        &self.owner
    }

    pub fn owner_grid(&self) -> Vec<i32> {
        self.owner
            .iter()
            .map(|&o| if o == EMPTY { -1 } else { o as i32 })
            .collect()
    }

    /// Terrain kind per cell, row-major (see [`terrain`]).
    pub fn terrain_grid(&self) -> &[u8] {
        &self.terrain
    }

    /// Land fertility per cell in [0.2, 1.4], row-major.
    pub fn fertility_grid(&self) -> &[f32] {
        &self.fertility
    }

    /// Visible events from the last `max_age` ticks, oldest first.
    pub fn recent_events(&self, max_age: u64) -> Vec<Event> {
        let since = self.stats.tick.saturating_sub(max_age);
        self.events.iter().copied().filter(|e| e.tick >= since).collect()
    }

    fn push_event(&mut self, event: Event) {
        self.events.push(event);
        if self.events.len() > 2048 {
            self.events.drain(..1024);
        }
    }

    fn idx(&self, x: usize, y: usize) -> usize {
        (y % self.config.height) * self.config.width + (x % self.config.width)
    }

    fn neighbours(&self, cell: usize) -> [usize; 4] {
        let (w, h) = (self.config.width, self.config.height);
        let (x, y) = (cell % w, cell / w);
        [
            y * w + (x + w - 1) % w,
            y * w + (x + 1) % w,
            ((y + h - 1) % h) * w + x,
            ((y + 1) % h) * w + x,
        ]
    }

    fn claim(&mut self, village: u32, cell: usize) {
        let old = self.owner[cell];
        if old == village {
            return;
        }
        if old != EMPTY {
            self.release(old, cell);
        }
        self.owner[cell] = village;
        let v = &mut self.villages[village as usize];
        self.pos_in_owner[cell] = v.cells.len() as i32;
        v.cells.push(cell);
        v.fertility_sum += self.fertility[cell];
    }

    fn release(&mut self, village: u32, cell: usize) {
        let pos = self.pos_in_owner[cell];
        debug_assert!(pos >= 0);
        let v = &mut self.villages[village as usize];
        let last = *v.cells.last().unwrap();
        v.cells.swap_remove(pos as usize);
        if last != cell {
            self.pos_in_owner[last] = pos;
        }
        v.fertility_sum -= self.fertility[cell];
        self.owner[cell] = EMPTY;
        self.pos_in_owner[cell] = -1;
    }

    /// Find a random site whose radius-`r` disc is completely empty.
    fn find_empty_site(&mut self, r: i32) -> Option<(usize, usize)> {
        let (w, h) = (self.config.width as i32, self.config.height as i32);
        for _ in 0..80 {
            let x = self.rng.below(w as usize) as i32;
            let y = self.rng.below(h as usize) as i32;
            let mut ok = true;
            'disc: for dy in -r..=r {
                for dx in -r..=r {
                    if dx * dx + dy * dy > r * r {
                        continue;
                    }
                    let cx = (x + dx).rem_euclid(w) as usize;
                    let cy = (y + dy).rem_euclid(h) as usize;
                    if self.owner[cy * self.config.width + cx] != EMPTY {
                        ok = false;
                        break 'disc;
                    }
                }
            }
            if ok {
                return Some((x as usize, y as usize));
            }
        }
        None
    }

    fn found_village(
        &mut self,
        x: usize,
        y: usize,
        parent: Option<u32>,
        traits: Traits,
        population: f32,
        energy: f32,
    ) -> u32 {
        let id = self.villages.len() as u32;
        let (lineage, generation) = match parent {
            Some(p) => {
                let pv = &self.villages[p as usize];
                (pv.lineage, pv.generation + 1)
            }
            None => (id, 0),
        };
        let name = village_name(&mut self.rng);
        self.villages.push(Village {
            id,
            parent,
            lineage,
            generation,
            name,
            center: (x, y),
            population,
            energy,
            traits,
            age_ticks: 0,
            alive: true,
            cells: Vec::new(),
            fertility_sum: 0.0,
        });
        // Founding disc of radius 2.
        for dy in -2i32..=2 {
            for dx in -2i32..=2 {
                if dx * dx + dy * dy <= 5 {
                    let cx = (x as i32 + dx).rem_euclid(self.config.width as i32) as usize;
                    let cy = (y as i32 + dy).rem_euclid(self.config.height as i32) as usize;
                    let cell = self.idx(cx, cy);
                    if self.owner[cell] == EMPTY {
                        self.claim(id, cell);
                    }
                }
            }
        }
        self.stats.villages_founded += 1;
        id
    }

    /// Advance the simulation one tick.
    pub fn tick(&mut self) {
        self.stats.tick += 1;
        let ids: Vec<u32> = self
            .villages
            .iter()
            .filter(|v| v.alive)
            .map(|v| v.id)
            .collect();
        for id in ids {
            if !self.villages[id as usize].alive {
                continue;
            }
            self.village_turn(id);
        }
        self.refresh_stats();
    }

    pub fn run(&mut self, ticks: u64) {
        for _ in 0..ticks {
            self.tick();
        }
    }

    fn village_turn(&mut self, id: u32) {
        // --- harvest, upkeep, growth -------------------------------------
        {
            let v = &mut self.villages[id as usize];
            v.age_ticks += 1;
            let harvest = v.fertility_sum * 1.6;
            let upkeep = v.population * 0.012;
            v.energy = (v.energy + harvest - upkeep).clamp(-500.0, 20_000.0);
            let capacity = (v.cells.len() as f32 * CAPACITY_PER_CELL).max(1.0);
            if v.energy > 0.0 {
                let growth = v.population * v.traits.fertility * 0.012
                    * (1.0 - v.population / capacity).max(0.0);
                v.population += growth;
            } else {
                // Starvation.
                v.population *= 0.97;
            }
            // Slow mutation drift.
            if self.rng.chance(0.002) {
                let mut t = v.traits;
                t.drift(&mut self.rng);
                v.traits = t;
            }
        }
        if self.check_extinct(id) {
            return;
        }

        // --- expansion into empty land -----------------------------------
        let expansion = self.villages[id as usize].traits.expansion;
        let attempts = 1 + (expansion * 3.0) as usize;
        for _ in 0..attempts {
            if self.villages[id as usize].energy < 4.0 {
                break;
            }
            if let Some(cell) = self.frontier_cell(id, EMPTY) {
                self.claim(id, cell);
                self.villages[id as usize].energy -= 4.0;
            }
        }

        // --- colonize: found a daughter village --------------------------
        let (pop, energy, alive_count) = {
            let v = &self.villages[id as usize];
            (v.population, v.energy, self.stats.villages_alive)
        };
        if pop > COLONIZE_POPULATION
            && energy > COLONIZE_ENERGY
            && alive_count < self.config.max_villages
            && self.rng.chance(0.25)
        {
            if let Some((x, y)) = self.find_empty_site(5) {
                let parent_traits = self.villages[id as usize].traits;
                let child_traits = parent_traits.mutated(&mut self.rng);
                let settlers = pop * SETTLER_FRACTION;
                {
                    let v = &mut self.villages[id as usize];
                    v.population -= settlers;
                    v.energy -= COLONIZE_ENERGY;
                }
                let (px, py) = self.villages[id as usize].center;
                let child = self.found_village(x, y, Some(id), child_traits, settlers, 300.0);
                self.push_event(Event {
                    kind: EventKind::Colonize,
                    tick: self.stats.tick,
                    x,
                    y,
                    from_x: px,
                    from_y: py,
                    village: child,
                    other: id,
                });
            }
        }

        // --- battle a neighbour ------------------------------------------
        let aggression = self.villages[id as usize].traits.aggression;
        let attacks = if self.rng.chance(aggression) {
            1 + (aggression * 3.0) as usize
        } else {
            0
        };
        for _ in 0..attacks {
            self.battle_once(id);
            if !self.villages[id as usize].alive {
                return;
            }
        }
        self.check_extinct(id);
    }

    /// A random cell adjacent to `id`'s territory owned by `wanted`
    /// (EMPTY for empty land, or any enemy when `wanted == u32::MAX - 1`).
    fn frontier_cell(&mut self, id: u32, wanted: u32) -> Option<usize> {
        let cells_len = self.villages[id as usize].cells.len();
        if cells_len == 0 {
            return None;
        }
        for _ in 0..24 {
            let cell = self.villages[id as usize].cells[self.rng.below(cells_len)];
            let ns = self.neighbours(cell);
            let n = ns[self.rng.below(4)];
            let o = self.owner[n];
            let hit = if wanted == EMPTY {
                o == EMPTY
            } else {
                o != EMPTY && o != id
            };
            if hit {
                return Some(n);
            }
        }
        None
    }

    /// One contested-cell battle between `attacker` and whoever owns a
    /// random border cell. Returns true if a battle happened.
    fn battle_once(&mut self, attacker: u32) -> bool {
        let Some(cell) = self.frontier_cell(attacker, EMPTY - 1) else {
            return false;
        };
        let defender = self.owner[cell];
        if defender == EMPTY || defender == attacker {
            return false;
        }
        self.stats.battles += 1;
        {
            let (ax, ay) = self.villages[attacker as usize].center;
            self.push_event(Event {
                kind: EventKind::Battle,
                tick: self.stats.tick,
                x: cell % self.config.width,
                y: cell / self.config.width,
                from_x: ax,
                from_y: ay,
                village: attacker,
                other: defender,
            });
        }
        let (a_pop, a_agg, a_cells) = {
            let v = &self.villages[attacker as usize];
            (v.population, v.traits.aggression, v.cells.len().max(1) as f32)
        };
        let (d_pop, d_def, d_cells) = {
            let v = &self.villages[defender as usize];
            (v.population, v.traits.defense, v.cells.len().max(1) as f32)
        };
        // Force each side can bring to one border cell: population density
        // on the frontier, scaled by the relevant trait and luck.
        let a_force = (a_pop / a_cells.sqrt()) * (0.4 + a_agg) * self.rng.range(0.6, 1.4);
        let d_force = (d_pop / d_cells.sqrt()) * (0.4 + d_def) * self.rng.range(0.6, 1.4);
        // Both sides bleed; the weaker bleeds more.
        let total = a_force + d_force + f32::EPSILON;
        self.villages[attacker as usize].population =
            (a_pop - d_force / total * 14.0).max(0.0);
        self.villages[defender as usize].population =
            (d_pop - a_force / total * 14.0).max(0.0);
        if a_force > d_force {
            self.claim(attacker, cell);
            self.stats.cells_captured += 1;
            let (ax, ay) = self.villages[attacker as usize].center;
            self.push_event(Event {
                kind: EventKind::Capture,
                tick: self.stats.tick,
                x: cell % self.config.width,
                y: cell / self.config.width,
                from_x: ax,
                from_y: ay,
                village: attacker,
                other: defender,
            });
            self.check_extinct(defender);
        }
        true
    }

    fn check_extinct(&mut self, id: u32) -> bool {
        let v = &self.villages[id as usize];
        if v.alive && (v.cells.is_empty() || v.population < 5.0) {
            let cells = std::mem::take(&mut self.villages[id as usize].cells);
            for cell in cells {
                self.owner[cell] = EMPTY;
                self.pos_in_owner[cell] = -1;
            }
            let v = &mut self.villages[id as usize];
            v.fertility_sum = 0.0;
            v.population = 0.0;
            v.alive = false;
            self.stats.extinctions += 1;
            let (cx, cy) = self.villages[id as usize].center;
            self.push_event(Event {
                kind: EventKind::Extinction,
                tick: self.stats.tick,
                x: cx,
                y: cy,
                from_x: cx,
                from_y: cy,
                village: id,
                other: id,
            });
            true
        } else {
            false
        }
    }

    fn refresh_stats(&mut self) {
        let mut alive = 0usize;
        let mut pop = 0.0f32;
        let mut claimed = 0usize;
        for v in &self.villages {
            if v.alive {
                alive += 1;
                pop += v.population;
                claimed += v.cells.len();
            }
        }
        self.stats.villages_alive = alive;
        self.stats.total_population = pop;
        self.stats.claimed_cells = claimed;
    }

    /// FNV-1a hash of the full state; equal seeds give equal hashes.
    pub fn state_hash(&self) -> u64 {
        let mut h: u64 = 0xcbf2_9ce4_8422_2325;
        let mut mix = |x: u64| {
            h ^= x;
            h = h.wrapping_mul(0x0000_0100_0000_01b3);
        };
        mix(self.stats.tick);
        for &o in &self.owner {
            mix(o as u64);
        }
        for v in &self.villages {
            mix(v.id as u64);
            mix(v.alive as u64);
            mix(v.population.to_bits() as u64);
            mix(v.energy.to_bits() as u64);
            mix(v.traits.aggression.to_bits() as u64);
            mix(v.traits.fertility.to_bits() as u64);
            mix(v.traits.defense.to_bits() as u64);
            mix(v.traits.expansion.to_bits() as u64);
            mix(v.traits.mutation_rate.to_bits() as u64);
        }
        h
    }

    /// Downsampled ASCII map: one char per block, letter by lineage,
    /// '.' for empty land. Useful for the CLI demo and logs.
    pub fn ascii_map(&self, cols: usize, rows: usize) -> String {
        let (w, h) = (self.config.width, self.config.height);
        let mut out = String::new();
        for r in 0..rows {
            for c in 0..cols {
                let x0 = c * w / cols;
                let y0 = r * h / rows;
                let x1 = ((c + 1) * w / cols).max(x0 + 1);
                let y1 = ((r + 1) * h / rows).max(y0 + 1);
                // Majority owner in the block.
                let mut best: i32 = -1;
                let mut best_n = 0usize;
                let mut counts: Vec<(u32, usize)> = Vec::new();
                for y in y0..y1 {
                    for x in x0..x1 {
                        let o = self.owner[y * w + x];
                        if o == EMPTY {
                            continue;
                        }
                        match counts.iter_mut().find(|(id, _)| *id == o) {
                            Some(e) => e.1 += 1,
                            None => counts.push((o, 1)),
                        }
                    }
                }
                for (id, n) in counts {
                    if n > best_n {
                        best_n = n;
                        best = id as i32;
                    }
                }
                if best < 0 {
                    out.push('.');
                } else {
                    let lineage = self.villages[best as usize].lineage;
                    let ch = (b'A' + (lineage % 26) as u8) as char;
                    out.push(ch);
                }
            }
            out.push('\n');
        }
        out
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn small(seed: u64) -> World {
        World::new(Config {
            width: 96,
            height: 96,
            initial_villages: 10,
            max_villages: 120,
            seed,
        })
    }

    #[test]
    fn mutation_changes_traits_within_bounds() {
        let mut rng = Rng::new(7);
        let base = Traits {
            aggression: 0.5,
            fertility: 0.5,
            defense: 0.5,
            expansion: 0.5,
            mutation_rate: 0.4,
        };
        let mut changed = 0;
        for _ in 0..200 {
            let m = base.mutated(&mut rng);
            for v in [m.aggression, m.fertility, m.defense, m.expansion, m.mutation_rate] {
                assert!((0.0..=1.0).contains(&v), "trait out of bounds: {v}");
            }
            if m != base {
                changed += 1;
            }
        }
        assert!(changed > 150, "mutation rarely changed traits: {changed}/200");
        // Zero mutation rate => identical copy (except mutation_rate clamp).
        let frozen = Traits { mutation_rate: 0.0, ..base };
        let m = frozen.mutated(&mut rng);
        assert_eq!(m.aggression, base.aggression);
        assert_eq!(m.fertility, base.fertility);
    }

    #[test]
    fn villages_colonize_and_found_daughters() {
        let mut w = small(42);
        let founded0 = w.stats().villages_founded;
        w.run(1500);
        let s = w.stats();
        assert!(
            s.villages_founded > founded0 + 5,
            "expected colonization, founded {} -> {}",
            founded0,
            s.villages_founded
        );
        // Daughters exist with a parent and generation >= 1, kin share lineage.
        let daughter = w
            .villages()
            .iter()
            .find(|v| v.parent.is_some())
            .expect("a daughter village");
        assert!(daughter.generation >= 1);
        let parent = &w.villages()[daughter.parent.unwrap() as usize];
        assert_eq!(daughter.lineage, parent.lineage);
    }

    #[test]
    fn battles_happen_and_capture_territory() {
        let mut w = small(1234);
        w.run(2500);
        let s = w.stats();
        assert!(s.battles > 0, "no battles in 2500 ticks");
        assert!(s.cells_captured > 0, "no territory ever captured");
    }

    #[test]
    fn weaker_village_loses_cells_to_stronger() {
        // Hand-built duel: a huge aggressive village next to a tiny one.
        let mut w = World::new(Config {
            width: 64,
            height: 64,
            initial_villages: 0,
            max_villages: 10,
            seed: 9,
        });
        let strong = w.found_village(
            20,
            32,
            None,
            Traits { aggression: 1.0, fertility: 0.5, defense: 0.5, expansion: 0.0, mutation_rate: 0.1 },
            5000.0,
            5000.0,
        );
        let weak = w.found_village(
            27,
            32,
            None,
            Traits { aggression: 0.0, fertility: 0.5, defense: 0.0, expansion: 0.0, mutation_rate: 0.1 },
            60.0,
            500.0,
        );
        // Grow both until they touch, then let them fight.
        for _ in 0..400 {
            w.tick();
            // Keep the strong village strong and expansion off for the weak.
            w.villages[strong as usize].population = 5000.0;
            w.villages[strong as usize].energy = 5000.0;
        }
        let weak_cells = w.villages[weak as usize].territory();
        assert!(
            !w.villages[weak as usize].alive || weak_cells < 13,
            "weak village kept all its land: {weak_cells} cells"
        );
        assert!(w.stats().battles > 0);
    }

    #[test]
    fn deterministic_same_seed_same_hash() {
        let mut a = small(2024);
        let mut b = small(2024);
        a.run(600);
        b.run(600);
        assert_eq!(a.state_hash(), b.state_hash());
        let mut c = small(2025);
        c.run(600);
        assert_ne!(a.state_hash(), c.state_hash());
    }

    #[test]
    fn map_wraps_toroidally() {
        let mut w = World::new(Config {
            width: 32,
            height: 32,
            initial_villages: 0,
            max_villages: 10,
            seed: 3,
        });
        // Found at the corner: the disc must wrap to the far edges.
        let id = w.found_village(0, 0, None, Traits::random(&mut Rng::new(1)), 200.0, 500.0);
        assert_eq!(w.owner[w.idx(31, 0)], id, "west wrap missing");
        assert_eq!(w.owner[w.idx(0, 31)], id, "north wrap missing");
        assert_eq!(w.owner[w.idx(31, 31)], id, "corner wrap missing");
    }

    #[test]
    fn big_map_runs_and_fills() {
        let mut w = World::new(Config::default()); // 192x192
        w.run(800);
        let s = w.stats();
        assert!(s.villages_alive > 10, "alive={}", s.villages_alive);
        assert!(s.claimed_cells > 3000, "claimed={}", s.claimed_cells);
        assert!(s.total_population > 5000.0);
    }

    #[test]
    fn extinction_frees_land() {
        let mut w = World::new(Config {
            width: 48,
            height: 48,
            initial_villages: 0,
            max_villages: 10,
            seed: 5,
        });
        let id = w.found_village(24, 24, None, Traits::random(&mut Rng::new(2)), 100.0, 0.0);
        w.villages[id as usize].population = 1.0;
        w.tick();
        assert!(!w.villages[id as usize].alive);
        assert_eq!(w.stats().extinctions, 1);
        assert!(w.owner_grid().iter().all(|&o| o == -1));
    }

    fn test_village(traits: Traits, population: f32, land: usize) -> Village {
        Village {
            id: 7,
            parent: None,
            lineage: 3,
            generation: 2,
            name: "test".into(),
            center: (50, 50),
            population,
            energy: 1000.0,
            traits,
            age_ticks: 0,
            alive: true,
            cells: (0..land).collect(),
            fertility_sum: 0.0,
        }
    }

    fn calm() -> Traits {
        Traits { aggression: 0.2, fertility: 0.3, defense: 0.2, expansion: 0.3, mutation_rate: 0.1 }
    }

    #[test]
    fn high_fertility_yields_farms_barns_granary() {
        let v = test_village(Traits { fertility: 0.92, ..calm() }, 2000.0, 500);
        let specs = village_buildings(&v);
        assert!(building_count(&specs, BuildingKind::Farm) >= 2);
        assert!(building_count(&specs, BuildingKind::Garden) >= 2);
        assert!(building_count(&specs, BuildingKind::Barn) >= 1);
        assert_eq!(building_count(&specs, BuildingKind::Granary), 1);
        // A low-fertility village gets none of them.
        let poor = village_buildings(&test_village(calm(), 2000.0, 500));
        assert_eq!(building_count(&poor, BuildingKind::Farm), 0);
        assert_eq!(building_count(&poor, BuildingKind::Barn), 0);
    }

    #[test]
    fn high_defense_yields_towers_gate_wall() {
        let v = test_village(Traits { defense: 0.92, ..calm() }, 2000.0, 500);
        let specs = village_buildings(&v);
        assert!(building_count(&specs, BuildingKind::Tower) >= 2);
        assert_eq!(building_count(&specs, BuildingKind::Gate), 1);
        assert_eq!(building_count(&specs, BuildingKind::Wall), 1);
        let open = village_buildings(&test_village(calm(), 2000.0, 500));
        assert_eq!(building_count(&open, BuildingKind::Tower), 0);
        assert_eq!(building_count(&open, BuildingKind::Gate), 0);
    }

    #[test]
    fn high_aggression_yields_camp_banners_training() {
        let v = test_village(Traits { aggression: 0.92, ..calm() }, 2000.0, 500);
        let specs = village_buildings(&v);
        assert_eq!(building_count(&specs, BuildingKind::MilitaryCamp), 1);
        assert_eq!(building_count(&specs, BuildingKind::TrainingYard), 1);
        assert!(building_count(&specs, BuildingKind::Banner) >= 4);
        let peaceful = village_buildings(&test_village(calm(), 2000.0, 500));
        assert_eq!(building_count(&peaceful, BuildingKind::MilitaryCamp), 0);
        assert_eq!(building_count(&peaceful, BuildingKind::Banner), 0);
    }

    #[test]
    fn high_expansion_yields_scattered_outbuildings() {
        let v = test_village(Traits { expansion: 0.95, ..calm() }, 2000.0, 500);
        assert_eq!(building_count(&village_buildings(&v), BuildingKind::Outbuilding), 5);
        let layout = village_layout(&v);
        let radius = v.cluster_radius();
        for b in layout.iter().filter(|b| b.kind == BuildingKind::Outbuilding) {
            assert!(
                (b.dx * b.dx + b.dy * b.dy).sqrt() > radius,
                "outbuilding not scattered beyond the ring: {b:?} radius {radius}"
            );
        }
    }

    #[test]
    fn layout_never_overlaps_and_is_deterministic() {
        // Extreme genome: every building type at once, several sizes.
        let extreme = Traits {
            aggression: 0.95, fertility: 0.95, defense: 0.95,
            expansion: 0.95, mutation_rate: 0.1,
        };
        for land in [30usize, 120, 500, 2000] {
            let v = test_village(extreme, 3000.0, land);
            let layout = village_layout(&v);
            assert_eq!(layout, village_layout(&v), "layout not deterministic");
            assert!(!layout.is_empty());
            for i in 0..layout.len() {
                let (ax0, ay0, ax1, ay1) = layout[i].rect();
                // Plaza stays clear.
                assert!(
                    !(ax0 < 0.9 && ax1 > -0.9 && ay0 < 0.9 && ay1 > -0.9),
                    "building on the plaza: {:?}", layout[i]
                );
                for j in i + 1..layout.len() {
                    let (bx0, by0, bx1, by1) = layout[j].rect();
                    let overlap = ax0 < bx1 && bx0 < ax1 && ay0 < by1 && by0 < ay1;
                    assert!(!overlap, "overlap land={land}: {:?} vs {:?}", layout[i], layout[j]);
                }
            }
        }
    }

    #[test]
    fn generation_and_lineage_change_variants() {
        let mut v = test_village(calm(), 2000.0, 500);
        let (r0, f0) = (roof_variant(&v), flag_variant(&v));
        v.generation += 1;
        assert_ne!(roof_variant(&v), r0, "generation must drift the roof variant");
        assert_eq!(flag_variant(&v), f0, "flag variant is lineage-stable");
        v.lineage += 1;
        assert_ne!(flag_variant(&v), f0, "lineage must change the flag variant");
        assert!(roof_variant(&v) < 4 && flag_variant(&v) < 4);
    }

    #[test]
    fn lod_thresholds() {
        assert_eq!(Lod::from_scale(12.0), Lod::Close);
        assert_eq!(Lod::from_scale(8.0), Lod::Close);
        assert_eq!(Lod::from_scale(7.9), Lod::Medium);
        assert_eq!(Lod::from_scale(3.5), Lod::Medium);
        assert_eq!(Lod::from_scale(3.4), Lod::WholeMap);
        assert_eq!(Lod::from_scale(1.0), Lod::WholeMap);
        assert_eq!(Lod::from_tile(12), Lod::Close);
        assert_eq!(Lod::from_tile(5), Lod::Medium);
        assert_eq!(Lod::from_tile(3), Lod::WholeMap);
    }

    #[test]
    fn roles_cover_jobs_and_follow_genome() {
        let warlike = test_village(Traits { aggression: 0.9, fertility: 0.9, ..calm() }, 2000.0, 500);
        let roles: Vec<VillagerRole> = (0..8).map(|i| villager_role(&warlike, i)).collect();
        for want in [
            VillagerRole::Farmer, VillagerRole::Soldier, VillagerRole::Migrant,
            VillagerRole::Builder, VillagerRole::Woodcutter,
        ] {
            assert!(roles.contains(&want), "missing role {want:?} in {roles:?}");
        }
        assert_eq!(roles.iter().filter(|r| **r == VillagerRole::Soldier).count(), 2);
        let peaceful = test_village(calm(), 2000.0, 500);
        assert_eq!(villager_role(&peaceful, 1), VillagerRole::Builder);
    }
}
