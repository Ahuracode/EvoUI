# Testing

The simulation is tested in Rust; the Android side is compile-checked and
packaged by CI.

## How to run

```bash
cd rust && cargo test --workspace     # simulation tests
./gradlew :app:assembleDebug          # installable APK (needs jniLibs for the native core)
./tools/build-rust-android.sh         # cargo-ndk → app/src/main/jniLibs/ (needs NDK)
```

## Inventory

Rust core tests cover: mutation changes traits within bounds, colonization
creates a daughter village with the parent's lineage, battles capture land,
a weaker village can be destroyed, determinism (same seed → same state hash),
toroidal wrap, large-map behaviour, extinction frees territory, terrain
variety, battle/colonize event recording, house-count growth, and PNG
validity/colour.

CI (`.github/workflows/android.yml`) runs the Rust tests, builds the native
library with cargo-ndk (arm64-v8a + armeabi-v7a + x86_64), builds the APKs,
verifies `libevoui_jni.so` inside the arm64 APK, and publishes the release.
