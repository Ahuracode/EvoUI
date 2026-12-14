# Third-party notices

EvoUI is distributed under GPL-3.0 (`LICENSE`). The village simulation
(`rust/evoui-core`, `rust/evoui-jni`) and the Android app are original work in
this repository; no third-party simulation code is included. (Versions
2.0–3.1 contained a NanoPond port; it was removed entirely in 3.2.)

## Runtime dependencies

| Library | Licence |
|---|---|
| AndroidX Core, AppCompat, Activity, ConstraintLayout | Apache-2.0 |
| Jetpack Compose (UI, Material 3, Material Icons) | Apache-2.0 |
| Material Components for Android | Apache-2.0 |
| Kotlin standard library | Apache-2.0 |

No analytics, advertising, network or cloud SDK is present. The app declares
no `INTERNET` permission.

## Development-only dependencies

JUnit 4 (EPL-1.0), AndroidX Test / Espresso / Compose UI Test (Apache-2.0).
Not shipped in the APK.
