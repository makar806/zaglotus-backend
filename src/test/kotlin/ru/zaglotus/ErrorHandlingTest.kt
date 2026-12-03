package ru.zaglotus

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.zaglotus.domain.exception.ConflictException
import ru.zaglotus.domain.exception.NotFoundException
import ru.zaglotus.domain.exception.UnauthorizedException
import ru.zaglotus.domain.exception.ValidationException
import ru.zaglotus.presentation.error.configureErrorHandling
import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorHandlingTest {
    @Test
    fun `all known and unexpected exceptions have correct response`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            configureErrorHandling()
            routing {
                get("/validation") { throw ValidationException("bad value") }
                get("/bad-request") { throw BadRequestException("bad body") }
                get("/not-found") { throw NotFoundException("missing") }
                get("/conflict") { throw ConflictException("duplicate") }
                get("/unauthorized") { throw UnauthorizedException("no token") }
                get("/unexpected") { throw IllegalStateException("secret details") }
            }
        }

        val cases = listOf(
            Triple("validation", HttpStatusCode.BadRequest, "validation_error"),
            Triple("bad-request", HttpStatusCode.BadRequest, "bad_request"),
            Triple("not-found", HttpStatusCode.NotFound, "not_found"),
            Triple("conflict", HttpStatusCode.Conflict, "conflict"),
            Triple("unauthorized", HttpStatusCode.Unauthorized, "unauthorized"),
            Triple("unexpected", HttpStatusCode.InternalServerError, "internal_error")
        )
        cases.forEach { (path, status, code) ->
            val response = client.get("/$path")
            assertEquals(status, response.status)
            val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            assertEquals(code, body["code"]?.jsonPrimitive?.content)
            if (path == "unexpected") {
                assertEquals("Внутренняя ошибка сервера", body["message"]?.jsonPrimitive?.content)
            }
        }
    }
}
