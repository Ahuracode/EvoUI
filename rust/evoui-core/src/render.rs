//! Pixel-art rendering of the village world to an RGB buffer / PNG.
//!
//! No external assets and no dependencies: terrain tiles, houses, towers,
//! fields and stick-figure villagers (آدمک پیکسلی) are drawn from small
//! in-code pixel patterns. The Android Compose screen mirrors the same
//! sprites; this module powers the CLI demo snapshot so the world can be
//! seen without a phone.

use crate::{
    terrain, village_buildings, village_layout, villager_role, BuildingKind, EventKind, Lod,
    PlacedBuilding, Village, VillagerRole, World, EMPTY,
};

pub type Rgb = [u8; 3];

fn hsl(hue: f32, sat: f32, light: f32) -> Rgb {
    let c = (1.0 - (2.0 * light - 1.0).abs()) * sat;
    let x = c * (1.0 - ((hue * 6.0) % 2.0 - 1.0).abs());
    let m = light - c / 2.0;
    let (r, g, b) = match (hue * 6.0) as i32 % 6 {
        0 => (c, x, 0.0),
        1 => (x, c, 0.0),
        2 => (0.0, c, x),
        3 => (0.0, x, c),
        4 => (x, 0.0, c),
        _ => (c, 0.0, x),
    };
    [
        ((r + m) * 255.0) as u8,
        ((g + m) * 255.0) as u8,
        ((b + m) * 255.0) as u8,
    ]
}

fn blend(a: Rgb, b: Rgb, t: f32) -> Rgb {
    [
        (a[0] as f32 + (b[0] as f32 - a[0] as f32) * t) as u8,
        (a[1] as f32 + (b[1] as f32 - a[1] as f32) * t) as u8,
        (a[2] as f32 + (b[2] as f32 - a[2] as f32) * t) as u8,
    ]
}

fn hash2(x: i32, y: i32, salt: u64) -> u64 {
    let mut h = (x as i64 as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15)
        ^ (y as i64 as u64).wrapping_mul(0xC2B2_AE3D_27D4_EB4F)
        ^ salt;
    h ^= h >> 29;
    h = h.wrapping_mul(0xBF58_476D_1CE4_E5B9);
    h ^ (h >> 32)
}

/// Deterministic pseudo-random in [0,1) for visual placement only.
pub(crate) fn prand_pub(seed: u64) -> f32 {
    prand(seed)
}

fn prand(seed: u64) -> f32 {
    (hash2(seed as i32, (seed >> 32) as i32, 0x51AB) % 100_000) as f32 / 100_000.0
}

pub struct Canvas {
    pub width: usize,
    pub height: usize,
    pub pixels: Vec<Rgb>,
    /// World-pixel origin subtracted from every draw call. Zero for a
    /// full-world render; the view origin for a region render, so all
    /// sprite code keeps drawing in world coordinates.
    ox: i32,
    oy: i32,
    /// Region renders clip at the canvas edge instead of wrapping.
    clip: bool,
}

impl Canvas {
    fn new(width: usize, height: usize, bg: Rgb) -> Self {
        Canvas { width, height, pixels: vec![bg; width * height], ox: 0, oy: 0, clip: false }
    }

    fn px(&mut self, x: i32, y: i32, color: Rgb) {
        let (x, y) = (x - self.ox, y - self.oy);
        if x >= 0 && y >= 0 && x < self.width as i32 && y < self.height as i32 {
            self.pixels[y as usize * self.width + x as usize] = color;
        } else if !self.clip {
            // Toroidal wrap so villages on the seam draw whole.
            let x = x.rem_euclid(self.width as i32) as usize;
            let y = y.rem_euclid(self.height as i32) as usize;
            self.pixels[y * self.width + x] = color;
        }
    }

    fn rect(&mut self, x: i32, y: i32, w: i32, h: i32, color: Rgb) {
        if w <= 0 || h <= 0 {
            return;
        }
        let (x, y) = (x - self.ox, y - self.oy);
        // Fast path: fully inside (the common case) — fill rows directly
        // instead of a bounds/wrap check per pixel.
        if x >= 0 && y >= 0 && x + w <= self.width as i32 && y + h <= self.height as i32 {
            for row in y as usize..(y + h) as usize {
                let start = row * self.width + x as usize;
                self.pixels[start..start + w as usize].fill(color);
            }
            return;
        }
        if self.clip {
            let (x0, y0) = (x.max(0), y.max(0));
            let (x1, y1) = (
                (x + w).min(self.width as i32),
                (y + h).min(self.height as i32),
            );
            if x1 <= x0 || y1 <= y0 {
                return;
            }
            for row in y0..y1 {
                let start = row as usize * self.width + x0 as usize;
                self.pixels[start..start + (x1 - x0) as usize].fill(color);
            }
            return;
        }
        for dy in 0..h {
            for dx in 0..w {
                self.px(x + self.ox + dx, y + self.oy + dy, color);
            }
        }
    }

    /// Draw a pixel pattern; `palette` maps pattern chars to colours,
    /// '.' is transparent. Crisp: origin and pixel size are snapped to
    /// whole pixels (nearest-neighbour), never blurred or stretched.
    fn sprite(&mut self, pattern: &[&str], palette: &[(char, Rgb)], x: f32, y: f32, scale: f32) {
        let px = scale.round().max(1.0) as i32;
        for (row, line) in pattern.iter().enumerate() {
            for (col, ch) in line.chars().enumerate() {
                if ch == '.' {
                    continue;
                }
                if let Some((_, color)) = palette.iter().find(|(c, _)| *c == ch) {
                    self.rect(
                        (x + col as f32 * scale).round() as i32,
                        (y + row as f32 * scale).round() as i32,
                        px,
                        px,
                        *color,
                    );
                }
            }
        }
    }

    fn rect_f(&mut self, x: f32, y: f32, w: f32, h: f32, color: Rgb) {
        self.rect(x.round() as i32, y.round() as i32, w.round().max(1.0) as i32, h.round().max(1.0) as i32, color);
    }

    fn shadow(&mut self, x: f32, y: f32, w: f32, h: f32) {
        // Darken ground under a sprite (soft contact shadow, pixel style).
        let (x0, y0) = (x.round() as i32, y.round() as i32);
        for dy in 0..h.round().max(1.0) as i32 {
            for dx in 0..w.round().max(1.0) as i32 {
                let (sx, sy) = (x0 + dx - self.ox, y0 + dy - self.oy);
                if self.clip
                    && (sx < 0 || sy < 0 || sx >= self.width as i32 || sy >= self.height as i32)
                {
                    continue;
                }
                let sx = sx.rem_euclid(self.width as i32) as usize;
                let sy = sy.rem_euclid(self.height as i32) as usize;
                let i = sy * self.width + sx;
                self.pixels[i] = blend(self.pixels[i], [30, 40, 26], 0.35);
            }
        }
    }
}

// --- Sprites (shared design with the Android screen) -----------------------

/// Pixel house (detailed v2): R/r = roof + shade, C = chimney, O = outline,
/// W/w = wall + shade, T = timber, D = door, Y = lit window.
const HOUSE: &[&str] = &[
    ".....OOO.....",
    "....ORRR.....",
    "...ORRRRRC...",
    "..ORRRRRRC...",
    ".ORRRRRRRRrO.",
    "ORRRRRRRRRRrO",
    ".OWWWWWWWWwO.",
    ".OWYWWWWWYwO.",
    ".OWWWWTWWWwO.",
    ".OTWWDDDWTwO.",
    ".OWWWDDDWwwO.",
];

/// Stone watchtower for well-defended villages. F = lineage flag.
const TOWER: &[&str] = &[
    "....FFF...",
    "....FF....",
    "....F.....",
    "..OOOOOO..",
    ".OSSSSSsO.",
    ".OSWSSWsO.",
    ".OSSSSSsO.",
    "..OSSSsO..",
    "..OSDDsO..",
    "..OSDDsO..",
    ".OSSSSSsO.",
    "OSSSSSSSsO",
];

/// Stick figure (آدمک), walking pose A. Door-height next to a house.
const FIGURE_A: &[&str] = &[
    ".hhh.",
    ".HHH.",
    "..B..",
    ".BBB.",
    "B.B.B",
    "..b..",
    ".L.L.",
    "S...S",
];

/// Stick figure, walking pose B (legs together).
const FIGURE_B: &[&str] = &[
    ".hhh.",
    ".HHH.",
    "..B..",
    ".BBB.",
    ".B.B.",
    "..b..",
    "..L..",
    ".S.S.",
];

