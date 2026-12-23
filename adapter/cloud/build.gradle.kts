plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":domain"))
    implementation(project(":ports"))
    implementation(project(":protocol"))
    implementation(libs.coroutines.core)
    testImplementation(libs.junit)
}
