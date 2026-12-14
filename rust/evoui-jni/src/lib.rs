//! JNI bridge: exposes `evoui_core::World` to
//! `dev.evoui.villages.VillageEngine` in the Android app.
//!
//! The world lives behind an opaque `jlong` handle (a boxed `World`).
//! All functions are defensive: a null/invalid handle is a no-op or
//! returns an empty result instead of crashing the app.

use evoui_core::{Config, World};
use jni::objects::{JClass, JObjectArray, JString};
use jni::sys::{jdoubleArray, jint, jintArray, jlong, jobjectArray};
use jni::JNIEnv;

fn world_mut<'a>(handle: jlong) -> Option<&'a mut World> {
    if handle == 0 {
        None
    } else {
        // SAFETY: handle comes from nativeCreate (Box::into_raw) and is
        // only freed by nativeDestroy; Kotlin owns the lifecycle.
        Some(unsafe { &mut *(handle as *mut World) })
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeCreate(
    _env: JNIEnv,
    _class: JClass,
    seed: jlong,
    width: jint,
    height: jint,
    initial_villages: jint,
) -> jlong {
    let config = Config {
        width: width.clamp(32, 1024) as usize,
        height: height.clamp(32, 1024) as usize,
        initial_villages: initial_villages.clamp(1, 200) as usize,
        seed: seed as u64,
        ..Config::default()
    };
    Box::into_raw(Box::new(World::new(config))) as jlong
}

#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        // SAFETY: see world_mut.
        unsafe { drop(Box::from_raw(handle as *mut World)) };
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeTick(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    ticks: jint,
) {
    if let Some(world) = world_mut(handle) {
        world.run(ticks.clamp(0, 10_000) as u64);
    }
}

/// Owner grid, row-major village ids, -1 for empty land.
#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeOwnerGrid(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jintArray {
    let grid: Vec<i32> = match world_mut(handle) {
        Some(world) => world.owner_grid(),
        None => Vec::new(),
    };
    match env.new_int_array(grid.len() as jint) {
        Ok(array) => {
            let _ = env.set_int_array_region(&array, 0, &grid);
            array.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

/// [tick, villagesAlive, villagesFounded, battles, cellsCaptured,
///  extinctions, totalPopulation, claimedCells]
#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeStats(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jdoubleArray {
    let stats: Vec<f64> = match world_mut(handle) {
        Some(world) => {
            let s = world.stats();
            vec![
                s.tick as f64,
                s.villages_alive as f64,
                s.villages_founded as f64,
                s.battles as f64,
                s.cells_captured as f64,
                s.extinctions as f64,
                s.total_population as f64,
                s.claimed_cells as f64,
            ]
        }
        None => vec![0.0; 8],
    };
    match env.new_double_array(stats.len() as jint) {
        Ok(array) => {
            let _ = env.set_double_array_region(&array, 0, &stats);
            array.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

/// Flattened alive-village records, 13 doubles each:
/// [id, lineage, generation, population, territory, hue, aggression,
///  fertility, defense, expansion, mutationRate, centerX, centerY]
#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeVillages(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jdoubleArray {
    let mut flat: Vec<f64> = Vec::new();
    if let Some(world) = world_mut(handle) {
        for v in world.alive_villages() {
            flat.extend_from_slice(&[
                v.id as f64,
                v.lineage as f64,
                v.generation as f64,
                v.population as f64,
                v.territory() as f64,
                v.hue() as f64,
                v.traits.aggression as f64,
                v.traits.fertility as f64,
                v.traits.defense as f64,
                v.traits.expansion as f64,
                v.traits.mutation_rate as f64,
                v.center.0 as f64,
                v.center.1 as f64,
            ]);
        }
    }
    match env.new_double_array(flat.len() as jint) {
        Ok(array) => {
            let _ = env.set_double_array_region(&array, 0, &flat);
            array.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

/// Village names aligned with `nativeVillages` records.
#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeVillageNames(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jobjectArray {
    let names: Vec<String> = match world_mut(handle) {
        Some(world) => world.alive_villages().map(|v| v.name.clone()).collect(),
        None => Vec::new(),
    };
    let empty = match env.new_string("") {
        Ok(s) => s,
        Err(_) => return std::ptr::null_mut(),
    };
    let array: JObjectArray = match env.new_object_array(names.len() as jint, "java/lang/String", &empty) {
        Ok(a) => a,
        Err(_) => return std::ptr::null_mut(),
    };
    for (i, name) in names.iter().enumerate() {
        if let Ok(s) = env.new_string(name) {
            let s: JString = s;
            let _ = env.set_object_array_element(&array, i as jint, s);
        }
    }
    array.into_raw()
}

/// Terrain kind per cell (0 water, 1 grass, 2 forest, 3 mountain, 4 sand).
#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeTerrainGrid(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jintArray {
    let grid: Vec<i32> = match world_mut(handle) {
        Some(world) => world.terrain_grid().iter().map(|&t| t as i32).collect(),
        None => Vec::new(),
    };
    match env.new_int_array(grid.len() as jint) {
        Ok(array) => {
            let _ = env.set_int_array_region(&array, 0, &grid);
            array.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

/// Recent visible events, 8 doubles each:
/// [kind, tick, x, y, fromX, fromY, village, other]
/// kind: 0 battle, 1 capture, 2 colonize, 3 extinction.
#[no_mangle]
pub extern "system" fn Java_dev_evoui_villages_VillageEngine_nativeEvents(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    max_age: jlong,
) -> jdoubleArray {
    let mut flat: Vec<f64> = Vec::new();
    if let Some(world) = world_mut(handle) {
        for e in world.recent_events(max_age.clamp(0, 100_000) as u64) {
            flat.extend_from_slice(&[
                e.kind as u8 as f64,
                e.tick as f64,
                e.x as f64,
                e.y as f64,
                e.from_x as f64,
                e.from_y as f64,
                e.village as f64,
                e.other as f64,
            ]);
        }
    }
    match env.new_double_array(flat.len() as jint) {
        Ok(array) => {
            let _ = env.set_double_array_region(&array, 0, &flat);
            array.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}