/// Layered pine tree for forest tiles.
const TREE: &[&str] = &[
    "...G...",
    "..GGG..",
    ".GGGGg.",
    "..GGG..",
    ".GGGGg.",
    "GGGGGgg",
    "...T...",
    "...T...",
];

/// Mountain peak with snow cap.
const PEAK: &[&str] = &[
    ".....WW.....",
    "....WWWW....",
    "...WWMMWW...",
    "..MMMMMMm...",
    ".MMMMMMMmm..",
    "MMMMMMMMMmm.",
];

/// Village well at the plaza centre.
const WELL: &[&str] = &[
    ".RRRRR.",
    "RRRRRRR",
    ".T...T.",
    ".SSSSS.",
    ".SWWWS.",
    ".SSSSS.",
];


/// House variant B: steep gable, chimney left, round window.
const HOUSE_B: &[&str] = &[
    "......OOO....",
    ".CC..ORRRRO..",
    ".CC.ORRRRRrO.",
    "..ORRRRRRRrO.",
    ".ORRRRRRRRRrO",
    "ORRRRRRRRRRrO",
    ".OWWWYYWWWWwO",
    ".OWWWYYWWWTwO",
    ".OTWWWWWWWTwO",
    ".OWWDDDWWWWwO",
    ".OWWDDDWwwwO.",
];

/// House variant C: tall narrow cottage, dormer.
const HOUSE_C: &[&str] = &[
    ".....OOO.....",
    "....ORRR.....",
    "...ORRYRrO...",
    "..ORRRRRRrO..",
    ".ORRRRRRRRrO.",
    "ORRRRRRRRRRrO",
    "..OWWWWWWwO..",
    "..OWYWWWYwO..",
    "..OWWWTWWwO..",
    "..OWDDDWWwO..",
    "..OWDDDwwO...",
];

/// House variant D: low wide cottage, thatch stripes (r = shade rows).
const HOUSE_D: &[&str] = &[
    ".............",
    "...OOOOOOO...",
    "..ORrRrRrRO..",
    ".ORrRrRrRrRO.",
    "ORrRrRrRrRrRO",
    ".OWWWWWWWWWwO",
    ".OWYWWTTWWYwO",
    ".OWWWTTWWWWwO",
    ".OTWWDDDWTwwO",
    ".OWWWDDDWWwwO",
    ".OWWWDDDWwwwO",
];

/// Barn: big doors with cross brace, hay loft window.
const BARN: &[&str] = &[
    "....OOOOO....",
    "...ORRRRRrO..",
    "..ORRRRRRRrO.",
    ".ORRRRRRRRrO.",
    "ORRRRRRRRRRrO",
    ".OWWWYYWWWWwO",
    ".OWWWWWWWWWwO",
    ".OWDDDDDDDWwO",
    ".OWDODDDODWwO",
    ".OWDDDODDDWwO",
    ".OWDDDDDDDwwO",
];

/// Granary: raised store on posts with a silo tube.
const GRANARY: &[&str] = &[
    "....OOOO.....",
    "...ORRRRrO.SS",
    "..ORRRRRRrOSs",
    ".ORRRRRRRrOSs",
    ".OWWWWWWWwOSs",
    ".OWYWWWWYwOSs",
    ".OWWWWWWWwOSs",
    "..TWWDDWWT.Ss",
    "..T..DD..T.Ss",
    "..T......T.SS",
    ".TTT....TTT..",
];

/// Workshop: wide roof, chimney with smoke notch, workbench + anvil block.
const WORKSHOP: &[&str] = &[
    "..........CC.",
    ".OOOOOOOOOCC.",
    "ORRRRRRRRRrO.",
    "ORrRRrRRrRrRO",
    ".OWWWWWWWWWwO",
    ".OWYYYWWWWYwO",
    ".OWWWWWWWWWwO",
    ".OTWWDDDDWTwO",
    ".OWWWDDDDWWwO",
    ".OWWDDDDDDwwO",
    ".OWWDDDDDDwwO",
];

/// Shrine / totem: carved pole with lineage-coloured bands and a small roof.
const SHRINE: &[&str] = &[
    "..RRRRR..",
    ".RRRRRRR.",
    "...TTT...",
    "..TFFFT..",
    "..TFTFT..",
    "..TTTTT..",
    "..TFFFT..",
    "..TTTTT..",
    ".TTTFTTT.",
    ".SSSSSSS.",
    "SSSSSSSSS",
];

/// Market stall: striped awning (R/W) over crates.
const MARKET: &[&str] = &[
    ".RWRWRWRWRW..",
    "RWRWRWRWRWRW.",
    ".T.........T.",
    ".T.WWWWWWW.T.",
    ".T.WYRYRYW.T.",
    ".T.WWWWWWW.T.",
    ".T.CCCCCCC.T.",
    ".T.CCC.CCC.T.",
    ".T.........T.",
    "..TTTTTTTTT..",
    ".............",
];

/// Gate: two posts, lintel, lineage banner in the middle.
const GATE: &[&str] = &[
    "TT....FF....TT",
    "TT...FFFF...TT",
    "TTTTTTTTTTTTTT",
    "TT..........TT",
    "TT..........TT",
    "TT..........TT",
    "TT..........TT",
    "TT..........TT",
    "TT..........TT",
    "TT..........TT",
    "TT..........TT",
];

/// Military camp tent with banner pole.
const CAMP: &[&str] = &[
    "......FFF....",
    "......FF.....",
    "......T......",
    ".....ORO.....",
    "....ORRRrO...",
    "...ORRRRRrO..",
    "..ORRRDDDRrO.",
    ".ORRRRDDDRRrO",
    "ORRRRRDDDRRRrO",
    ".OWWWDDDWWWwO",
    ".OWWWDDDWWwwO",
];

/// Banner pole (variant changes the pennant shape rows F).
const BANNER: &[&str] = &[
    "..FFFFFFF",
    "..FFFFF..",
    "..FFFFFF.",
    "..FFF....",
    "..T......",
    "..T......",
    "..T......",
    "..T......",
    "..T......",
    ".TTT.....",
    "TTTTT....",
];

/// Small scattered outbuilding (expansion): hut + crate.
const OUTBUILDING: &[&str] = &[
    "...OOOOO.....",
    "..ORRRRRrO...",
    ".ORRRRRRRrO..",
    "ORRRRRRRRRRrO",
    ".OWWWWWWWwO..",
    ".OWYWWWWYwOCC",
    ".OWWWDDWWwOCC",
    ".OWWWDDWWwwO.",
    ".OWWWDDWWwwO.",
    ".OWWWDDDwwwO.",
    ".............",
];

fn draw_figure(c: &mut Canvas, x: f32, y: f32, scale: f32, shirt: Rgb, pose_b: bool, sword: bool) {
    let pattern = if pose_b { FIGURE_B } else { FIGURE_A };
    c.sprite(
        pattern,
        &[
            ('H', [240, 200, 160]),
            ('h', [74, 50, 32]),
            ('B', shirt),
            ('b', [90, 60, 35]),
            ('L', [45, 45, 70]),
            ('S', [30, 30, 42]),
        ],
        x,
        y,
        scale,
    );
    if sword {
        let sx = x + 5.0 * scale;
        c.rect_f(sx, y - 2.0 * scale, scale, 4.0 * scale, [210, 215, 225]);
        c.rect_f(sx - scale, y + 2.0 * scale, 3.0 * scale, scale, [140, 100, 50]);
    }
}


