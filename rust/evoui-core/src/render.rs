//! Pixel-art rendering of the village world to an RGB buffer / PNG.
//!
//! No external assets and no dependencies: terrain tiles, houses, towers,
//! fields and stick-figure villagers (آدمک پیکسلی) are drawn from small
//! in-code pixel patterns. The Android Compose screen mirrors the same
//! sprites; this module powers the CLI demo snapshot so the world can be
//! seen without a phone.

use crate::{terrain, EventKind, Village, World};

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
fn prand(seed: u64) -> f32 {
    (hash2(seed as i32, (seed >> 32) as i32, 0x51AB) % 100_000) as f32 / 100_000.0
}

pub struct Canvas {
    pub width: usize,
    pub height: usize,
    pub pixels: Vec<Rgb>,
}

impl Canvas {
    fn new(width: usize, height: usize, bg: Rgb) -> Self {
        Canvas { width, height, pixels: vec![bg; width * height] }
    }

    fn px(&mut self, x: i32, y: i32, color: Rgb) {
        // Toroidal wrap so villages on the seam draw whole.
        let x = x.rem_euclid(self.width as i32) as usize;
        let y = y.rem_euclid(self.height as i32) as usize;
        self.pixels[y * self.width + x] = color;
    }

    fn rect(&mut self, x: i32, y: i32, w: i32, h: i32, color: Rgb) {
        for dy in 0..h {
            for dx in 0..w {
                self.px(x + dx, y + dy, color);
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
                let sx = (x0 + dx).rem_euclid(self.width as i32) as usize;
                let sy = (y0 + dy).rem_euclid(self.height as i32) as usize;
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

fn draw_house(c: &mut Canvas, x: f32, y: f32, scale: f32, roof: Rgb, roof_shade: Rgb) {
    c.sprite(
        HOUSE,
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
/// (6 gives 1536×1536 for the default 256×256 map).
pub fn render(world: &World, tile: usize) -> Canvas {
    let (w, h) = (world.config().width, world.config().height);
    let tile = tile.max(2);
    let mut c = Canvas::new(w * tile, h * tile, [52, 110, 190]);
    let owner = world.owner_grid();
    let terrain_grid = world.terrain_grid();
    let fertility = world.fertility_grid();
    let by_id: std::collections::HashMap<u32, &Village> =
        world.alive_villages().map(|v| (v.id, v)).collect();

    // Cells near a village centre stay clear of trees/peaks so houses,
    // plaza and paths are never covered (pixel-village readability).
    let mut near_village = vec![false; w * h];
    for v in world.alive_villages() {
        let (cx, cy) = v.centroid(w, h);
        let r = (((v.territory() as f32 / std::f32::consts::PI).sqrt() * 0.62).max(2.6) + 1.6) as i32;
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
    for y in 0..h {
        for x in 0..w {
            let i = y * w + x;
            let kind = terrain_grid[i];
            let mut color = terrain_color(kind, fertility[i], x, y);
            let o = owner[i];
            if o >= 0 {
                if let Some(v) = by_id.get(&(o as u32)) {
                    // Subtle lineage tint so borders stay readable.
                    color = blend(color, hsl(v.hue(), 0.65, 0.5), 0.10);
                }
            }
            c.rect((x * tile) as i32, (y * tile) as i32, tile as i32, tile as i32, color);
            let px = (x * tile) as i32;
            let py = (y * tile) as i32;
            let hash = hash2(x as i32, y as i32, 99);
            match kind {
                terrain::WATER => {
                    if hash % 5 == 0 {
                        c.rect(px + 1, py + (tile / 2) as i32, (tile - 2).max(1) as i32, 1, [120, 180, 235]);
                    }
                }
                terrain::FOREST => {
                    if hash % 3 != 0 && !near_village[i] {
                        let tp = (tile as f32 * 0.17).max(1.0);
                        c.sprite(TREE, &[('G', [46, 125, 58]), ('g', [31, 92, 42]), ('T', [96, 64, 36])],
                                 px as f32 + tile as f32 / 2.0 - 3.0 * tp,
                                 py as f32 + tile as f32 - 8.0 * tp, tp);
                    }
                }
                terrain::MOUNTAIN => {
                    if !near_village[i] {
                        let pp = (tile as f32 * 0.11).max(1.0);
                        c.sprite(PEAK, &[('W', [245, 248, 252]), ('M', [122, 120, 130]), ('m', [92, 90, 100])],
                                 px as f32 + tile as f32 / 2.0 - 6.0 * pp,
                                 py as f32 + tile as f32 - 6.0 * pp, pp);
                    }
                }
                _ => {
                    // Owned fertile grass becomes a field with crop rows.
                    if o >= 0 && fertility[i] > 0.88 && hash % 6 == 0 {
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
            if o >= 0 {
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

    // --- villages: organized pixel-village layout ---------------------------
    // Design rules from pixel village / city-builder games (Stardew Valley,
    // Townscaper, Age of Empires, RimWorld): houses on a spaced grid around
    // a central plaza with a well, dirt paths plaza→doors, fields outside,
    // walls on the perimeter, door-height villagers on plaza/paths, clear
    // silhouettes, nothing overlapping.
    let tick = world.stats().tick;
    let tile_f = tile as f32;
    let mut villages: Vec<&Village> = world.alive_villages().collect();
    villages.sort_by_key(|v| v.territory());
    for v in villages {
        let (cx, cy) = v.centroid(w, h);
        let (scx, scy) = (cx * tile_f, cy * tile_f);
        let roof = hsl(v.hue(), 0.72, 0.45);
        let roof_shade = hsl(v.hue(), 0.72, 0.33);
        let shirt = hsl(v.hue(), 0.75, 0.38);
        let radius = ((v.territory() as f32 / std::f32::consts::PI).sqrt() * 0.62).max(2.6);

        // House slots on a spaced grid around the plaza (3.0×2.7 cells;
        // a house is 2.6×2.2 cells, so houses can never overlap).
        let mut slots: Vec<(f32, f32)> = Vec::new();
        let grid_r = (radius / 2.7) as i32 + 1;
        for gy in -grid_r..=grid_r {
            for gx in -grid_r..=grid_r {
                if gx == 0 && gy == 0 {
                    continue; // plaza
                }
                let dx = gx as f32 * 3.0
                    + (prand((v.id as u64).wrapping_mul(131).wrapping_add((gx * 17 + gy * 41) as i64 as u64)) - 0.5) * 0.5;
                let dy = gy as f32 * 2.7
                    + (prand((v.id as u64).wrapping_mul(197).wrapping_add((gx * 29 + gy * 13) as i64 as u64)) - 0.5) * 0.4;
                if (dx * dx + dy * dy).sqrt() <= radius + 1.2 {
                    slots.push((dx, dy));
                }
            }
        }
        slots.sort_by(|a, b| {
            (a.0 * a.0 + a.1 * a.1)
                .partial_cmp(&(b.0 * b.0 + b.1 * b.1))
                .unwrap()
        });
        let houses = v.houses().min(slots.len());
        let mut placed: Vec<(f32, f32)> = slots.into_iter().take(houses).collect();
        placed.sort_by(|a, b| a.1.partial_cmp(&b.1).unwrap());

        // Dirt plaza + L-shaped paths to each door (under everything).
        let plaza_r = 1.35 * tile_f;
        for dy in -(plaza_r as i32)..=(plaza_r as i32) {
            for dx in -(plaza_r as i32)..=(plaza_r as i32) {
                let d = ((dx * dx + dy * dy) as f32).sqrt();
                if d <= plaza_r {
                    let col = if d <= plaza_r * 0.72 { [184, 148, 90] } else { [201, 168, 106] };
                    c.px(scx as i32 + dx, scy as i32 + dy, col);
                }
            }
        }
        let pw = (tile_f * 0.42).max(2.0);
        for &(dx, dy) in &placed {
            let (hx, hy) = (scx + dx * tile_f, scy + dy * tile_f);
            c.rect_f(scx.min(hx) - pw / 2.0, scy - pw / 2.0, (hx - scx).abs() + pw, pw, [201, 168, 106]);
            c.rect_f(hx - pw / 2.0, scy.min(hy) - pw / 2.0, pw, (hy - scy).abs() + pw, [201, 168, 106]);
        }

        // Fields outside the house ring.
        let field_count = (v.territory() / 70).min(6);
        for fi in 0..field_count {
            let a = prand(v.id as u64 * 733 + fi as u64 * 37) * std::f32::consts::TAU;
            let fr = radius + 1.8;
            let fx = scx + a.cos() * fr * tile_f;
            let fy = scy + a.sin() * fr * 0.85 * tile_f;
            let (fw, fh) = (2.0 * tile_f, 1.3 * tile_f);
            c.rect_f(fx - fw / 2.0, fy - fh / 2.0, fw, fh, [138, 106, 60]);
            for row in 0..4 {
                c.rect_f(
                    fx - fw / 2.0 + 2.0,
                    fy - fh / 2.0 + (row as f32 + 0.5) * fh / 4.0,
                    fw - 4.0,
                    (tile_f * 0.12).max(1.5),
                    [214, 186, 74],
                );
            }
        }

        // Houses with contact shadow, painter-sorted by row.
        let house_px = (tile_f * 0.20).max(1.0);
        for &(dx, dy) in &placed {
            let (hx, hy) = (scx + dx * tile_f, scy + dy * tile_f);
            c.shadow(hx - 6.0 * house_px, hy + 0.4 * house_px, 13.0 * house_px, 1.6 * house_px);
            draw_house(&mut c, hx - 6.5 * house_px, hy - 10.0 * house_px, house_px, roof, roof_shade);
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

        // Watchtower offset from the plaza + palisade perimeter.
        if v.traits.defense > 0.62 && v.population > 500.0 {
            let tp = (tile_f * 0.19).max(1.0);
            let tx = scx + radius * 0.55 * tile_f;
            let ty = scy - radius * 0.55 * tile_f;
            c.shadow(tx - 5.0 * tp, ty + 0.4 * tp, 10.0 * tp, 1.6 * tp);
            c.sprite(
                TOWER,
                &[
                    ('F', roof),
                    ('S', [168, 166, 174]),
                    ('s', [126, 124, 134]),
                    ('W', [60, 60, 80]),
                    ('D', [90, 60, 35]),
                    ('O', [58, 58, 68]),
                ],
                tx - 5.0 * tp,
                ty - 11.0 * tp,
                tp,
            );
        }
        if v.traits.defense > 0.78 && v.territory() > 60 {
            let steps = 48;
            for s in 0..steps {
                let a = s as f32 / steps as f32 * std::f32::consts::TAU;
                let wx = scx + a.cos() * (radius + 1.1) * tile_f;
                let wy = scy + a.sin() * (radius + 1.1) * 0.88 * tile_f;
                c.rect_f(wx, wy - tile_f * 0.42, (tile_f * 0.16).max(2.0), tile_f * 0.6, [122, 88, 52]);
                c.rect_f(wx, wy - tile_f * 0.42, (tile_f * 0.16).max(2.0), (tile_f * 0.1).max(1.5), [94, 66, 38]);
            }
        }

        // Villagers (آدمک‌ها): door-height, walking plaza and paths.
        let agents = ((v.population / 420.0) as usize).clamp(2, 8);
        let fig_px = (tile_f * 0.14).max(1.0);
        for ai in 0..agents {
            let seed = (v.id as u64) << 16 | ai as u64;
            let phase = prand(seed) * std::f32::consts::TAU;
            let speed = 0.03 + prand(seed ^ 0xBEEF) * 0.05;
            let orbit = 1.0 + prand(seed ^ 0xF00D) * (radius - 0.8).max(0.6);
            let a = phase + tick as f32 * speed;
            let ax = scx + a.cos() * orbit * tile_f;
            let ay = scy + a.sin() * orbit * 0.82 * tile_f;
            let soldier = ai == 0 && v.traits.aggression > 0.55;
            let farmer = ai % 3 == 1;
            let col = if soldier {
                [190, 50, 45]
            } else if farmer {
                [96, 140, 60]
            } else {
                shirt
            };
            c.shadow(ax - 2.0 * fig_px, ay + 0.3 * fig_px, 5.0 * fig_px, 1.2 * fig_px);
            draw_figure(
                &mut c,
                ax - 2.0 * fig_px,
                ay - 7.0 * fig_px,
                fig_px,
                col,
                (tick / 2 + ai as u64) % 2 == 0,
                soldier,
            );
        }
    }

    // --- recent events: battles, settlers, smoke ----------------------------
    for e in world.recent_events(24) {
        let age = tick.saturating_sub(e.tick) as f32;
        let fade = (1.0 - age / 24.0).clamp(0.0, 1.0);
        let (ex, ey) = ((e.x * tile) as i32, (e.y * tile) as i32);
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
                let (fx, fy) = ((e.from_x * tile) as i32, (e.from_y * tile) as i32);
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
                for k in 0..3 {
                    draw_figure(&mut c, x - k as f32 * 7.0 * tile_f / 6.0, y - 7.0 * tile_f / 6.0,
                                (tile_f * 0.14).max(1.0), [230, 140, 40], k % 2 == 0, false);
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

/// Pixel-art snapshot zoomed on the largest village: renders the whole
/// world at `tile` px/cell, then crops a `cells`×`cells` window (wrapping
/// toroidally) so houses and stick figures are actually visible.
pub fn render_png_zoomed(world: &World, tile: usize, cells: usize) -> Vec<u8> {
    let full = render(world, tile);
    let (w, h) = (world.config().width, world.config().height);
    let (cx, cy) = world
        .alive_villages()
        .max_by_key(|v| v.territory())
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
        assert_eq!(grid.len(), 256 * 256);
        for kind in [terrain::WATER, terrain::GRASS, terrain::FOREST, terrain::MOUNTAIN] {
            let n = grid.iter().filter(|&&t| t == kind).count();
            assert!(n > 100, "terrain {kind} too rare: {n}");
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
}
