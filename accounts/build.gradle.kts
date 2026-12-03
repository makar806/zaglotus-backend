plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":platform"))
    implementation("at.favre.lib:bcrypt:0.10.2")
}

application { mainClass.set("ru.zaglotus.accounts.MainKt") }
