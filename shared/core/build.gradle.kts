plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.kotlin.serialization.json)
    implementation(libs.kotlin.coroutines)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlin.coroutines.test)
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())
}
