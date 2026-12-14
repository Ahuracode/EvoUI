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
    /// '.' is transparent. Each pattern pixel becomes `scale`×`scale`.
    fn sprite(&mut self, pattern: &[&str], palette: &[(char, Rgb)], x: i32, y: i32, scale: i32) {
        for (row, line) in pattern.iter().enumerate() {
            for (col, ch) in line.chars().enumerate() {
                if ch == '.' {
                    continue;
                }
                if let Some((_, color)) = palette.iter().find(|(c, _)| *c == ch) {
                    self.rect(
                        x + col as i32 * scale,
                        y + row as i32 * scale,
                        scale,
                        scale,
                        *color,
                    );
                }
            }
        }
    }
}

// --- Sprites (shared design with the Android screen) -----------------------

/// Pixel house: R = lineage roof, W = wall, D = door, Y = lit window.
const HOUSE: &[&str] = &[
    "....RRR....",
    "..RRRRRRR..",
    ".RRRRRRRRR.",
    "RRRRRRRRRRR",
    ".WWWWWWWWW.",
    ".WWYWWWYWW.",
    ".WWWWWWWWW.",
    ".WWWWDDDWW.",
    ".WWWWDDDWW.",
];

/// Stone watchtower for well-defended villages. F = lineage flag.
const TOWER: &[&str] = &[
    "...FF...",
    "...FF...",
    "..SSSS..",
    ".SSSSSS.",
    ".SWSWSS.",
    ".SSSSSS.",
    ".SSDDSS.",
    ".SSDDSS.",
    ".SSSSSS.",
    "SSSSSSSS",
];

/// Stick figure (آدمک), walking pose A. H = head/skin, B = shirt, L = legs.
const FIGURE_A: &[&str] = &[
    ".HHH.",
    ".HHH.",
    "..B..",
    ".BBB.",
    "B.B.B",
    "..B..",
    ".L.L.",
    "L...L",
];

/// Stick figure, walking pose B (legs together).
const FIGURE_B: &[&str] = &[
    ".HHH.",
    ".HHH.",
    "..B..",
    ".BBB.",
    ".B.B.",
    "..B..",
    "..L..",
    ".L.L.",
];

/// Pine tree for forest tiles.
const TREE: &[&str] = &[
    "...G...",
    "..GGG..",
    ".GGGGG.",
    "GGGGGGG",
    ".GGGGG.",
    "...T...",
];

/// Mountain peak with snow cap.
const PEAK: &[&str] = &[
    "....WW....",
    "...WWWW...",
    "..MMMMMM..",
    ".MMMMMMMM.",
    "MMMMMMMMMM",
];

fn draw_figure(c: &mut Canvas, x: i32, y: i32, scale: i32, shirt: Rgb, pose_b: bool, sword: bool) {
    let pattern = if pose_b { FIGURE_B } else { FIGURE_A };
    c.sprite(
        pattern,
        &[
            ('H', [240, 200, 160]),
            ('B', shirt),
            ('L', [45, 45, 70]),
        ],
        x,
        y,
        scale,
    );
    if sword {
        // Little grey blade raised beside the head.
        let sx = x + 5 * scale;
        c.rect(sx, y - 2 * scale, scale, 4 * scale, [210, 215, 225]);
        c.rect(sx - scale, y + 2 * scale, 3 * scale, scale, [140, 100, 50]);
    }
}

fn draw_house(c: &mut Canvas, x: i32, y: i32, scale: i32, roof: Rgb) {
    c.sprite(
        HOUSE,
        &[
            ('R', roof),
            ('W', [238, 226, 198]),
            ('D', [110, 72, 40]),
            ('Y', [255, 214, 90]),
        ],
        x,
        y,
        scale,
    );
}

