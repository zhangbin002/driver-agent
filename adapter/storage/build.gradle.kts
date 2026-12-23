plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.kapt)
}

android {
    namespace = "io.github.zhangbin002.driveragent.adapter.storage"
    compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

kapt {
    arguments { arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.path) }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":ports"))
    implementation(project(":protocol"))
    implementation(libs.coroutines.core)
    implementation(libs.room.runtime)
    implementation(libs.serialization.json)
    constraints {
        implementation("androidx.annotation:annotation-experimental:1.4.0") {
            because("the cached Room runtime's 1.1.0-rc01 dependency is unavailable offline")
        }
    }
    kapt(libs.room.compiler)
    testImplementation(libs.junit)
}
