pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    // Downloads the JDK 25 toolchain the upstream extractor asks for
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") // nanojson (extractor dependency)
    }
}

rootProject.name = "Nontoon"
include(":app")

// Upstream PipePipeExtractor (git submodule, never edited). Its own build is used as-is; Gradle substitutes the
// dependency coordinates below with the local project.
includeBuild("extractor")
