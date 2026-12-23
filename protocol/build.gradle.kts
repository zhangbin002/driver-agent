plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":domain"))
    implementation(libs.serialization.json)
    implementation("com.google.code.gson:gson:2.13.2")
    testImplementation(libs.junit)
}
