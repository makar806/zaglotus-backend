package ru.zaglotus.platform

import io.grpc.Server
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

interface BackgroundWorker {
    suspend fun start()
    suspend fun stop()
}

suspend fun serve(server: Server, database: Database, workers: List<BackgroundWorker>, closeClients: () -> Unit = {}) {
    val stopped = CompletableDeferred<Unit>()
    val shutdownDone = CompletableFuture<Unit>()
    val hook = Thread {
        stopped.complete(Unit)
        shutdownDone.get(30, TimeUnit.SECONDS)
    }
    Runtime.getRuntime().addShutdownHook(hook)
    try {
        workers.forEach { it.start() }
        server.start()
        LoggerFactory.getLogger("Lifecycle").info("gRPC service ready on port {}", server.port)
        stopped.await()
    } finally {
        try {
            withContext(NonCancellable) {
                withContext(Dispatchers.IO) {
                    server.shutdown()
                    if (!server.awaitTermination(10, TimeUnit.SECONDS)) {
                        server.shutdownNow()
                        server.awaitTermination(3, TimeUnit.SECONDS)
                    }
                }
                workers.reversed().forEach { it.stop() }
                withContext(Dispatchers.IO) { closeClients() }
                database.close()
                LoggerFactory.getLogger("Lifecycle").info("Service shutdown completed")
            }
        } finally {
            shutdownDone.complete(Unit)
        }
    }
}
