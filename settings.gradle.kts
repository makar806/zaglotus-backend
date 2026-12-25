pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "zaglotus-backend"
include("contracts", "platform", "gateway", "accounts", "deadlines", "pets", "scenario-tests")
include("compact")
