plugins {
    kotlin("jvm")
    application
}

dependencies { implementation(project(":platform")) }

application { mainClass.set("ru.zaglotus.deadlines.MainKt") }
