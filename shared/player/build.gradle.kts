plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(projects.shared.core)
    implementation(libs.kotlin.coroutines)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlin.coroutines.test)
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())
}