/// Role figure: base stick figure + job tool/gear so the role reads at a
/// glance (farmer hoe mid-swing, soldier sword, migrant pack, builder
/// hammer, woodcutter axe). `swing` alternates the tool arc.
fn draw_role_figure(
    c: &mut Canvas,
    x: f32,
    y: f32,
    scale: f32,
    shirt: Rgb,
    pose_b: bool,
    role: VillagerRole,
    swing: bool,
) {
    // Migrant pack behind the body.
    if role == VillagerRole::Migrant {
        c.rect_f(x - 1.6 * scale, y + 2.0 * scale, 2.0 * scale, 3.4 * scale, [150, 105, 55]);
        c.rect_f(x - 1.6 * scale, y + 2.0 * scale, 2.0 * scale, scale, [190, 140, 75]);
    }
    draw_figure(c, x, y, scale, shirt, pose_b, role == VillagerRole::Soldier);
    let wood: Rgb = [120, 82, 42];
    let steel: Rgb = [205, 212, 222];
    match role {
        VillagerRole::Farmer => {
            // Hoe: handle angled down-forward, blade at the soil; the
            // swing phase lifts it, so fields show working farmers.
            let lift = if swing { 2.2 } else { 0.0 };
            for i in 0..4 {
                c.rect_f(
                    x + (4.0 + i as f32 * 0.9) * scale,
                    y + (3.0 + i as f32 * 0.9 - lift) * scale,
                    scale,
                    scale,
                    wood,
                );
            }
            c.rect_f(x + 7.2 * scale, y + (6.2 - lift) * scale, 2.2 * scale, scale, steel);
        }
        VillagerRole::Builder => {
            let lift = if swing { 1.6 } else { 0.0 };
            c.rect_f(x + 4.6 * scale, y + (1.4 - lift) * scale, scale, 3.0 * scale, wood);
            c.rect_f(x + 3.8 * scale, y + (0.6 - lift) * scale, 2.6 * scale, 1.2 * scale, steel);
        }
        VillagerRole::Woodcutter => {
            let lift = if swing { 1.8 } else { 0.0 };
            for i in 0..3 {
                c.rect_f(
                    x + (4.2 + i as f32 * 0.8) * scale,
                    y + (2.6 - i as f32 * 0.8 - lift * 0.4) * scale,
                    scale,
                    scale,
                    wood,
                );
            }
            c.rect_f(x + 6.4 * scale, y + (0.4 - lift * 0.4) * scale, 1.8 * scale, 2.0 * scale, steel);
        }
        _ => {}
    }
}

/// Small hand-cart trailing a migrant (crate + two wheels).
fn draw_cart(c: &mut Canvas, x: f32, y: f32, scale: f32) {
    c.rect_f(x, y, 5.0 * scale, 2.6 * scale, [140, 98, 56]);
    c.rect_f(x, y, 5.0 * scale, scale, [170, 124, 72]);
    c.rect_f(x + 0.6 * scale, y - 1.2 * scale, 3.6 * scale, 1.2 * scale, [196, 160, 96]);
    for wx in [0.6, 3.8] {
        c.rect_f(x + wx * scale, y + 2.6 * scale, 1.4 * scale, 1.4 * scale, [52, 40, 28]);
    }
    c.rect_f(x + 5.0 * scale, y + 1.4 * scale, 2.4 * scale, 0.7 * scale, [110, 78, 44]);
}

fn draw_house(c: &mut Canvas, x: f32, y: f32, scale: f32, roof: Rgb, roof_shade: Rgb, variant: u8) {
    let pattern = match variant % 4 {
        1 => HOUSE_B,
        2 => HOUSE_C,
        3 => HOUSE_D,
        _ => HOUSE,
    };
    c.sprite(
        pattern,
        &[
            ('R', roof),
            ('r', roof_shade),
            ('C', [154, 143, 134]),
            ('O', [58, 46, 34]),
            ('W', [242, 230, 204]),
            ('w', [220, 201, 164]),
            ('T', [138, 98, 56]),
            ('D', [110, 72, 40]),
            ('Y', [255, 214, 90]),
        ],
        x,
        y,
        scale,
    );
}

/// Draw any placed building at cell-offset centre (bx, by) in screen px,
/// base at by. `px` = sprite pixel size. Farm/garden/training plots are
/// ground plots, not sprites, so they never hide figures behind them.
fn draw_building(
    c: &mut Canvas,
    b: &PlacedBuilding,
    bx: f32,
    by: f32,
    tile_f: f32,
    roof: Rgb,
    roof_shade: Rgb,
    lod: Lod,
) {
    let (fw, _fh) = b.kind.footprint();
    let w_px = fw * tile_f;
    if lod == Lod::Medium {
        // Simplified silhouette: roof cap + wall block (+ plot rows).
        match b.kind {
            BuildingKind::Farm | BuildingKind::Garden | BuildingKind::TrainingYard => {
                draw_plot(c, b, bx, by, tile_f, roof);
            }
            BuildingKind::Tower | BuildingKind::Shrine | BuildingKind::Banner => {
                c.rect_f(bx - tile_f * 0.35, by - tile_f * 1.7, tile_f * 0.7, tile_f * 1.7, [168, 166, 174]);
                c.rect_f(bx - tile_f * 0.5, by - tile_f * 2.0, tile_f, tile_f * 0.35, roof);
            }
            BuildingKind::Gate => {
                c.rect_f(bx - w_px / 2.0, by - tile_f * 1.5, tile_f * 0.3, tile_f * 1.5, [122, 88, 52]);
                c.rect_f(bx + w_px / 2.0 - tile_f * 0.3, by - tile_f * 1.5, tile_f * 0.3, tile_f * 1.5, [122, 88, 52]);
                c.rect_f(bx - w_px / 2.0, by - tile_f * 1.7, w_px, tile_f * 0.3, roof);
            }
            _ => {
                let bw = w_px * 0.78;
                c.rect_f(bx - bw / 2.0, by - tile_f * 1.05, bw, tile_f * 1.05, [242, 230, 204]);
                c.rect_f(bx - bw / 2.0 - 1.5, by - tile_f * 1.6, bw + 3.0, tile_f * 0.6, roof);
                c.rect_f(bx - tile_f * 0.18, by - tile_f * 0.75, tile_f * 0.36, tile_f * 0.75, [110, 72, 40]);
            }
        }
        return;
    }
    let px = (tile_f * 0.20).max(1.0);
    let palette: &[(char, Rgb)] = &[
        ('R', roof),
        ('r', roof_shade),
        ('F', roof),
        ('C', [154, 143, 134]),
        ('O', [58, 46, 34]),
        ('W', [242, 230, 204]),
        ('w', [220, 201, 164]),
        ('T', [138, 98, 56]),
        ('D', [110, 72, 40]),
        ('Y', [255, 214, 90]),
        ('S', [168, 166, 174]),
        ('s', [126, 124, 134]),
    ];
    match b.kind {
        BuildingKind::House => {
            c.shadow(bx - 6.0 * px, by + 0.4 * px, 13.0 * px, 1.6 * px);
            draw_house(c, bx - 6.5 * px, by - 10.0 * px, px, roof, roof_shade, b.variant);
        }
        BuildingKind::Farm | BuildingKind::Garden | BuildingKind::TrainingYard => {
            draw_plot(c, b, bx, by, tile_f, roof);
        }
        BuildingKind::Tower => {
            let tp = (tile_f * 0.19).max(1.0);
            c.shadow(bx - 5.0 * tp, by + 0.4 * tp, 10.0 * tp, 1.6 * tp);
            c.sprite(TOWER, palette, bx - 5.0 * tp, by - 11.0 * tp, tp);
        }
        BuildingKind::Shrine => {
            c.shadow(bx - 4.5 * px, by + 0.4 * px, 9.0 * px, 1.4 * px);
            c.sprite(SHRINE, palette, bx - 4.5 * px, by - 10.0 * px, px);
        }
        BuildingKind::Banner => {
            c.sprite(BANNER, palette, bx - 2.0 * px, by - 10.0 * px, px);
        }
        BuildingKind::Gate => {
            c.shadow(bx - 7.0 * px, by + 0.4 * px, 14.0 * px, 1.4 * px);
            c.sprite(GATE, palette, bx - 7.0 * px, by - 10.0 * px, px);
        }
        BuildingKind::MarketStall => {
            c.shadow(bx - 6.5 * px, by + 0.4 * px, 13.0 * px, 1.4 * px);
            c.sprite(MARKET, palette, bx - 6.5 * px, by - 9.0 * px, px);
        }
        BuildingKind::Barn => {
            c.shadow(bx - 6.5 * px, by + 0.4 * px, 13.0 * px, 1.6 * px);
            c.sprite(BARN, palette, bx - 6.5 * px, by - 10.0 * px, px);
        }
        BuildingKind::Granary => {
            c.shadow(bx - 6.5 * px, by + 0.4 * px, 13.0 * px, 1.6 * px);
            c.sprite(GRANARY, palette, bx - 6.5 * px, by - 10.0 * px, px);
        }
        BuildingKind::Workshop => {
            c.shadow(bx - 6.5 * px, by + 0.4 * px, 13.0 * px, 1.6 * px);
            c.sprite(WORKSHOP, palette, bx - 6.5 * px, by - 10.0 * px, px);
        }
        BuildingKind::MilitaryCamp => {
            c.shadow(bx - 6.5 * px, by + 0.4 * px, 13.0 * px, 1.6 * px);
            c.sprite(CAMP, palette, bx - 6.5 * px, by - 10.0 * px, px);
        }
        BuildingKind::Outbuilding => {
            c.shadow(bx - 6.5 * px, by + 0.4 * px, 13.0 * px, 1.4 * px);
            c.sprite(OUTBUILDING, palette, bx - 6.5 * px, by - 9.0 * px, px);
        }
        BuildingKind::Wall => {}
    }
}

