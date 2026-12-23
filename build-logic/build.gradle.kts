plugins {
    `java-gradle-plugin`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:2.0.0")
}

gradlePlugin {
    plugins {
        create("driverAgentGovernance") {
            id = "driver-agent.governance"
            implementationClass = "driveragent.governance.GovernancePlugin"
        }
    }
}

val governanceSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Verifies the architecture and Kotlin structure rules against fixtures."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("driveragent.governance.GovernanceSelfTest")
}

tasks.check {
    dependsOn(governanceSelfTest)
}
