plugins {
    kotlin("jvm")
    application
}
dependencies {
    for (module in listOf("platform", "accounts", "pets", "deadlines", "gateway")) {
        implementation(project(":$module"))
    }
}
application { mainClass.set("ru.zaglotus.compact.MainKt") }
