//! Raw WebAssembly exports for the EvoUI web version.
//!
//! No wasm-bindgen, no dependencies: the crate compiles to
//! `wasm32-unknown-unknown` as a cdylib and JavaScript talks to it through
//! a handful of `extern "C"` functions and linear memory:
//!
//! * `evoui_new(seed)` — create a world (warmed up so villages exist).
//! * `evoui_tick(n)` — advance the simulation.
//! * `evoui_render(tile)` — render a full RGBA frame with the exact same
//!   Rust pixel renderer as Android/CLI; returns a pointer into memory.
//!   `evoui_frame_width/height/len` describe the buffer.
//! * `evoui_info()` — UTF-8 JSON with stats + largest villages;
//!   `evoui_info_len()` gives its length.
//!
//! Pointers stay valid until the next call that rewrites the same buffer,
//! so JS must copy/read before calling again (and re-read `memory.buffer`
//! after every call, since growth detaches it).

use evoui_core::render::{render, render_region};
use evoui_core::{Config, World};
use std::cell::RefCell;

struct State {
    world: World,
    frame: Vec<u8>,
    frame_w: usize,
    frame_h: usize,
    info: Vec<u8>,
}

thread_local! {
    static STATE: RefCell<Option<State>> = const { RefCell::new(None) };
}

/// Ticks run at world creation so the first frame already shows villages.
const WARMUP_TICKS: u64 = 250;

fn with_state<R>(f: impl FnOnce(&mut State) -> R) -> R {
    STATE.with(|s| {
        let mut slot = s.borrow_mut();
        let state = slot.get_or_insert_with(|| State {
            world: World::new(Config::default()),
            frame: Vec::new(),
            frame_w: 0,
            frame_h: 0,
            info: Vec::new(),
        });
        f(state)
    })
}

#[no_mangle]
pub extern "C" fn evoui_new(seed: u32) {
    STATE.with(|s| {
        let mut world = World::new(Config { seed: seed as u64, ..Config::default() });
        world.run(WARMUP_TICKS);
        *s.borrow_mut() = Some(State {
            world,
            frame: Vec::new(),
            frame_w: 0,
            frame_h: 0,
            info: Vec::new(),
        });
    });
}

#[no_mangle]
pub extern "C" fn evoui_tick(n: u32) {
    with_state(|s| s.world.run(n as u64));
}

fn store_frame(s: &mut State, canvas: evoui_core::render::Canvas) -> *const u8 {
    s.frame_w = canvas.width;
    s.frame_h = canvas.height;
    s.frame.resize(canvas.pixels.len() * 4, 255);
    for (dst, [r, g, b]) in s.frame.chunks_exact_mut(4).zip(&canvas.pixels) {
        dst[0] = *r;
        dst[1] = *g;
        dst[2] = *b;
    }
    s.frame.as_ptr()
}

/// Render the whole world at `tile` pixels per cell into an RGBA buffer.
/// Returns a pointer to the buffer (length via `evoui_frame_len`).
#[no_mangle]
pub extern "C" fn evoui_render(tile: u32) -> *const u8 {
    with_state(|s| {
        let canvas = render(&s.world, (tile as usize).clamp(2, 12));
        store_frame(s, canvas)
    })
}

/// Render only the visible window: `view_w`×`view_h` cells starting at
/// world cell (`ox`, `oy`) (wraps toroidally). Cost follows the viewport,
/// not the map — this is what the web page calls every frame.
#[no_mangle]
pub extern "C" fn evoui_render_view(tile: u32, ox: i32, oy: i32, view_w: u32, view_h: u32) -> *const u8 {
    with_state(|s| {
        let canvas = render_region(
            &s.world,
            (tile as usize).clamp(2, 12),
            ox,
            oy,
            (view_w as usize).clamp(1, 512),
            (view_h as usize).clamp(1, 512),
        );
        store_frame(s, canvas)
    })
}

#[no_mangle]
pub extern "C" fn evoui_frame_width() -> u32 {
    with_state(|s| s.frame_w as u32)
}

#[no_mangle]
pub extern "C" fn evoui_frame_height() -> u32 {
    with_state(|s| s.frame_h as u32)
}

#[no_mangle]
pub extern "C" fn evoui_frame_len() -> u32 {
    with_state(|s| s.frame.len() as u32)
}

/// JSON: stats + the five largest villages. Returns a pointer to UTF-8
/// bytes (length via `evoui_info_len`).
#[no_mangle]
pub extern "C" fn evoui_info() -> *const u8 {
    with_state(|s| {
        let st = s.world.stats();
        let mut largest: Vec<_> = s.world.alive_villages().collect();
        largest.sort_by(|a, b| {
            b.population
                .partial_cmp(&a.population)
                .unwrap_or(std::cmp::Ordering::Equal)
        });
        let villages: Vec<String> = largest
            .iter()
            .take(5)
            .map(|v| {
                format!(
                    "{{\"name\":\"{}\",\"pop\":{},\"land\":{},\"gen\":{},\"agg\":{:.2},\"fert\":{:.2},\"def\":{:.2},\"exp\":{:.2},\"mut\":{:.2}}}",
                    v.name,
                    v.population as i64,
                    v.territory(),
                    v.generation,
                    v.traits.aggression,
                    v.traits.fertility,
                    v.traits.defense,
                    v.traits.expansion,
                    v.traits.mutation_rate,
                )
            })
            .collect();
        let json = format!(
            "{{\"tick\":{},\"alive\":{},\"founded\":{},\"battles\":{},\"captured\":{},\"extinctions\":{},\"population\":{},\"claimed\":{},\"largest\":[{}]}}",
            st.tick,
            st.villages_alive,
            st.villages_founded,
            st.battles,
            st.cells_captured,
            st.extinctions,
            st.total_population as i64,
            st.claimed_cells,
            villages.join(","),
        );
        s.info = json.into_bytes();
        s.info.as_ptr()
    })
}

#[no_mangle]
pub extern "C" fn evoui_info_len() -> u32 {
    with_state(|s| s.info.len() as u32)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn exports_produce_frame_and_info() {
        evoui_new(42);
        evoui_tick(10);
        let ptr = evoui_render(3);
        assert!(!ptr.is_null());
        assert_eq!(evoui_frame_width(), 192 * 3);
        assert_eq!(evoui_frame_height(), 192 * 3);
        assert_eq!(evoui_frame_len(), 192 * 3 * 192 * 3 * 4);
        let view_ptr = evoui_render_view(6, -10, 170, 64, 64);
        assert!(!view_ptr.is_null());
        assert_eq!(evoui_frame_width(), 64 * 6);
        assert_eq!(evoui_frame_height(), 64 * 6);
        assert_eq!(evoui_frame_len(), 64 * 6 * 64 * 6 * 4);
        let info_ptr = evoui_info();
        let len = evoui_info_len() as usize;
        assert!(len > 50);
        let bytes = unsafe { std::slice::from_raw_parts(info_ptr, len) };
        let text = std::str::from_utf8(bytes).unwrap();
        assert!(text.contains("\"alive\""), "{text}");
        assert!(text.contains("\"largest\""), "{text}");
    }
}
