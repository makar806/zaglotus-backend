plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    `java-library`
}

dependencies {
    api(project(":contracts"))
    api("io.grpc:grpc-netty-shaded:1.73.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-reactor:1.10.2")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-jdk8:1.10.2")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    api("org.postgresql:r2dbc-postgresql:1.0.9.RELEASE")
    api("io.r2dbc:r2dbc-pool:1.0.2.RELEASE")
    api("org.apache.kafka:kafka-clients:4.0.0")
    api("com.auth0:java-jwt:4.5.0")
    api("ch.qos.logback:logback-classic:1.5.20")
    implementation("org.postgresql:postgresql:42.7.8")
    implementation("org.flywaydb:flyway-core:13.0.0")
    implementation("org.flywaydb:flyway-database-postgresql:13.0.0")
}
