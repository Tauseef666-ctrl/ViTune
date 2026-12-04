import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(projects.shared.core)
    implementation(projects.shared.network)
    implementation(projects.shared.player)

    implementation(libs.kotlin.coroutines)
    implementation(libs.kotlin.coroutines.swing)

    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())
}

compose.desktop {
    application {
        mainClass = "app.vitune.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi)
            packageName = "ViTune"
            packageVersion = project.version.toString()
            description = "ViTune cross-platform music player"
            vendor = "ViTune contributors"
            copyright = "GPL-3.0"
        }
    }
}
