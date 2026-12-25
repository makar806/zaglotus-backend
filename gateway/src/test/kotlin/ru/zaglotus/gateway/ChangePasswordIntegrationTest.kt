package ru.zaglotus.gateway

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import ru.zaglotus.contracts.AccountsGrpcKt
import ru.zaglotus.contracts.ChangePasswordCommand
import ru.zaglotus.contracts.Empty
import ru.zaglotus.gateway.application.ServiceClients
import ru.zaglotus.platform.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChangePasswordIntegrationTest {
    @Test
    fun `password route requires JWT and takes account ID from the token`() = testApplication {
        val secret = "password-test-service-secret-at-least-32-characters"
        val jwt = JwtConfig("password-test-jwt-secret-at-least-32-characters")
        val userId = UUID.randomUUID().toString()
        val token = JWT.create().withIssuer(jwt.issuer).withAudience(jwt.audience).withSubject(userId)
            .sign(Algorithm.HMAC256(jwt.secret))
        val received = AtomicReference<ChangePasswordCommand>()
        val service = object : AccountsGrpcKt.AccountsCoroutineImplBase() {
            override suspend fun changePassword(request: ChangePasswordCommand): Empty {
                received.set(request)
                return Empty.getDefaultInstance()
            }
        }
        val server = grpcServer(0, secret, service).start()
        val channel = serviceChannel("localhost:${server.port}", secret)
        try {
            application { gateway(ServiceClients(channel, channel, channel), jwt) }
            val path = "/api/v1/auth/change-password"
            assertEquals(HttpStatusCode.Unauthorized, client.post(path).status)
            assertNull(received.get())
            val response = client.post(path) {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody("""{"currentPassword":"previous123","newPassword":"updated123"}""")
            }
            assertEquals(HttpStatusCode.NoContent, response.status)
            assertEquals(userId, received.get().userId)
            assertEquals("previous123", received.get().currentPassword)
            assertEquals("updated123", received.get().newPassword)
        } finally {
            channel.closeGracefully()
            server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
