package ru.zaglotus.gateway

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import ru.zaglotus.gateway.application.ServiceClients
import ru.zaglotus.platform.*

fun main() {
    val secret = requiredEnv("SERVICE_SECRET")
    val channels = listOf("ACCOUNTS_TARGET", "DEADLINES_TARGET", "PETS_TARGET").map { serviceChannel(requiredEnv(it), secret) }
    val clients = ServiceClients(channels[0], channels[1], channels[2])
    val engine = embeddedServer(Netty, port = System.getenv("PORT")?.toInt() ?: 8080, host = "0.0.0.0") {
        gateway(clients, jwtConfig(), debugResetsEnabled = System.getenv("ZAGLOTUS_DEBUG_RESETS") == "true")
    }
    Runtime.getRuntime().addShutdownHook(
        Thread {
            engine.stop(1000, 10000)
            channels.forEach { it.closeGracefully() }
        },
    )
    engine.start(wait = true)
}