fn terrain_color(kind: u8, fertility: f32, x: usize, y: usize) -> Rgb {
    let n = (hash2(x as i32, y as i32, 7) % 24) as i32 - 12;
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
                    color = blend(color, hsl(v.hue(), 0.7, 0.5), 0.16);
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
                    if hash % 3 != 0 {
                        c.sprite(TREE, &[('G', [34, 96, 44]), ('T', [96, 64, 36])],
                                 px - 1, py - 2, (tile/6).max(1) as i32);
                    }
                }
                terrain::MOUNTAIN => {
                    c.sprite(PEAK, &[('W', [245, 248, 252]), ('M', [105, 103, 112])],
                             px - 2, py, (tile/6).max(1) as i32);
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

    // --- villages: houses, tower, walls, villagers --------------------------
    let tick = world.stats().tick;
    let mut villages: Vec<&Village> = world.alive_villages().collect();
    villages.sort_by_key(|v| v.territory());
    for v in villages {
        let (cx, cy) = v.centroid(w, h);
        let roof = hsl(v.hue(), 0.72, 0.45);
        let shirt = hsl(v.hue(), 0.75, 0.38);
        let radius = ((v.territory() as f32 / std::f32::consts::PI).sqrt() * 0.62).max(2.2);
        let houses = v.houses();
        let sprite_scale = (tile / 6).max(1) as i32;
        let house_scale = sprite_scale * if v.population > 4000.0 { 2 } else { 1 };
        for hi in 0..houses {
            // Golden-angle spiral around the centre, deterministic per village.
            let t = hi as f32 / houses.max(1) as f32;
            let angle = hi as f32 * 2.39996 + prand(v.id as u64) * 6.28;
            let r = radius * t.sqrt();
            let hx = cx + angle.cos() * r;
            let hy = cy + angle.sin() * r * 0.8;
            draw_house(
                &mut c,
                (hx * tile as f32) as i32 - 5 * house_scale,
                (hy * tile as f32) as i32 - 8 * house_scale,
                house_scale,
                roof,
            );
        }
        // Watchtower + palisade for defensive villages.
        if v.traits.defense > 0.62 && v.population > 500.0 {
            c.sprite(
                TOWER,
                &[('F', roof), ('S', [150, 148, 155]), ('W', [60, 60, 80]), ('D', [90, 60, 35])],
                (cx * tile as f32) as i32 - 4 * sprite_scale,
                (cy * tile as f32) as i32 - 14 * sprite_scale,
                sprite_scale,
            );
        }
        if v.traits.defense > 0.78 && v.territory() > 60 {
            let steps = 40;
            for s in 0..steps {
                let a = s as f32 / steps as f32 * std::f32::consts::TAU;
                let wx = cx + a.cos() * radius * 1.15;
                let wy = cy + a.sin() * radius * 1.15 * 0.85;
                c.rect((wx * tile as f32) as i32, (wy * tile as f32) as i32 - 3, 2, 4, [122, 88, 52]);
            }
        }
        // Villagers (آدمک‌ها): farmers, wanderers, a soldier or two.
        let agents = ((v.population / 350.0) as usize).clamp(2, 10);
        for ai in 0..agents {
            let seed = (v.id as u64) << 16 | ai as u64;
            let phase = prand(seed) * std::f32::consts::TAU;
            let speed = 0.05 + prand(seed ^ 0xBEEF) * 0.08;
            let orbit = radius * (0.35 + prand(seed ^ 0xF00D) * 0.75);
            let a = phase + tick as f32 * speed;
            let ax = cx + a.cos() * orbit;
            let ay = cy + a.sin() * orbit * 0.8;
            let soldier = ai == 0 && v.traits.aggression > 0.55;
            let farmer = ai % 3 == 1;
            let col = if soldier {
                [190, 50, 45]
            } else if farmer {
                [96, 140, 60]
            } else {
                shirt
            };
            draw_figure(
                &mut c,
                (ax * tile as f32) as i32 - 2 * sprite_scale,
                (ay * tile as f32) as i32 - 7 * sprite_scale,
                sprite_scale,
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
                draw_figure(&mut c, ex - 9, ey - 4, 1, [190, 50, 45], true, true);
                draw_figure(&mut c, ex + 5, ey - 4, 1, [60, 80, 190], false, true);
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
                    draw_figure(&mut c, x as i32 - k * 7, y as i32 - 7, 1,
                                [230, 140, 40], k % 2 == 0, false);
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
