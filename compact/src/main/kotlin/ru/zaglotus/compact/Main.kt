package ru.zaglotus.compact

import kotlinx.coroutines.*
import ru.zaglotus.accounts.application.AccountService
import ru.zaglotus.accounts.application.R2dbcAccountStorage
import ru.zaglotus.accounts.presentation.AccountGrpc
import ru.zaglotus.deadlines.application.DeadlineService
import ru.zaglotus.deadlines.application.PetClient
import ru.zaglotus.deadlines.application.R2dbcDeadlineStorage
import ru.zaglotus.deadlines.presentation.DeadlineGrpc
import ru.zaglotus.pets.application.PetService
import ru.zaglotus.pets.application.R2dbcPetStorage
import ru.zaglotus.pets.presentation.PetGrpc
import ru.zaglotus.platform.*

/** Single-host delivery. A crash before commit replays the event through the pet inbox. */
private suspend fun deliver(source: Database, pets: PetService) {
    while (currentCoroutineContext().isActive) {
        try {
            source.transaction {
                val rows = query(
                    "SELECT id, payload FROM outbox WHERE published_at IS NULL ORDER BY created_at, id LIMIT 20 FOR UPDATE SKIP LOCKED",
                ) { it.uuid("id") to it.string("payload") }
                for ((id, payload) in rows) {
                    pets.handle(eventJson.decodeFromString<BusinessEvent>(payload))
                    update("UPDATE outbox SET published_at = now() WHERE id = $1", id)
                }
            }
            delay(300)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            System.err.println("Outbox delivery retry: ${e.javaClass.simpleName}")
            delay(2000)
        }
    }
}

fun main() = runBlocking {
    val secret = requiredEnv("SERVICE_SECRET")
    suspend fun db(name: String) = openDatabase(databaseConfig().copy(url = requiredEnv("DB_URL") + "/$name"), "db/$name")
    val pets = db("pets")
    val accounts = db("accounts")
    val deadlines = db("deadlines")
    val debugUser = System.getenv("ZAGLOTUS_DEBUG_USER")?.takeIf { it.isNotBlank() }?.let(::uuid)
    val pet = PetService(R2dbcPetStorage(pets))
    val channel = serviceChannel(requiredEnv("PETS_TARGET"), secret)
    val tasks = DeadlineService(R2dbcDeadlineStorage(deadlines), PetClient(channel))
    val users = AccountService(R2dbcAccountStorage(accounts), jwtConfig())
    launch { serve(grpcServer(9091, secret, AccountGrpc(users), DatabaseHealth(accounts)), accounts, emptyList()) }
    launch { serve(grpcServer(9092, secret, DeadlineGrpc(tasks), DatabaseHealth(deadlines)), deadlines, emptyList()) { channel.closeGracefully() } }
    launch { serve(grpcServer(9093, secret, PetGrpc(pet, debugUser = debugUser), DatabaseHealth(pets)), pets, emptyList()) }
    launch { deliver(accounts, pet) }
    launch { deliver(deadlines, pet) }
    withContext(Dispatchers.IO) { ru.zaglotus.gateway.main() }
}
