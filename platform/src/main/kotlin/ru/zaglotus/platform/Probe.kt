package ru.zaglotus.platform

import ru.zaglotus.contracts.Empty
import ru.zaglotus.contracts.HealthGrpc
import java.util.concurrent.TimeUnit

fun main() {
    val channel = serviceChannel("127.0.0.1:${System.getenv("GRPC_PORT") ?: "9090"}", requiredEnv("SERVICE_SECRET"))
    try {
        HealthGrpc.newBlockingStub(channel).withDeadlineAfter(2, TimeUnit.SECONDS).check(Empty.getDefaultInstance())
    } finally {
        channel.closeGracefully()
    }
}
