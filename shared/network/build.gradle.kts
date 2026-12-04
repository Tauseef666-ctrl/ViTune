plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(projects.shared.core)
    implementation(projects.providers.common)
    implementation(projects.providers.innertube)
    implementation(projects.providers.lrclib)

    implementation(libs.kotlin.coroutines)
    implementation(libs.ktor.client.core)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlin.coroutines.test)
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())
}
