package ru.zaglotus.deadlines

import kotlinx.coroutines.runBlocking
import ru.zaglotus.deadlines.application.DeadlineService
import ru.zaglotus.deadlines.application.PetClient
import ru.zaglotus.deadlines.application.R2dbcDeadlineStorage
import ru.zaglotus.deadlines.presentation.DeadlineGrpc
import ru.zaglotus.platform.*

fun main() = runBlocking {
    val database = openDatabase(databaseConfig(), "db/deadlines")
    val secret = requiredEnv("SERVICE_SECRET")
    val petChannel = serviceChannel(requiredEnv("PETS_TARGET"), secret)
    val service = DeadlineService(R2dbcDeadlineStorage(database), PetClient(petChannel))
    val server = grpcServer(System.getenv("GRPC_PORT")?.toInt() ?: 9090, secret, DeadlineGrpc(service), DatabaseHealth(database))
    serve(server, database, listOf(OutboxPublisher(database, requiredEnv("KAFKA_BOOTSTRAP_SERVERS")))) { petChannel.closeGracefully() }
}
