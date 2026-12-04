@file:Suppress("UnstableApiUsage")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
        maven("https://git.bartoostveen.nl/api/packages/bart/maven")
    }
}

pluginManagement {
    resolutionStrategy {
        repositories {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "vitune"

// Android-only modules are skipped when building just the desktop app, e.g.
// `./gradlew -Pvitune.desktopOnly :desktopApp:createDistributable`. This keeps
// desktop CI runners from needing an Android SDK.
val desktopOnlyProperty = gradle.startParameter.projectProperties["vitune.desktopOnly"]
val desktopOnly = (desktopOnlyProperty != null && desktopOnlyProperty != "false") ||
    System.getenv("VITUNE_DESKTOP_ONLY") == "true"

include(":shared:core")
include(":shared:network")
include(":shared:player")
include(":desktopApp")
include(":ktor-client-brotli")
include(":providers:common")
include(":providers:github")
include(":providers:innertube")
include(":providers:kugou")
include(":providers:lrclib")
include(":providers:piped")
include(":providers:sponsorblock")
include(":providers:translate")

if (!desktopOnly) {
    include(":app")
    include(":core:data")
    include(":core:material-compat")
    include(":core:ui")
    include(":compose:persist")
    include(":compose:preferences")
    include(":compose:routing")
    include(":compose:reordering")
}
