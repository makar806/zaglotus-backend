package ru.zaglotus.gateway

import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import ru.zaglotus.contracts.Empty
import ru.zaglotus.contracts.HealthGrpcKt
import ru.zaglotus.gateway.application.ServiceClients
import ru.zaglotus.platform.*
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class DeadlineIntegrationTest {
    @Test
    fun `slow gRPC dependency produces HTTP 504`() = testApplication {
        val secret = "deadline-test-service-secret-at-least-32-characters"
        val service = object : HealthGrpcKt.HealthCoroutineImplBase() {
            override suspend fun check(request: Empty): Empty {
                delay(5000)
                return Empty.getDefaultInstance()
            }
        }
        val server = grpcServer(0, secret, service).start()
        val channel = serviceChannel("localhost:${server.port}", secret)
        try {
            application { gateway(ServiceClients(channel, channel, channel), JwtConfig("test-jwt-secret-with-at-least-32-characters")) }
            assertEquals(HttpStatusCode.GatewayTimeout, client.get("/ready").status)
        } finally {
            channel.closeGracefully()
            server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