/// Ground plot for farm (crop rows), garden (flower beds) and training
/// yard (packed dirt + target dummy). Bordered so plots read as tended
/// land, with deterministic texture speckle.
fn draw_plot(c: &mut Canvas, b: &PlacedBuilding, bx: f32, by: f32, tile_f: f32, roof: Rgb) {
    let (fw, fh) = b.kind.footprint();
    let (w_px, h_px) = (fw * tile_f, fh * tile_f);
    let (x0, y0) = (bx - w_px / 2.0, by - h_px);
    let soil = match b.kind {
        BuildingKind::Garden => [96, 74, 44],
        BuildingKind::TrainingYard => [176, 150, 104],
        _ => [138, 106, 60],
    };
    c.rect_f(x0, y0, w_px, h_px, soil);
    // Border fence posts.
    let post = [122, 88, 52];
    let pw = (tile_f * 0.10).max(1.5);
    let mut fx = x0;
    while fx < x0 + w_px {
        c.rect_f(fx, y0 - pw, pw, pw * 1.6, post);
        c.rect_f(fx, by - pw * 0.6, pw, pw * 1.6, post);
        fx += tile_f * 0.55;
    }
    match b.kind {
        BuildingKind::Farm => {
            for row in 0..4 {
                let ry = y0 + (row as f32 + 0.5) * h_px / 4.0;
                c.rect_f(x0 + 3.0, ry, w_px - 6.0, (tile_f * 0.13).max(1.5), [214, 186, 74]);
                // Crop tufts along the row.
                let mut tx = x0 + tile_f * 0.3;
                while tx < x0 + w_px - 4.0 {
                    c.rect_f(tx, ry - tile_f * 0.16, (tile_f * 0.09).max(1.5), tile_f * 0.2, [120, 170, 60]);
                    tx += tile_f * 0.45;
                }
            }
        }
        BuildingKind::Garden => {
            for row in 0..3 {
                let ry = y0 + (row as f32 + 0.5) * h_px / 3.0;
                c.rect_f(x0 + 3.0, ry, w_px - 6.0, (tile_f * 0.16).max(2.0), [74, 150, 64]);
                let mut tx = x0 + tile_f * 0.35;
                let mut k = 0;
                while tx < x0 + w_px - 4.0 {
                    let col = [ [240, 110, 140], [255, 220, 90], [250, 250, 245], roof ][k % 4];
                    c.rect_f(tx, ry - tile_f * 0.12, (tile_f * 0.12).max(2.0), (tile_f * 0.12).max(2.0), col);
                    tx += tile_f * 0.5;
                    k += 1;
                }
            }
        }
        _ => {
            // Training yard: target dummy + banner-coloured ring.
            let px = (tile_f * 0.14).max(1.0);
            c.rect_f(bx - px * 0.5, by - h_px * 0.85, px, h_px * 0.7, [110, 78, 44]);
            c.rect_f(bx - px * 2.2, by - h_px * 0.78, px * 4.4, px * 1.1, [150, 110, 64]);
            c.rect_f(bx - px * 1.1, by - h_px * 0.62, px * 2.2, px * 2.2, [214, 186, 120]);
            c.rect_f(bx - px * 0.55, by - h_px * 0.55, px * 1.1, px * 1.1, roof);
            for i in 0..14 {
                let a = i as f32 / 14.0 * std::f32::consts::TAU;
                c.rect_f(bx + a.cos() * w_px * 0.42, y0 + h_px / 2.0 + a.sin() * h_px * 0.42,
                         (tile_f * 0.08).max(1.5), (tile_f * 0.08).max(1.5), [150, 124, 84]);
            }
        }
    }
}

/// Dirt path segment with stone/dirt texture speckle (deterministic).
fn draw_path(c: &mut Canvas, x: f32, y: f32, w: f32, h: f32, seed: u64) {
    c.rect_f(x, y, w, h, [201, 168, 106]);
    let steps = ((w.max(h)) / 5.0) as i32;
    for i in 0..steps.max(1) {
        let t = prand(seed.wrapping_add(i as u64 * 31));
        let u = prand(seed.wrapping_add(i as u64 * 57 + 7));
        let sx = x + t * (w - 3.0).max(1.0);
        let sy = y + u * (h - 3.0).max(1.0);
        let col = if i % 3 == 0 { [176, 142, 84] } else { [216, 188, 128] };
        c.rect_f(sx, sy, 2.5, 2.0, col);
    }
}


fn terrain_color(kind: u8, fertility: f32, x: usize, y: usize) -> Rgb {
    let n = (hash2((x / 3) as i32, (y / 3) as i32, 7) % 14) as i32 - 7; // patchy, not noisy
    let shade = |base: Rgb| -> Rgb {
        [
            (base[0] as i32 + n).clamp(0, 255) as u8,
            (base[1] as i32 + n).clamp(0, 255) as u8,
            (base[2] as i32 + n).clamp(0, 255) as u8,
        ]
    };
    match kind {
        terrain::WATER => shade([52, 110, 190]),
        terrain::SAND => shade([226, 205, 150]),
        terrain::FOREST => shade([64, 130, 62]),
        terrain::MOUNTAIN => shade([128, 126, 132]),
        _ => {
            // Grass gets richer with fertility.
            let t = ((fertility - 0.4) / 0.9).clamp(0.0, 1.0);
            shade(blend([150, 190, 92], [74, 160, 66], t))
        }
    }
}

/// Render the world as a pixel-art scene. `tile` = pixels per map cell
/// (6 gives 1152×1152 for the default 192×192 map).
pub fn render(world: &World, tile: usize) -> Canvas {
    render_inner(world, tile, None)
}

/// Render only a `view_w`×`view_h` cell window whose top-left cell is
/// (`ox`, `oy`) in world coordinates (may be negative / past the seam;
/// the world wraps). This is the web/Android fast path: cost follows the
/// visible area, not the whole map, so panning and zooming stay fluid.
pub fn render_region(
    world: &World,
    tile: usize,
    ox: i32,
    oy: i32,
    view_w: usize,
    view_h: usize,
) -> Canvas {
    // Render with a 2-cell margin, then crop: tree/peak sprites lean up
    // to a cell outside their own tile, so the exact window alone would
    // miss sprite parts crossing its edge.
    let m = 2i32;
    let tile = tile.max(2);
    let wide = render_inner(
        world,
        tile,
        Some((ox - m, oy - m, view_w + 2 * m as usize, view_h + 2 * m as usize)),
    );
    let mut crop = Canvas::new(view_w * tile, view_h * tile, [52, 110, 190]);
    let off = m as usize * tile;
    for y in 0..crop.height {
        let src = (y + off) * wide.width + off;
        crop.pixels[y * crop.width..(y + 1) * crop.width]
            .copy_from_slice(&wide.pixels[src..src + crop.width]);
    }
    crop
}

thread_local! {
    /// Village layout cache: layout depends only on genome/building specs
    /// and cluster radius, which change slowly, while recomputing it for
    /// every village every frame dominated render time on the web.
    static LAYOUT_CACHE: std::cell::RefCell<std::collections::HashMap<u32, (u64, Vec<PlacedBuilding>)>> =
        std::cell::RefCell::new(std::collections::HashMap::new());
}

fn cached_layout(v: &Village) -> Vec<PlacedBuilding> {
    let specs = village_buildings(v);
    let mut sig = (v.cluster_radius() * 2.0) as u64;
    for b in &specs {
        sig = sig.wrapping_mul(31).wrapping_add(b.kind as u64 * 4 + b.variant as u64);
    }
    LAYOUT_CACHE.with(|cache| {
        let mut cache = cache.borrow_mut();
        if cache.len() > 1024 {
            cache.clear();
        }
        if let Some((s, layout)) = cache.get(&v.id) {
            if *s == sig {
                return layout.clone();
            }
        }
        let layout = cached_layout(v);
        cache.insert(v.id, (sig, layout.clone()));
        layout
    })
}

