package ru.zaglotus.gateway.presentation

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import org.slf4j.LoggerFactory
import ru.zaglotus.platform.ValidationError

fun Application.configureErrors() {
    val logger = LoggerFactory.getLogger("GatewayErrors")
    install(StatusPages) {
        exception<ValidationError> { call, error ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("validation_error", error.message ?: "Некорректные данные"))
        }
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Некорректный JSON или поля запроса"))
        }
        exception<TimeoutCancellationException> { call, _ ->
            call.respond(HttpStatusCode.GatewayTimeout, ErrorResponse("timeout", "Время ожидания сервиса истекло"))
        }
        exception<StatusException> { call, error ->
            val (status, body) = error.status.toHttp()
            call.respond(status, body)
        }
        exception<StatusRuntimeException> { call, error ->
            val (status, body) = error.status.toHttp()
            call.respond(status, body)
        }
        exception<Throwable> { call, error ->
            if (error is CancellationException) throw error
            logger.error("Unhandled gateway error", error)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("internal_error", "Внутренняя ошибка сервера"))
        }
    }
}

fun Status.toHttp(): Pair<HttpStatusCode, ErrorResponse> {
    val (status, code) = when (this.code) {
        Status.Code.INVALID_ARGUMENT -> HttpStatusCode.BadRequest to "validation_error"
        Status.Code.ALREADY_EXISTS, Status.Code.FAILED_PRECONDITION, Status.Code.ABORTED -> HttpStatusCode.Conflict to "conflict"
        Status.Code.NOT_FOUND -> HttpStatusCode.NotFound to "not_found"
        Status.Code.UNAUTHENTICATED -> HttpStatusCode.Unauthorized to "unauthorized"
        Status.Code.PERMISSION_DENIED -> HttpStatusCode.Forbidden to "forbidden"
        Status.Code.UNAVAILABLE, Status.Code.RESOURCE_EXHAUSTED -> HttpStatusCode.ServiceUnavailable to "service_unavailable"
        Status.Code.DEADLINE_EXCEEDED, Status.Code.CANCELLED -> HttpStatusCode.GatewayTimeout to "timeout"
        else -> HttpStatusCode.InternalServerError to "internal_error"
    }
    val message = when (code) {
        "internal_error" -> "Внутренняя ошибка сервера"
        "timeout" -> "Время ожидания сервиса истекло"
        "service_unavailable" -> "Один из сервисов временно недоступен. Повторите запрос позже"
        else -> description ?: "Ошибка запроса"
    }
    return status to ErrorResponse(code, message)
}
