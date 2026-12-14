//! Headless demo: `cargo run -p evoui-core -- [ticks] [seed] [size] [png]`
//! Prints periodic stats and a final ASCII map (letter = lineage).
//! With a fourth argument ending in `.png`, also writes a pixel-art
//! snapshot (terrain, pixel houses, stick-figure villagers, battles).

use evoui_core::{Config, World};

fn main() {
    let args: Vec<String> = std::env::args().collect();
    let ticks: u64 = args.get(1).and_then(|s| s.parse().ok()).unwrap_or(3000);
    let seed: u64 = args.get(2).and_then(|s| s.parse().ok()).unwrap_or(42);
    let size: usize = args.get(3).and_then(|s| s.parse().ok()).unwrap_or(256);

    let mut world = World::new(Config {
        width: size,
        height: size,
        seed,
        ..Config::default()
    });
    println!(
        "EvoUI villages: map {size}x{size} (toroidal), seed {seed}, {ticks} ticks"
    );
    let step = (ticks / 10).max(1);
    for t in 0..ticks {
        world.tick();
        if (t + 1) % step == 0 || t + 1 == ticks {
            let s = world.stats();
            println!(
                "tick {:>6} | villages {:>3} | founded {:>4} | battles {:>6} | captured {:>6} | extinct {:>3} | pop {:>9.0} | claimed {:>6}/{}",
                s.tick,
                s.villages_alive,
                s.villages_founded,
                s.battles,
                s.cells_captured,
                s.extinctions,
                s.total_population,
                s.claimed_cells,
                size * size,
            );
        }
    }
    println!("\nMap (letter = lineage, . = empty land):");
    print!("{}", world.ascii_map(96, 40));
    println!("\nLargest villages:");
    let mut alive: Vec<_> = world.alive_villages().collect();
    alive.sort_by_key(|v| std::cmp::Reverse(v.territory()));
    for v in alive.iter().take(10) {
        println!(
            "  #{:<3} {:<18} gen {:<2} pop {:>7.0} land {:>5} agg {:.2} fert {:.2} def {:.2} exp {:.2} mut {:.2}",
            v.id,
            v.name,
            v.generation,
            v.population,
            v.territory(),
            v.traits.aggression,
            v.traits.fertility,
            v.traits.defense,
            v.traits.expansion,
            v.traits.mutation_rate,
        );
    }
    println!("state_hash = {:016x}", world.state_hash());
    if let Some(path) = args.get(4).filter(|a| a.ends_with(".png")) {
        let png = evoui_core::render::render_png_zoomed(&world, 12, 128);
        std::fs::write(path, &png).expect("write png snapshot");
        println!("pixel-art snapshot: {path} ({} bytes)", png.len());
    }
}
