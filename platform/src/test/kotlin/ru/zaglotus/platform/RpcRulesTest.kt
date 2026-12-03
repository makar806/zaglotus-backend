package ru.zaglotus.platform

import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class RpcRulesTest {
    @Test
    fun `temporary dependency error is retried and may recover`() = runBlocking {
        val calls = AtomicInteger()
        val result = retryRpc {
            if (calls.incrementAndGet() < 3) throw Status.UNAVAILABLE.asException()
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(3, calls.get())
    }

    @Test
    fun `business error and cancellation are never retried`() = runBlocking {
        val calls = AtomicInteger()
        assertFailsWith<StatusException> {
            retryRpc {
                calls.incrementAndGet()
                throw Status.INVALID_ARGUMENT.asException()
            }
        }
        assertEquals(1, calls.get())
        assertFailsWith<CancellationException> { retryRpc { throw CancellationException("stop") } }
        Unit
    }

    @Test
    fun `retry is bounded and grpc errors preserve business status`() = runBlocking {
        val calls = AtomicInteger()
        assertFailsWith<StatusException> {
            retryRpc {
                calls.incrementAndGet()
                throw Status.DEADLINE_EXCEEDED.asException()
            }
        }
        assertEquals(3, calls.get())
        val cases = listOf(
            ValidationError("bad") to Status.Code.INVALID_ARGUMENT,
            ConflictError("duplicate") to Status.Code.ALREADY_EXISTS,
            MissingError("missing") to Status.Code.NOT_FOUND,
            AuthenticationError() to Status.Code.UNAUTHENTICATED,
            DependencyError("offline") to Status.Code.UNAVAILABLE,
            IllegalStateException("private details") to Status.Code.INTERNAL,
        )
        cases.forEach { (error, code) ->
            val caught = assertFailsWith<StatusException> { grpcCall<Unit> { throw error } }
            assertEquals(code, caught.status.code)
            if (code == Status.Code.INTERNAL) assertFalse(caught.message.orEmpty().contains("private details"))
        }
    }
}
