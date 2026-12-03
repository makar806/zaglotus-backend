package ru.zaglotus.platform

import io.grpc.*
import io.grpc.stub.MetadataUtils
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

private val tokenKey = Metadata.Key.of("x-service-token", Metadata.ASCII_STRING_MARSHALLER)

fun serviceChannel(target: String, secret: String): ManagedChannel {
    val metadata = Metadata().apply { put(tokenKey, secret) }
    return ManagedChannelBuilder.forTarget(target).usePlaintext()
        .maxInboundMessageSize(1024 * 1024)
        .intercept(MetadataUtils.newAttachHeadersInterceptor(metadata)).build()
}

fun grpcServer(port: Int, secret: String, vararg services: BindableService): Server {
    require(secret.length >= 32) { "SERVICE_SECRET must contain at least 32 characters" }
    val auth = object : ServerInterceptor {
        override fun <ReqT : Any, RespT : Any> interceptCall(
            call: ServerCall<ReqT, RespT>,
            headers: Metadata,
            next: ServerCallHandler<ReqT, RespT>,
        ): ServerCall.Listener<ReqT> {
            if (headers.get(tokenKey) != secret) {
                call.close(Status.UNAUTHENTICATED.withDescription("Invalid service credentials"), Metadata())
                return object : ServerCall.Listener<ReqT>() {}
            }
            return next.startCall(call, headers)
        }
    }
    return ServerBuilder.forPort(port).intercept(auth).maxInboundMessageSize(1024 * 1024).also { builder ->
        services.forEach { builder.addService(it) }
    }.build()
}

suspend fun <T> retryRpc(attempts: Int = 3, block: suspend () -> T): T {
    require(attempts > 0)
    for (attempt in 1..attempts) {
        try {
            return block()
        } catch (error: Exception) {
            val code = Status.fromThrowable(error).code
            if (attempt == attempts || code !in setOf(Status.Code.UNAVAILABLE, Status.Code.DEADLINE_EXCEEDED)) throw error
            delay(100L * attempt)
        }
    }
    error("Unreachable retry state")
}

fun ManagedChannel.closeGracefully() {
    shutdown()
    if (!awaitTermination(5, TimeUnit.SECONDS)) shutdownNow()
}
