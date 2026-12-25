package ru.zaglotus.pets

import kotlinx.coroutines.runBlocking
import ru.zaglotus.pets.application.PetService
import ru.zaglotus.pets.application.R2dbcPetStorage
import ru.zaglotus.pets.presentation.PetGrpc
import ru.zaglotus.platform.*

fun main() = runBlocking {
    val database = openDatabase(databaseConfig(), "db/pets")
    val service = PetService(R2dbcPetStorage(database))
    val grpc = PetGrpc(service, debugResetsEnabled = System.getenv("ZAGLOTUS_DEBUG_RESETS") == "true")
    val server =
        grpcServer(System.getenv("GRPC_PORT")?.toInt() ?: 9090, requiredEnv("SERVICE_SECRET"), grpc, DatabaseHealth(database))
    serve(server, database, listOf(EventConsumer(requiredEnv("KAFKA_BOOTSTRAP_SERVERS"), "pets-v1", service::handle)))
}
