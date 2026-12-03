package ru.zaglotus.accounts

import kotlinx.coroutines.runBlocking
import ru.zaglotus.accounts.application.AccountService
import ru.zaglotus.accounts.application.R2dbcAccountStorage
import ru.zaglotus.accounts.presentation.AccountGrpc
import ru.zaglotus.platform.*

fun main() = runBlocking {
    val database = openDatabase(databaseConfig(), "db/accounts")
    val server = grpcServer(
        System.getenv("GRPC_PORT")?.toInt() ?: 9090,
        requiredEnv("SERVICE_SECRET"),
        AccountGrpc(AccountService(R2dbcAccountStorage(database), jwtConfig())),
        DatabaseHealth(database),
    )
    serve(server, database, listOf(OutboxPublisher(database, requiredEnv("KAFKA_BOOTSTRAP_SERVERS"))))
}
