package ru.zaglotus.gateway

import io.grpc.Status
import io.ktor.http.HttpStatusCode
import ru.zaglotus.gateway.presentation.toHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ErrorMappingTest {
    @Test
    fun `dependency business and timeout statuses are mapped to HTTP`() {
        val cases = mapOf(
            Status.INVALID_ARGUMENT to HttpStatusCode.BadRequest,
            Status.ALREADY_EXISTS to HttpStatusCode.Conflict,
            Status.NOT_FOUND to HttpStatusCode.NotFound,
            Status.UNAUTHENTICATED to HttpStatusCode.Unauthorized,
            Status.PERMISSION_DENIED to HttpStatusCode.Forbidden,
            Status.UNAVAILABLE to HttpStatusCode.ServiceUnavailable,
            Status.DEADLINE_EXCEEDED to HttpStatusCode.GatewayTimeout,
            Status.INTERNAL to HttpStatusCode.InternalServerError,
        )
        cases.forEach { (grpc, http) -> assertEquals(http, grpc.toHttp().first) }
        assertFalse(Status.INTERNAL.withDescription("database password").toHttp().second.message.contains("password"))
    }
}
