plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(kotlin("test"))
}

tasks.withType<Test>().configureEach {
    useJUnit()
    // Deterministic property/golden tests must not depend on the host default locale.
    systemProperty("user.language", "en")
    // Phenotype posters are opt-in: render with -Devoui.snapshots=true
    systemProperty("evoui.snapshots", System.getProperty("evoui.snapshots") ?: "false")
    systemProperty(
        "evoui.snapshot.dir",
        System.getProperty("evoui.snapshot.dir") ?: "${rootProject.projectDir}/docs/screenshots",
    )
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
    }
}