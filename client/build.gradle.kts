import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform") version "2.1.21"
    kotlin("plugin.serialization") version "2.1.21"
    kotlin("plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.8.2"
    id("com.android.application") version "8.10.1"
}

kotlin {
    androidTarget { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    jvm("desktop") { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.2")
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
            for (artifact in listOf("core","okhttp","content-negotiation")) {
                implementation("io.ktor:ktor-client-$artifact:3.1.3")
            }
            implementation("io.ktor:ktor-serialization-kotlinx-json:3.1.3")
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.10.1")
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
            }
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}

android {
    namespace = "ru.zaglotus.client"
    compileSdk = 35
    defaultConfig {
        applicationId = "ru.zaglotus.client"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/INDEX.LIST")
    sourceSets["main"].assets.srcDir("src/pet")
    androidResources.noCompress += "webp"
}
compose.resources { packageOfResClass = "zaglotus.resources" }
compose.desktop.application { mainClass = "zaglotus.MainKt" }
kotlin.sourceSets.named("desktopMain") { resources.srcDir("src/pet") }

tasks.register<Sync>("desktopLibs") {
    from(configurations["desktopRuntimeClasspath"])
    into(layout.buildDirectory.dir("runtime"))
}
