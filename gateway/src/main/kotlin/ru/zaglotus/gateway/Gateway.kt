package ru.zaglotus.gateway

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.*
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import ru.zaglotus.gateway.application.ServiceClients
import ru.zaglotus.gateway.presentation.*
import ru.zaglotus.platform.JwtConfig
import java.util.UUID

fun Application.gateway(clients: ServiceClients, jwt: JwtConfig, debugResetsEnabled: Boolean = false) {
    install(ContentNegotiation) {
        json(
            Json {
                encodeDefaults = true
                explicitNulls = false
            },
        )
    }
    install(CallLogging)
    configureErrors()
    install(Authentication) {
        jwt("jwt") {
            realm = "zaglotus"
            verifier(JWT.require(Algorithm.HMAC256(jwt.secret)).withIssuer(jwt.issuer).withAudience(jwt.audience).build())
            validate { credential ->
                val id = credential.payload.subject
                if (id != null && runCatching { UUID.fromString(id) }.isSuccess) JWTPrincipal(credential.payload) else null
            }
            challenge { _, _ -> call.respond(HttpStatusCode.Unauthorized, ErrorResponse("unauthorized", "Требуется авторизация")) }
        }
    }
    routing { api(clients, debugResetsEnabled) }
}
