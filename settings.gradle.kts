pluginManagement {
    includeBuild("build-logic") { name = "driver-agent-build-logic" }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "driver-agent"
include(":app", ":ui", ":protocol", ":application", ":runtime", ":ports", ":domain")
include(":adapter:asr", ":adapter:cloud", ":adapter:files", ":adapter:storage", ":adapter:vehicle-sim")
