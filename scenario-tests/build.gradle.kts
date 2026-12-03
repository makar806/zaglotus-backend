plugins { kotlin("jvm") }

dependencies {
    testImplementation(project(":gateway"))
    testImplementation(project(":accounts"))
    testImplementation(project(":deadlines"))
    testImplementation(project(":pets"))
    testImplementation(project(":platform"))
    testImplementation("io.ktor:ktor-server-test-host:3.6.0")
    testImplementation("org.testcontainers:postgresql:1.21.4")
    testImplementation("org.testcontainers:kafka:1.21.4")
}
