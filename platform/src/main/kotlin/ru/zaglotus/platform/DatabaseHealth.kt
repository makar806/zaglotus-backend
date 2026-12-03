package ru.zaglotus.platform

import ru.zaglotus.contracts.Empty
import ru.zaglotus.contracts.HealthGrpcKt

class DatabaseHealth(private val database: Database) : HealthGrpcKt.HealthCoroutineImplBase() {
    override suspend fun check(request: Empty): Empty = grpcCall {
        database.read { query("SELECT 1 AS result") { it.int("result") } }
        Empty.getDefaultInstance()
    }
}
