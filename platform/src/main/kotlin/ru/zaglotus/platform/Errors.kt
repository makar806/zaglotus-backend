package ru.zaglotus.platform

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import io.r2dbc.spi.R2dbcException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import org.slf4j.LoggerFactory
import java.time.Instant
import java.util.UUID

class ValidationError(message: String) : RuntimeException(message)
class ConflictError(message: String) : RuntimeException(message)
class MissingError(message: String) : RuntimeException(message)
class AuthenticationError(message: String = "Неверный email или пароль") : RuntimeException(message)
class DependencyError(message: String) : RuntimeException(message)

fun uuid(value: String): UUID = try {
    UUID.fromString(value)
} catch (_: IllegalArgumentException) {
    throw ValidationError("Некорректный идентификатор")
}

fun instant(value: String): Instant = try {
    Instant.parse(value)
} catch (_: java.time.format.DateTimeParseException) {
    throw ValidationError("Дата должна быть в формате ISO-8601 UTC")
}

suspend fun <T> grpcCall(block: suspend () -> T): T = try {
    block()
} catch (error: Throwable) {
    val status = when (error) {
        is ValidationError -> Status.INVALID_ARGUMENT.withDescription(error.message)
        is ConflictError -> Status.ALREADY_EXISTS.withDescription(error.message)
        is MissingError -> Status.NOT_FOUND.withDescription(error.message)
        is AuthenticationError -> Status.UNAUTHENTICATED.withDescription(error.message)
        is DependencyError -> Status.UNAVAILABLE.withDescription(error.message)
        is TimeoutCancellationException -> Status.DEADLINE_EXCEEDED.withDescription("Время ожидания истекло")
        is CancellationException -> throw error
        is StatusException -> throw error
        is StatusRuntimeException -> throw error
        is R2dbcException -> {
            LoggerFactory.getLogger("GrpcErrors").error("Database operation failed", error)
            Status.UNAVAILABLE.withDescription("База данных временно недоступна")
        }
        else -> {
            LoggerFactory.getLogger("GrpcErrors").error("Unhandled service error", error)
            Status.INTERNAL.withDescription("Внутренняя ошибка сервера")
        }
    }
    throw status.asException()
}