fn render_inner(world: &World, tile: usize, view: Option<(i32, i32, usize, usize)>) -> Canvas {
    let (w, h) = (world.config().width, world.config().height);
    let tile = tile.max(2);
    let lod = Lod::from_tile(tile);
    let (vox, voy, vw, vh) = view.unwrap_or((0, 0, w, h));
    let mut c = Canvas::new(vw * tile, vh * tile, [52, 110, 190]);
    if view.is_some() {
        c.ox = vox * tile as i32;
        c.oy = voy * tile as i32;
        c.clip = true;
    }
    // Shift a world coordinate by whole worlds so it lands nearest the
    // view centre (seam-crossing villages/events draw whole, once).
    let shift = |coord: f32, start: i32, len: usize, world_len: usize| -> f32 {
        if view.is_none() {
            return coord;
        }
        let centre = start as f32 + len as f32 / 2.0;
        let wl = world_len as f32;
        coord + ((centre - coord) / wl).round() * wl
    };
    let in_view = |x: f32, y: f32, margin: f32| -> bool {
        view.is_none()
            || (x >= vox as f32 - margin
                && x <= (vox + vw as i32) as f32 + margin
                && y >= voy as f32 - margin
                && y <= (voy + vh as i32) as f32 + margin)
    };
    let owner = world.owner_raw();
    let terrain_grid = world.terrain_grid();
    let fertility = world.fertility_grid();
    // Lineage tint per village id, computed once (hsl per owned cell was
    // a measurable slice of frame time).
    let max_id = world.alive_villages().map(|v| v.id).max().unwrap_or(0) as usize;
    let mut tint: Vec<Option<Rgb>> = vec![None; max_id + 1];
    for v in world.alive_villages() {
        tint[v.id as usize] = Some(hsl(v.hue(), 0.65, 0.5));
    }

    // Cells near a village centre stay clear of trees/peaks so houses,
    // plaza and paths are never covered (pixel-village readability).
    let mut near_village = vec![false; w * h];
    for v in world.alive_villages() {
        let (cx, cy) = v.centroid(w, h);
        let r = (v.cluster_radius() + 2.2) as i32;
        for dy in -r..=r {
            for dx in -r..=r {
                if dx * dx + dy * dy <= r * r {
                    let x = (cx as i32 + dx).rem_euclid(w as i32) as usize;
                    let y = (cy as i32 + dy).rem_euclid(h as i32) as usize;
                    near_village[y * w + x] = true;
                }
            }
        }
    }

    // --- terrain + territory tint + fields ---------------------------------
    for vy in 0..vh {
        for vx in 0..vw {
            let x = (vox + vx as i32).rem_euclid(w as i32) as usize;
            let y = (voy + vy as i32).rem_euclid(h as i32) as usize;
            let i = y * w + x;
            let kind = terrain_grid[i];
            let mut color = terrain_color(kind, fertility[i], x, y);
            let o = owner[i];
            if o != EMPTY {
                if let Some(Some(t)) = tint.get(o as usize) {
                    // Subtle lineage tint so borders stay readable.
                    color = blend(color, *t, 0.10);
                }
            }
            let px = (vox + vx as i32) * tile as i32;
            let py = (voy + vy as i32) * tile as i32;
            c.rect(px, py, tile as i32, tile as i32, color);
            // Texture variation + biome edge blending (Stardew principle:
            // soft transitions, never a hard flat colour step). Skipped at
            // whole-map LOD where it would only be noise.
            if lod == Lod::Close {
                let th = hash2(x as i32, y as i32, 4242);
                let speck = |c: &mut Canvas, dx: i32, dy: i32, col: Rgb| {
                    if dx >= 0 && dy >= 0 && dx < tile as i32 && dy < tile as i32 {
                        c.px(px + dx, py + dy, col);
                    }
                };
                let (sx, sy) = ((th % tile as u64) as i32, ((th >> 9) % tile as u64) as i32);
                match kind {
                    terrain::GRASS => {
                        speck(&mut c, sx, sy, blend(color, [52, 130, 48], 0.45));
                        speck(&mut c, (sx + 3) % tile as i32, (sy + 2) % tile as i32,
                              blend(color, [190, 220, 120], 0.4));
                    }
                    terrain::SAND => speck(&mut c, sx, sy, blend(color, [196, 170, 110], 0.5)),
                    terrain::WATER => {
                        if th % 3 == 0 {
                            speck(&mut c, sx, sy, blend(color, [150, 205, 245], 0.55));
                        }
                    }
                    terrain::FOREST => speck(&mut c, sx, sy, blend(color, [34, 84, 36], 0.5)),
                    terrain::MOUNTAIN => speck(&mut c, sx, sy, blend(color, [96, 94, 104], 0.5)),
                    _ => {}
                }
                // Edge blend: where a neighbour biome differs, wash the
                // shared edge with a mix of both colours (2px at close,
                // 1px at medium), plus a dotted transition speckle.
                let ew = if lod == Lod::Close { 2 } else { 1 };
                let py0 = py;
                let neighbours = [
                    (terrain_grid[y * w + (x + 1) % w], fertility[y * w + (x + 1) % w], 0),
                    (terrain_grid[((y + 1) % h) * w + x], fertility[((y + 1) % h) * w + x], 1),
                    (terrain_grid[y * w + (x + w - 1) % w], fertility[y * w + (x + w - 1) % w], 2),
                    (terrain_grid[((y + h - 1) % h) * w + x], fertility[((y + h - 1) % h) * w + x], 3),
                ];
                for (nk, nf, side) in neighbours {
                    if nk == kind {
                        continue;
                    }
                    let mix = blend(color, terrain_color(nk, nf, x, y), 0.45);
                    match side {
                        0 => c.rect(px + tile as i32 - ew, py0, ew, tile as i32, mix),
                        1 => c.rect(px, py0 + tile as i32 - ew, tile as i32, ew, mix),
                        2 => c.rect(px, py0, ew, tile as i32, mix),
                        _ => c.rect(px, py0, tile as i32, ew, mix),
                    }
                    // Transition speckle just inside the edge.
                    if th % 2 == 0 {
                        let (dx, dy) = match side {
                            0 => (tile as i32 - ew - 1, sy),
                            1 => (sx, tile as i32 - ew - 1),
                            2 => (ew, sy),
                            _ => (sx, ew),
                        };
                        speck(&mut c, dx, dy, mix);
                    }
                }
            }
            let hash = hash2(x as i32, y as i32, 99);
            match kind {
                terrain::WATER => {
                    if hash % 5 == 0 {
                        c.rect(px + 1, py + (tile / 2) as i32, (tile - 2).max(1) as i32, 1, [120, 180, 235]);
                    }
                }
                terrain::FOREST => {
                    if lod == Lod::Close && hash % 3 != 0 && !near_village[i] {
                        let tp = (tile as f32 * 0.17).max(1.0);
                        c.sprite(TREE, &[('G', [46, 125, 58]), ('g', [31, 92, 42]), ('T', [96, 64, 36])],
                                 px as f32 + tile as f32 / 2.0 - 3.0 * tp,
                                 py as f32 + tile as f32 - 8.0 * tp, tp);
                    }
                }
                terrain::MOUNTAIN => {
                    if lod == Lod::Close && !near_village[i] {
                        let pp = (tile as f32 * 0.11).max(1.0);
                        c.sprite(PEAK, &[('W', [245, 248, 252]), ('M', [122, 120, 130]), ('m', [92, 90, 100])],
                                 px as f32 + tile as f32 / 2.0 - 6.0 * pp,
                                 py as f32 + tile as f32 - 6.0 * pp, pp);
                    }
                }
                _ => {
                    // Owned fertile grass becomes a field with crop rows.
                    if o != EMPTY && fertility[i] > 0.88 && hash % 6 == 0 {
                        for row in 0..3 {
                            c.rect(px, py + 1 + row * 2, tile as i32, 1, [214, 186, 74]);
                        }
                    } else if hash % 7 == 0 {
                        c.px(px + (hash % tile as u64) as i32, py + ((hash >> 8) % tile as u64) as i32,
                             [255, 240, 160]); // wildflower
                    }
                }
            }
            // Territory border: darker edge where the owner changes.
            if o != EMPTY {
                let right = owner[y * w + (x + 1) % w];
                let down = owner[((y + 1) % h) * w + x];
                if right != o {
                    c.rect(px + tile as i32 - 1, py, 1, tile as i32, [58, 58, 58]);
                }
                if down != o {
                    c.rect(px, py + tile as i32 - 1, tile as i32, 1, [58, 58, 58]);
                }
            }
        }
    }

    // --- villages: genome-evolved pixel-village layout ---------------------
    // Layout/composition come from the shared spec in lib.rs
    // (village_layout / village_buildings): spaced grid around a plaza,
    // civic core inside, farms/towers/camp on the outer ring, outbuildings
    // scattered beyond it. Nothing overlaps; figures walk role routes.
    let tick = world.stats().tick;
    let tile_f = tile as f32;
    let mut villages: Vec<&Village> = world.alive_villages().collect();
    villages.sort_by_key(|v| v.territory());
    for v in villages {
        let (cx, cy) = v.centroid(w, h);
        let cx = shift(cx, vox, vw, w);
        let cy = shift(cy, voy, vh, h);
        if !in_view(cx, cy, v.cluster_radius() + 7.0) {
            continue;
        }
        let (scx, scy) = (cx * tile_f, cy * tile_f);
        let roof = hsl(v.hue(), 0.72, 0.45);
        let roof_shade = hsl(v.hue(), 0.72, 0.33);
        let shirt = hsl(v.hue(), 0.75, 0.38);
        let radius = v.cluster_radius();

        if lod == Lod::WholeMap {
            // Identity marker only: colour blob sized by territory, white
            // ring, lineage flag. Villages stay distinguishable zoomed out.
            let r_px = (radius * tile_f * 0.55).clamp(3.0, 7.0);
            for dy in -(r_px as i32)..=(r_px as i32) {
                for dx in -(r_px as i32)..=(r_px as i32) {
                    let d = ((dx * dx + dy * dy) as f32).sqrt();
                    if d <= r_px {
                        let col = if d > r_px - 1.6 {
                            [245, 245, 240]
                        } else {
                            blend(roof, [255, 255, 255], 0.12)
                        };
                        c.px(scx as i32 + dx, scy as i32 + dy, col);
                    }
                }
            }
            // Flag pole + pennant (variant = pennant length).
            let fv = crate::flag_variant(v) as i32;
            c.rect_f(scx, scy - r_px - 5.0, 1.4, r_px + 5.0, [70, 54, 36]);
            c.rect_f(scx + 1.4, scy - r_px - 5.0, 4.0 + fv as f32 * 1.3, 3.0, roof);
            continue;
        }

        let layout = village_layout(v);
        let specs = village_buildings(v);
        let has_wall = specs.iter().any(|b| b.kind == BuildingKind::Wall);
        let has_gate = specs.iter().any(|b| b.kind == BuildingKind::Gate);

        // Dirt plaza (textured) + L-shaped paths plaza->doors, under all.
        let plaza_r = 1.35 * tile_f;
        for dy in -(plaza_r as i32)..=(plaza_r as i32) {
            let half = (plaza_r * plaza_r - (dy * dy) as f32).max(0.0).sqrt() as i32;
            let inner = ((plaza_r * 0.72).powi(2) - (dy * dy) as f32).max(0.0).sqrt() as i32;
            c.rect(scx as i32 - half, scy as i32 + dy, half * 2 + 1, 1, [201, 168, 106]);
            if inner > 0 {
                c.rect(scx as i32 - inner, scy as i32 + dy, inner * 2 + 1, 1, [184, 148, 90]);
            }
            if lod == Lod::Close {
                for dx in -half..=half {
                    if hash2(
                        (scx as i32 + dx).rem_euclid((w * tile) as i32),
                        (scy as i32 + dy).rem_euclid((h * tile) as i32),
                        777,
                    ) % 11
                        == 0
                    {
                        c.px(scx as i32 + dx, scy as i32 + dy, [168, 132, 78]);
                    }
                }
            }
        }
        let pw = (tile_f * 0.32).max(2.0);
        for (bi, b) in layout.iter().enumerate() {
            // Paths only to roofed inner buildings; plots, banners and
            // scattered outbuildings would turn the scene into a grid of
            // crossing dirt lines (outbuildings get the development road).
            if matches!(
                b.kind,
                BuildingKind::Banner
                    | BuildingKind::Farm
                    | BuildingKind::Garden
                    | BuildingKind::TrainingYard
                    | BuildingKind::Outbuilding
            ) || (b.dx * b.dx + b.dy * b.dy).sqrt() > radius + 0.5
            {
                continue;
            }
            let (hx, hy) = (scx + b.dx * tile_f, scy + b.dy * tile_f);
            let seed = (v.id as u64) << 20 | bi as u64;
            draw_path(&mut c, scx.min(hx) - pw / 2.0, scy - pw / 2.0, (hx - scx).abs() + pw, pw, seed);
            draw_path(&mut c, hx - pw / 2.0, scy.min(hy) - pw / 2.0, pw, (hy - scy).abs() + pw, seed ^ 0xABC);
        }
        // Expansion development path: a road running out of the village
        // toward its outbuildings / migration direction.
        let road_a = prand((v.lineage as u64) * 977 + 13) * std::f32::consts::TAU;
        if v.traits.expansion >= 0.60 {
            let steps = 26;
            for s_i in 0..steps {
                let t = s_i as f32 / steps as f32;
                let rx = scx + road_a.cos() * (radius + 0.6 + t * 3.4) * tile_f;
                let ry = scy + road_a.sin() * (radius + 0.6 + t * 3.4) * 0.88 * tile_f;
                draw_path(&mut c, rx - pw / 2.0, ry - pw / 2.0, pw, pw,
                          (v.id as u64) << 24 | s_i as u64);
            }
        }

        // Palisade perimeter (defense genome) with a south gate gap; the
        // gate building itself is placed on the layout grid.
        if has_wall {
            let steps = if tile < 6 { 28 } else { 56 };
            for s_i in 0..steps {
                let a = s_i as f32 / steps as f32 * std::f32::consts::TAU;
                // Gap at the south (a = PI/2) when there is a gate.
                let south = (a - std::f32::consts::FRAC_PI_2).abs();
                if has_gate && south < 0.16 {
                    continue;
                }
                let wx = scx + a.cos() * (radius + 1.35) * tile_f;
                let wy = scy + a.sin() * (radius + 1.35) * 0.88 * tile_f;
                c.rect_f(wx, wy - tile_f * 0.42, (tile_f * 0.16).max(2.0), tile_f * 0.6, [122, 88, 52]);
                c.rect_f(wx, wy - tile_f * 0.42, (tile_f * 0.16).max(2.0), (tile_f * 0.1).max(1.5), [94, 66, 38]);
            }
        }

        // Buildings, painter-sorted by base row so southern ones overlap
        // correctly (they are grid-spaced, so this is only for roofs).
        let mut sorted = layout.clone();
        sorted.sort_by(|a, b| a.dy.partial_cmp(&b.dy).unwrap());
        for b in &sorted {
            draw_building(&mut c, b, scx + b.dx * tile_f, scy + b.dy * tile_f,
                          tile_f, roof, roof_shade, lod);
        }

        // Well at the plaza centre.
        let well_px = (tile_f * 0.16).max(1.0);
        c.sprite(
            WELL,
            &[('R', roof), ('T', [138, 98, 56]), ('S', [154, 152, 160]), ('W', [74, 144, 217])],
            scx - 3.5 * well_px,
            scy - 5.0 * well_px,
            well_px,
        );

        if lod == Lod::Medium {
            continue; // simplified buildings only; figures return at Close
        }

        // --- Villagers with roles walking job routes (not circles) --------
        // Anchor points: a home, a field, the workshop/plaza, treeline.
        let home = sorted.iter().find(|b| b.kind == BuildingKind::House)
            .map(|b| (b.dx, b.dy)).unwrap_or((2.0, 0.0));
        let field = sorted.iter()
            .find(|b| matches!(b.kind, BuildingKind::Farm | BuildingKind::Garden))
            .map(|b| (b.dx, b.dy - 0.6))
            .unwrap_or((radius + 1.6, radius * 0.5));
        let work = sorted.iter()
            .find(|b| matches!(b.kind, BuildingKind::Workshop | BuildingKind::MarketStall))
            .map(|b| (b.dx, b.dy)).unwrap_or((0.9, 0.9));
        let agents = ((v.population / 380.0) as usize).clamp(5, 10);
        let fig_px = (tile_f * 0.14).max(1.0);
        // Ping-pong route helper: position along A->B->A, plus "at B" flag.
        let route = |a: (f32, f32), b: (f32, f32), phase: f32, speed: f32| -> ((f32, f32), bool) {
            let t = (phase + tick as f32 * speed).rem_euclid(2.0);
            let (u, at_b) = if t < 1.0 { (t, t > 0.86) } else { (2.0 - t, t < 1.14) };
            // Ease near the ends so figures dwell at their workplace.
            let u = u * u * (3.0 - 2.0 * u);
            ((a.0 + (b.0 - a.0) * u, a.1 + (b.1 - a.1) * u), at_b)
        };
        for ai in 0..agents {
            let role = villager_role(v, ai);
            let seed = (v.id as u64) << 16 | ai as u64;
            let phase = prand(seed) * 2.0;
            let speed = 0.006 + prand(seed ^ 0xBEEF) * 0.006;
            let (pos, at_work) = match role {
                VillagerRole::Farmer => route(home, field, phase, speed),
                VillagerRole::Builder => route((0.8, 0.8), work, phase, speed),
                VillagerRole::Woodcutter => {
                    let ta = prand(seed ^ 0x7EEE) * std::f32::consts::TAU;
                    let tree = (ta.cos() * (radius + 2.0), ta.sin() * (radius + 2.0) * 0.88);
                    route(home, tree, phase, speed)
                }
                VillagerRole::Migrant => {
                    // Out the development road and back, cart in tow.
                    let out = (
                        road_a.cos() * (radius + 3.6),
                        road_a.sin() * (radius + 3.6) * 0.88,
                    );
                    route((0.0, 0.9), out, phase, speed * 0.8)
                }
                VillagerRole::Soldier => {
                    // Wall patrol: march the perimeter just inside the
                    // palisade (or the ring where it would stand).
                    let a = phase * std::f32::consts::PI
                        + tick as f32 * (0.010 + prand(seed) * 0.006);
                    let pr = radius + 0.85;
                    ((a.cos() * pr, a.sin() * pr * 0.88), false)
                }
                VillagerRole::Villager => route((0.0, 0.9), home, phase, speed),
            };
            let ax = scx + pos.0 * tile_f;
            let ay = scy + pos.1 * tile_f;
            let col = match role {
                VillagerRole::Soldier => [190, 50, 45],
                VillagerRole::Farmer => [96, 140, 60],
                VillagerRole::Migrant => [230, 140, 40],
                VillagerRole::Builder => [70, 110, 190],
                VillagerRole::Woodcutter => [130, 90, 50],
                VillagerRole::Villager => shirt,
            };
            let working = at_work && matches!(
                role,
                VillagerRole::Farmer | VillagerRole::Builder | VillagerRole::Woodcutter
            );
            let swing = working && (tick / 3 + ai as u64) % 2 == 0;
            let pose_b = !working && (tick / 2 + ai as u64) % 2 == 0;
            c.shadow(ax - 2.0 * fig_px, ay + 0.3 * fig_px, 5.0 * fig_px, 1.2 * fig_px);
            if role == VillagerRole::Migrant {
                draw_cart(&mut c, ax - 9.5 * fig_px, ay - 3.4 * fig_px, fig_px);
            }
            draw_role_figure(
                &mut c,
                ax - 2.0 * fig_px,
                ay - 7.0 * fig_px,
                fig_px,
                col,
                pose_b,
                role,
                swing,
            );
        }
    }

    // --- recent events: battles, settlers, smoke ----------------------------
    for e in world.recent_events(24) {
        let evx = shift(e.x as f32, vox, vw, w);
        let evy = shift(e.y as f32, voy, vh, h);
        // Origin village shifted relative to the event cell (shortest
        // toroidal delta), so a colonize path never streaks across the
        // window when its endpoints sit on opposite sides of the seam.
        let wrap_delta = |d: f32, world_len: usize| {
            let wl = world_len as f32;
            d - (d / wl).round() * wl
        };
        let efx = evx + wrap_delta(e.from_x as f32 - e.x as f32, w);
        let efy = evy + wrap_delta(e.from_y as f32 - e.y as f32, h);
        if !in_view(evx, evy, 4.0) && !in_view(efx, efy, 4.0) {
            continue;
        }
        if lod == Lod::WholeMap {
            // Event marker only: readable flash, no figures.
            let (ex, ey) = ((evx * tile_f) as i32, (evy * tile_f) as i32);
            let col = match e.kind {
                EventKind::Battle | EventKind::Capture => [255, 90, 50],
                EventKind::Colonize => [255, 200, 80],
                EventKind::Extinction => [120, 120, 128],
            };
            for d in -3..=3 {
                c.px(ex + d, ey, col);
                c.px(ex, ey + d, col);
            }
            continue;
        }
        let age = tick.saturating_sub(e.tick) as f32;
        let fade = (1.0 - age / 24.0).clamp(0.0, 1.0);
        let (ex, ey) = ((evx * tile_f) as i32, (evy * tile_f) as i32);
        match e.kind {
            EventKind::Battle | EventKind::Capture => {
                // Sword-flash star + two duelling stick figures.
                let flash = blend([255, 220, 80], [255, 120, 40], 1.0 - fade);
                for d in -4..=4 {
                    c.px(ex + d, ey, flash);
                    c.px(ex, ey + d, flash);
                    c.px(ex + d, ey + d, flash);
                    c.px(ex + d, ey - d, flash);
                }
                draw_figure(&mut c, ex as f32 - 9.0 * tile_f / 6.0, ey as f32 - 4.0 * tile_f / 6.0, (tile_f * 0.14).max(1.0), [190, 50, 45], true, true);
                draw_figure(&mut c, ex as f32 + 5.0 * tile_f / 6.0, ey as f32 - 4.0 * tile_f / 6.0, (tile_f * 0.14).max(1.0), [60, 80, 190], false, true);
                if e.kind == EventKind::Capture {
                    // Fire + smoke on the captured cell.
                    c.rect(ex - 2, ey - 6, 5, 4, [240, 110, 30]);
                    c.rect(ex - 1, ey - 11, 4, 4, blend([90, 90, 95], [200, 200, 205], fade));
                }
            }
            EventKind::Colonize => {
                // Dotted settler path + caravan figures part-way along it.
                let (fx, fy) = ((efx * tile_f) as i32, (efy * tile_f) as i32);
                for s in 0..=20 {
                    let t = s as f32 / 20.0;
                    let x = fx as f32 + (ex - fx) as f32 * t;
                    let y = fy as f32 + (ey - fy) as f32 * t;
                    if s % 2 == 0 {
                        c.rect(x as i32, y as i32, 2, 2, [255, 244, 200]);
                    }
                }
                let t = (age / 24.0).clamp(0.15, 0.95);
                let x = fx as f32 + (ex - fx) as f32 * t;
                let y = fy as f32 + (ey - fy) as f32 * t;
                // Migrant caravan: cart + pack-carrying settlers.
                let fp = (tile_f * 0.14).max(1.0);
                draw_cart(&mut c, x - 16.0 * fp, y - 3.4 * fp, fp);
                for k in 0..3 {
                    draw_role_figure(&mut c, x - k as f32 * 7.0 * fp, y - 7.0 * fp,
                                     fp, [230, 140, 40], k % 2 == 0,
                                     VillagerRole::Migrant, false);
                }
            }
            EventKind::Extinction => {
                // Grey smoke column over the dead village.
                for k in 0..4 {
                    let yy = ey - 8 - k * 6;
                    let col = blend([70, 70, 76], [190, 190, 196], k as f32 / 4.0 * fade);
                    c.rect(ex - 3 + k, yy, 7 - k, 5, col);
                }
            }
        }
    }
    c
}

