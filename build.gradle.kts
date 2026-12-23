plugins {
    base
    id("driver-agent.governance")
    alias(libs.plugins.detekt)
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.kapt) apply false
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("config/detekt/detekt.yml"))
    source.setFrom(subprojects.map { it.file("src") })
}

val checkAll by tasks.registering {
    group = "verification"
    description = "Run architecture, Kotlin structure, Android lint and local tests."
    dependsOn("checkGovernance", "detekt", ":app:lintDemoDebug")
    dependsOn(":app:testDemoDebugUnitTest")
}

subprojects {
    val modulePath = path
    plugins.withId("org.jetbrains.kotlin.jvm") {
        checkAll.configure { dependsOn("$modulePath:test") }
    }
    plugins.withId("com.android.library") {
        checkAll.configure { dependsOn("$modulePath:testDebugUnitTest", "$modulePath:lintDebug") }
    }
}
