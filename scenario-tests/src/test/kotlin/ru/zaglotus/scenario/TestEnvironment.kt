package ru.zaglotus.scenario

import kotlinx.coroutines.runBlocking
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.kafka.KafkaContainer
import ru.zaglotus.accounts.application.AccountService
import ru.zaglotus.accounts.application.R2dbcAccountStorage
import ru.zaglotus.accounts.presentation.AccountGrpc
import ru.zaglotus.deadlines.application.DeadlineService
import ru.zaglotus.deadlines.application.PetClient
import ru.zaglotus.deadlines.application.R2dbcDeadlineStorage
import ru.zaglotus.deadlines.presentation.DeadlineGrpc
import ru.zaglotus.gateway.application.ServiceClients
import ru.zaglotus.pets.application.PetService
import ru.zaglotus.pets.application.R2dbcPetStorage
import ru.zaglotus.pets.presentation.PetGrpc
import ru.zaglotus.platform.*
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private class TestPostgres : PostgreSQLContainer<TestPostgres>("postgres:17-alpine")

class TestEnvironment {
    val jwt = JwtConfig("integration-test-secret-with-at-least-32-characters")
    val secret = "integration-service-secret-with-32-characters"
    private val postgres = TestPostgres().apply { start() }
    val kafka = KafkaContainer("apache/kafka-native:4.0.0").apply { start() }
    val accountsDb = database("accounts")
    val deadlinesDb = database("deadlines")
    val petsDb = database("pets")
    val petService = PetService(R2dbcPetStorage(petsDb))
    private val petGrpc = PetGrpc(petService, debugResetsEnabled = true)
    private val petServer = AtomicReference(grpcServer(0, secret, petGrpc, DatabaseHealth(petsDb)).start())
    private val petPort = petServer.get().port
    private val petChannel = serviceChannel("localhost:$petPort", secret)
    private val accountServer = grpcServer(
        0,
        secret,
        AccountGrpc(AccountService(R2dbcAccountStorage(accountsDb), jwt)),
        DatabaseHealth(accountsDb),
    ).start()
    private val deadlineService = DeadlineService(R2dbcDeadlineStorage(deadlinesDb), PetClient(petChannel))
    private val deadlineServer = grpcServer(0, secret, DeadlineGrpc(deadlineService), DatabaseHealth(deadlinesDb)).start()
    private val channels = listOf(
        serviceChannel("localhost:${accountServer.port}", secret),
        serviceChannel("localhost:${deadlineServer.port}", secret),
        serviceChannel("localhost:$petPort", secret),
    )
    val clients = ServiceClients(channels[0], channels[1], channels[2])
    val producer = EventProducer(kafka.bootstrapServers)
    private val workers = listOf(
        OutboxPublisher(accountsDb, kafka.bootstrapServers),
        OutboxPublisher(deadlinesDb, kafka.bootstrapServers),
        EventConsumer(kafka.bootstrapServers, "scenario-pets", petService::handle),
    )

    init {
        runBlocking {
            ensureTopics(kafka.bootstrapServers)
            workers.forEach { it.start() }
        }
    }

    fun stopPets() {
        petServer.get().shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
    }

    fun restartPets() {
        petServer.set(grpcServer(petPort, secret, petGrpc, DatabaseHealth(petsDb)).start())
    }

    fun close() = runBlocking {
        listOf(accountServer, deadlineServer, petServer.get()).forEach { it.shutdown().awaitTermination(5, TimeUnit.SECONDS) }
        workers.reversed().forEach { it.stop() }
        producer.close()
        (channels + petChannel).forEach { it.closeGracefully() }
        listOf(accountsDb, deadlinesDb, petsDb).forEach { it.close() }
        kafka.stop()
        postgres.stop()
    }

    private fun database(name: String): Database {
        val result = postgres.execInContainer("psql", "-U", postgres.username, "-d", postgres.databaseName, "-c", "CREATE DATABASE $name")
        check(result.exitCode == 0) { result.stderr }
        return runBlocking {
            openDatabase(
                DatabaseConfig(
                    "jdbc:postgresql://${postgres.host}:${postgres.firstMappedPort}/$name",
                    postgres.username,
                    postgres.password,
                ),
                "db/$name",
            )
        }
    }
}