// --- Minimal PNG encoder (stored DEFLATE blocks, no dependencies) ----------

fn crc32(data: &[u8]) -> u32 {
    let mut crc = 0xFFFF_FFFFu32;
    for &b in data {
        crc ^= b as u32;
        for _ in 0..8 {
            crc = if crc & 1 != 0 { (crc >> 1) ^ 0xEDB8_8320 } else { crc >> 1 };
        }
    }
    !crc
}

fn adler32(data: &[u8]) -> u32 {
    let (mut a, mut b) = (1u32, 0u32);
    for &x in data {
        a = (a + x as u32) % 65521;
        b = (b + a) % 65521;
    }
    (b << 16) | a
}

fn chunk(out: &mut Vec<u8>, name: &[u8; 4], data: &[u8]) {
    out.extend_from_slice(&(data.len() as u32).to_be_bytes());
    out.extend_from_slice(name);
    out.extend_from_slice(data);
    let mut crc_data = Vec::with_capacity(4 + data.len());
    crc_data.extend_from_slice(name);
    crc_data.extend_from_slice(data);
    out.extend_from_slice(&crc32(&crc_data).to_be_bytes());
}

pub fn encode_png(canvas: &Canvas) -> Vec<u8> {
    // Raw scanlines with filter byte 0.
    let mut raw = Vec::with_capacity(canvas.height * (1 + canvas.width * 3));
    for y in 0..canvas.height {
        raw.push(0);
        for x in 0..canvas.width {
            raw.extend_from_slice(&canvas.pixels[y * canvas.width + x]);
        }
    }
    // zlib stream of stored (uncompressed) DEFLATE blocks, <=65535 each.
    let mut zlib = vec![0x78, 0x01];
    let mut chunks = raw.chunks(65_535).peekable();
    while let Some(block) = chunks.next() {
        zlib.push(if chunks.peek().is_none() { 1 } else { 0 });
        zlib.extend_from_slice(&(block.len() as u16).to_le_bytes());
        zlib.extend_from_slice(&(!(block.len() as u16)).to_le_bytes());
        zlib.extend_from_slice(block);
    }
    zlib.extend_from_slice(&adler32(&raw).to_be_bytes());

    let mut png = vec![137, 80, 78, 71, 13, 10, 26, 10];
    let mut ihdr = Vec::new();
    ihdr.extend_from_slice(&(canvas.width as u32).to_be_bytes());
    ihdr.extend_from_slice(&(canvas.height as u32).to_be_bytes());
    ihdr.extend_from_slice(&[8, 2, 0, 0, 0]); // 8-bit RGB
    chunk(&mut png, b"IHDR", &ihdr);
    chunk(&mut png, b"IDAT", &zlib);
    chunk(&mut png, b"IEND", &[]);
    png
}

