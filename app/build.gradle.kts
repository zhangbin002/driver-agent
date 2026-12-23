plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.zhangbin002.driveragent.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.zhangbin002.driveragent"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    flavorDimensions += "vehicle"
    productFlavors {
        create("demo") { dimension = "vehicle" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":domain"))
    implementation(project(":ports"))
    implementation(project(":protocol"))
    implementation(project(":application"))
    implementation(project(":runtime"))
    implementation(project(":ui"))
    implementation(project(":adapter:cloud"))
    implementation(project(":adapter:vehicle-sim"))
    implementation(project(":adapter:asr"))
    implementation(project(":adapter:files"))
    implementation(project(":adapter:storage"))
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.coroutines.core)
    testImplementation(libs.junit)
}