/// Convenience: render + encode.
pub fn render_png(world: &World, tile: usize) -> Vec<u8> {
    encode_png(&render(world, tile))
}

/// Render at an explicit LOD: Close = zoomed village snapshot,
/// Medium = simplified buildings over a wider window, WholeMap = the
/// full map with identity markers. Tile sizes map through Lod::from_tile.
pub fn render_png_lod(world: &World, lod: Lod) -> Vec<u8> {
    match lod {
        Lod::Close => render_png_zoomed(world, 16, 54),
        Lod::Medium => render_png_zoomed(world, 6, 128),
        Lod::WholeMap => render_png(world, 3),
    }
}

/// Pixel-art snapshot zoomed on the largest village: renders the whole
/// world at `tile` px/cell, then crops a `cells`×`cells` window (wrapping
/// toroidally) so houses and stick figures are actually visible.
pub fn render_png_zoomed(world: &World, tile: usize, cells: usize) -> Vec<u8> {
    let full = render(world, tile);
    let (w, h) = (world.config().width, world.config().height);
    // Zoom on the most architecturally evolved village (territory plus
    // genome building variety) so the snapshot shows the design.
    let (cx, cy) = world
        .alive_villages()
        .max_by_key(|v| {
            let variety = village_buildings(v)
                .iter()
                .filter(|b| b.kind != BuildingKind::House)
                .count();
            v.territory() + variety * 40
        })
        .map(|v| v.centroid(w, h))
        .unwrap_or((w as f32 / 2.0, h as f32 / 2.0));
    let size = (cells * tile).min(full.width).min(full.height);
    let x0 = (cx * tile as f32) as i32 - size as i32 / 2;
    let y0 = (cy * tile as f32) as i32 - size as i32 / 2;
    let mut crop = Canvas::new(size, size, [52, 110, 190]);
    for y in 0..size as i32 {
        for x in 0..size as i32 {
            let sx = (x0 + x).rem_euclid(full.width as i32) as usize;
            let sy = (y0 + y).rem_euclid(full.height as i32) as usize;
            crop.pixels[y as usize * size + x as usize] = full.pixels[sy * full.width + sx];
        }
    }
    encode_png(&crop)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::Config;

    #[test]
    fn terrain_grid_has_variety() {
        let w = World::new(Config::default());
        let grid = w.terrain_grid();
        assert_eq!(grid.len(), 192 * 192);
        for kind in [terrain::WATER, terrain::GRASS, terrain::FOREST, terrain::MOUNTAIN] {
            let n = grid.iter().filter(|&&t| t == kind).count();
            assert!(n > 100, "terrain {kind} too rare: {n}");
        }
    }

    #[test]
    fn region_render_matches_full_render_crop() {
        let mut w = World::new(Config::default());
        w.run(300);
        let tile = 6;
        let full = render(&w, tile);
        // Window crossing the seam (negative origin) must equal the same
        // crop of the full render, pixel for pixel.
        let (ox, oy, vw, vh) = (-20, 150, 64, 48);
        let region = render_region(&w, tile, ox, oy, vw, vh);
        assert_eq!((region.width, region.height), (vw * tile, vh * tile));
        for y in 0..region.height as i32 {
            for x in 0..region.width as i32 {
                let sx = (ox * tile as i32 + x).rem_euclid(full.width as i32) as usize;
                let sy = (oy * tile as i32 + y).rem_euclid(full.height as i32) as usize;
                // Sprites leaning across the toroidal seam overlap in a
                // different paint order in the two renders (the region
                // render is the continuous one); allow those pixels only.
                let seam_x = (0 - ox) * tile as i32;
                let seam_y = (192 - oy) * tile as i32;
                if (x - seam_x).abs() > 2 && (y - seam_y).abs() > 2 {
                    assert_eq!(
                        region.pixels[y as usize * region.width + x as usize],
                        full.pixels[sy * full.width + sx],
                        "pixel mismatch at {x},{y}"
                    );
                }
            }
        }
    }

    #[test]
    fn events_record_battles_and_colonization() {
        let mut w = World::new(Config {
            width: 96,
            height: 96,
            initial_villages: 10,
            max_villages: 120,
            seed: 42,
        });
        w.run(1500);
        let events = w.recent_events(1500);
        assert!(
            events.iter().any(|e| e.kind == EventKind::Battle),
            "no battle events recorded"
        );
        assert!(
            events.iter().any(|e| e.kind == EventKind::Colonize),
            "no colonize events recorded"
        );
        for e in &events {
            assert!(e.x < 96 && e.y < 96 && e.from_x < 96 && e.from_y < 96);
        }
    }

    #[test]
    fn houses_grow_with_village() {
        let mut w = World::new(Config::default());
        w.run(400);
        let small = w.alive_villages().map(|v| v.houses()).min().unwrap();
        let big = w.alive_villages().map(|v| v.houses()).max().unwrap();
        assert!(big > small, "houses do not scale: small={small} big={big}");
        assert!(big <= 26 && small >= 2);
    }

    #[test]
    fn png_snapshot_is_valid_and_colourful() {
        let mut w = World::new(Config {
            width: 128,
            height: 128,
            initial_villages: 12,
            max_villages: 200,
            seed: 42,
        });
        w.run(900);
        let canvas = render(&w, 6);
        assert_eq!((canvas.width, canvas.height), (768, 768));
        let mut colours = std::collections::HashSet::new();
        for p in &canvas.pixels {
            colours.insert(*p);
        }
        assert!(colours.len() > 60, "scene too flat: {} colours", colours.len());
        let png = encode_png(&canvas);
        assert_eq!(&png[..8], &[137, 80, 78, 71, 13, 10, 26, 10]);
        // IHDR width/height big-endian at bytes 16..24.
        assert_eq!(u32::from_be_bytes(png[16..20].try_into().unwrap()), 768);
        assert_eq!(u32::from_be_bytes(png[20..24].try_into().unwrap()), 768);
        assert!(png.len() > 100_000);
    }

    #[test]
    fn lod_renders_differ_and_stay_colourful() {
        let mut w = World::new(Config {
            width: 128, height: 128, initial_villages: 12,
            max_villages: 200, seed: 42,
        });
        w.run(900);
        for (tile, min_colours) in [(12usize, 60usize), (5, 40), (3, 25)] {
            let canvas = render(&w, tile);
            assert_eq!((canvas.width, canvas.height), (128 * tile, 128 * tile));
            let colours: std::collections::HashSet<Rgb> =
                canvas.pixels.iter().copied().collect();
            assert!(
                colours.len() > min_colours,
                "tile {tile} ({:?}) too flat: {} colours",
                Lod::from_tile(tile), colours.len()
            );
        }
        // Whole-map identity markers: roof-coloured blobs exist.
        let whole = render(&w, 3);
        let marker_px = whole.pixels.iter()
            .filter(|p| **p == [245, 245, 240]).count();
        assert!(marker_px > 20, "no whole-map marker rings: {marker_px}");
        for lod in [Lod::Close, Lod::Medium, Lod::WholeMap] {
            let png = render_png_lod(&w, lod);
            assert_eq!(&png[..8], &[137, 80, 78, 71, 13, 10, 26, 10]);
        }
    }
}
