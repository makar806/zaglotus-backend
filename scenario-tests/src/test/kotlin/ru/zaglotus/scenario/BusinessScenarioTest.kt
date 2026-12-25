package ru.zaglotus.scenario

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.serialization.StringDeserializer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.TestInstance
import org.testcontainers.DockerClientFactory
import ru.zaglotus.gateway.gateway
import ru.zaglotus.platform.*
import java.time.Duration
import java.util.UUID
import kotlin.test.*

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BusinessScenarioTest {
    private val backend by lazy { TestEnvironment() }

    @AfterAll
    fun stop() {
        backend.close()
    }

    @Test
    fun `REST gRPC and Kafka complete full scenario exactly once`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        val deadline = createDeadline(client, user.token)
        val id = deadline["id"]!!.jsonPrimitive.content
        val key = UUID.randomUUID().toString()
        val completed = client.post("/api/v1/deadlines/$id/complete") {
            bearerAuth(user.token)
            header("Idempotency-Key", key)
        }
        assertEquals(HttpStatusCode.Accepted, completed.status)
        assertEquals("/api/v1/deadlines/$id/reward", completed.headers[HttpHeaders.Location])
        eventually {
            client.get("/api/v1/deadlines/$id/reward") { bearerAuth(user.token) }.json()["status"]?.jsonPrimitive?.content == "APPLIED"
        }

        assertEquals(
            HttpStatusCode.Accepted,
            client.post("/api/v1/deadlines/$id/complete") {
                bearerAuth(user.token)
                header("Idempotency-Key", key)
            }.status,
        )
        assertEquals(HttpStatusCode.Conflict, client.post("/api/v1/deadlines/$id/complete") { bearerAuth(user.token) }.status)

        val payload = backend.deadlinesDb.read {
            query("SELECT payload FROM outbox WHERE user_id = $1", uuid(user.id)) { it.string("payload") }.single()
        }
        val event = eventJson.decodeFromString<BusinessEvent>(payload)
        val repeatedEvent = event.copy(id = UUID.randomUUID().toString())
        backend.producer.send(EVENTS_TOPIC, user.id, payload)
        backend.producer.send(EVENTS_TOPIC, user.id, eventJson.encodeToString(repeatedEvent))
        eventually {
            backend.petsDb.read {
                query("SELECT count(*) AS total FROM processed_events WHERE event_id = $1", uuid(repeatedEvent.id)) {
                    it.long("total")
                }.single() ==
                    1L
            }
        }
        val dashboard = client.get("/api/v1/dashboard") { bearerAuth(user.token) }
        assertEquals(HttpStatusCode.OK, dashboard.status)
        val pet = dashboard.json()["pet"]!!.jsonObject
        assertEquals("100", pet["experience"]!!.jsonPrimitive.content)
        assertEquals("1", pet["meals"]!!.jsonPrimitive.content)
        assertEquals("2", pet["level"]!!.jsonPrimitive.content)
        assertEquals(1, dashboard.json()["deadlines"]!!.jsonArray.size)
    }

    @Test
    fun `debug resets are disabled by default`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        val dashboard = client.get("/api/v1/dashboard") { bearerAuth(user.token) }.json()
        assertFalse(dashboard.getValue("debugResetsEnabled").jsonPrimitive.boolean)
        for (operation in listOf("daily", "level")) {
            val result = client.post("/api/v1/debug/reset-$operation") { bearerAuth(user.token) }
            assertEquals(HttpStatusCode.NotFound, result.status)
        }
    }

    @Test
    fun `debug resets preserve reward history and only affect the authenticated pet`() = testApplication {
        application { gateway(backend.clients, backend.jwt, debugResetsEnabled = true) }
        val daily = "/api/v1/debug/reset-daily"
        val level = "/api/v1/debug/reset-level"
        assertEquals(HttpStatusCode.Unauthorized, client.post(daily).status)
        assertEquals(HttpStatusCode.Unauthorized, client.post(level).status)
        val user = register(client)
        val other = register(client)
        awaitPet(client, user.token)
        awaitPet(client, other.token)
        val dashboard = client.get("/api/v1/dashboard") { bearerAuth(user.token) }.json()
        assertTrue(dashboard.getValue("debugResetsEnabled").jsonPrimitive.boolean)
        val owner = uuid(user.id)
        val service = backend.petService
        fun meal(userId: String) = BusinessEvent(
            id = UUID.randomUUID().toString(),
            type = "DEADLINE_COMPLETED",
            userId = userId,
            subjectId = UUID.randomUUID().toString(),
            reward = 100,
        )
        val original = meal(user.id)
        service.handle(original)
        service.handle(meal(user.id))
        service.handle(meal(other.id))
        val unchanged = service.get(uuid(other.id))
        val full = service.get(owner)
        assertEquals(200, full.dailyXp)
        val renewed = client.post("$daily?userId=${other.id}") { bearerAuth(user.token) }
        assertEquals(HttpStatusCode.NoContent, renewed.status)
        assertEquals(full.copy(dailyXp = 0), service.get(owner))
        service.handle(original.copy(id = UUID.randomUUID().toString()))
        assertEquals(full.copy(dailyXp = 0), service.get(owner))
        assertEquals(100, service.reward(owner, uuid(original.subjectId)))
        service.handle(meal(user.id))
        val fed = service.get(owner)
        assertEquals(100, fed.dailyXp)
        assertEquals(300, fed.experience)
        val reset = client.post("$level?userId=${other.id}") { bearerAuth(user.token) }
        assertEquals(HttpStatusCode.NoContent, reset.status)
        assertEquals(fed.copy(experience = 0), service.get(owner))
        assertEquals(1, service.get(owner).level)
        assertEquals(unchanged, service.get(uuid(other.id)))
    }

    @Test
    fun `overdue deadline rejects moving and deletion and applies a signed penalty exactly once`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        val owner = uuid(user.id)
        val service = backend.petService
        for (amount in listOf(100, 20)) {
            service.handle(
                BusinessEvent(
                    UUID.randomUUID().toString(),
                    "DEADLINE_COMPLETED",
                    user.id,
                    UUID.randomUUID().toString(),
                    reward = amount,
                ),
            )
        }
        for (expected in listOf(-100, -20, 0)) {
            val id = createDeadline(client, user.token).getValue("id").jsonPrimitive.content
            backend.deadlinesDb.transaction {
                update("UPDATE deadlines SET due_at = now() - interval '1 minute' WHERE id = $1", uuid(id))
            }
            val path = "/api/v1/deadlines/$id"
            assertEquals(HttpStatusCode.Conflict, client.delete(path) { bearerAuth(user.token) }.status)
            val edit = client.put(path) {
                bearerAuth(user.token)
                contentType(ContentType.Application.Json)
                setBody("""{"title":"Перенос","dueAt":"2035-12-03T20:01:00Z","difficulty":"EASY"}""")
            }
            assertEquals(HttpStatusCode.Conflict, edit.status)
            val key = UUID.randomUUID().toString()
            repeat(2) {
                val response = client.post("$path/complete") {
                    bearerAuth(user.token)
                    header("Idempotency-Key", key)
                }
                assertEquals(HttpStatusCode.Accepted, response.status)
            }
            eventually {
                val reward = client.get("$path/reward") { bearerAuth(user.token) }.json()
                reward.getValue("status").jsonPrimitive.content == "APPLIED" &&
                    reward.getValue("gainedExperience").jsonPrimitive.int == expected
            }
            val pet = service.get(owner)
            assertEquals(1, pet.level)
            assertEquals(120, pet.dailyXp)
            assertEquals(if (expected == -100) 20 else 0, pet.experience)
            service.handle(BusinessEvent(UUID.randomUUID().toString(), "DEADLINE_COMPLETED", user.id, id, reward = -100))
            assertEquals(pet, service.get(owner))
        }
        assertEquals(5, service.get(owner).meals)
    }

    @Test
    fun `concurrent rewards share one UTC allowance and zero XP is applied only once`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        val owner = uuid(user.id)

        fun completion(amount: Int) = BusinessEvent(
            id = UUID.randomUUID().toString(),
            type = "DEADLINE_COMPLETED",
            userId = user.id,
            subjectId = UUID.randomUUID().toString(),
            reward = amount,
        )

        val service = backend.petService
        service.handle(completion(100))
        service.handle(completion(20))
        val racing = List(3) { completion(100) }
        coroutineScope { racing.map { async { service.handle(it) } }.awaitAll() }
        val amounts = racing.map { requireNotNull(service.reward(owner, uuid(it.subjectId))) }
        assertEquals(listOf(0, 0, 80), amounts.sorted())
        val duplicate = racing[amounts.indexOf(0)]
        service.handle(duplicate)
        service.handle(duplicate.copy(id = UUID.randomUUID().toString()))
        assertEquals(5, service.get(owner).meals)
        val dashboard = client.get("/api/v1/dashboard") { bearerAuth(user.token) }.json()
        val pet = dashboard.getValue("pet").jsonObject
        assertEquals(200, pet.getValue("dailyXp").jsonPrimitive.int)
        assertEquals(200, pet.getValue("experience").jsonPrimitive.int)

        val id = createDeadline(client, user.token).getValue("id").jsonPrimitive.content
        val response = client.post("/api/v1/deadlines/$id/complete") { bearerAuth(user.token) }
        assertEquals(HttpStatusCode.Conflict, response.status)
        val current = client.get("/api/v1/deadlines/$id") { bearerAuth(user.token) }.json()
        assertEquals("OPEN", current.getValue("status").jsonPrimitive.content)
        assertEquals(5, service.get(owner).meals)

        backend.petsDb.transaction {
            update("UPDATE rewards SET applied_at = now() - interval '24 hours' WHERE user_id = $1", owner)
        }
        assertEquals(0, service.get(owner).dailyXp)
        service.handle(duplicate.copy(id = UUID.randomUUID().toString()))
        assertEquals(0, service.get(owner).dailyXp)
        service.handle(completion(100))
        assertEquals(300, service.get(owner).experience)
        assertEquals(100, service.get(owner).dailyXp)
        assertEquals(6, service.get(owner).meals)
    }

    @Test
    fun `season split and acknowledgement are idempotent and owner scoped`() = testApplication {
        application { gateway(backend.clients, backend.jwt, debugResetsEnabled = true) }
        val end = "/api/v1/debug/end-season"
        assertEquals(HttpStatusCode.Unauthorized, client.post(end).status)
        val user = register(client)
        val other = register(client)
        awaitPet(client, user.token)
        awaitPet(client, other.token)
        suspend fun season(token: String = user.token) =
            client.get("/api/v1/dashboard") { bearerAuth(token) }.json().getValue("season").jsonObject
        val owner = uuid(user.id)
        val service = backend.petService
        val before = season()
        val key = UUID.randomUUID().toString()
        val meals = listOf(100, 100, 20, -50).map {
            BusinessEvent(UUID.randomUUID().toString(), "DEADLINE_COMPLETED", user.id, UUID.randomUUID().toString(), reward = it)
        }
        meals.forEach { service.handle(it) }
        val state = service.get(owner)
        assertEquals(200, state.dailyXp)
        assertEquals(150, state.experience)
        assertEquals(150, season().getValue("xp").jsonPrimitive.int)
        repeat(2) {
            val result = client.post("$end?userId=${other.id}") {
                bearerAuth(user.token)
                header("Idempotency-Key", key)
            }
            assertEquals(HttpStatusCode.NoContent, result.status)
        }
        val next = season()
        val pending = next.getValue("pending").jsonArray.single().jsonObject
        assertEquals(150, pending.getValue("xp").jsonPrimitive.int)
        assertEquals(meals.map { it.subjectId }.toSet(), pending.getValue("deadlineIds").jsonArray.map { it.jsonPrimitive.content }.toSet())
        assertEquals(before.getValue("startsAt"), pending.getValue("startsAt"))
        assertEquals(next.getValue("startsAt"), pending.getValue("endsAt"))
        assertEquals(before.getValue("endsAt"), next.getValue("endsAt"))
        assertEquals(0, next.getValue("xp").jsonPrimitive.int)
        assertEquals(state, service.get(owner))
        assertTrue(season(other.token).getValue("pending").jsonArray.isEmpty())
        val board = client.get("/api/v1/leaderboard") { bearerAuth(user.token) }.bodyAsText()
        val mine = Json.parseToJsonElement(board).jsonArray.map { it.jsonObject }.single { it.getValue("isMe").jsonPrimitive.boolean }
        assertEquals(0, mine.getValue("seasonXp").jsonPrimitive.int)
        assertEquals(150, mine.getValue("experience").jsonPrimitive.int)
        val ack = "/api/v1/seasons/${pending.getValue("id").jsonPrimitive.content}/ack"
        assertEquals(HttpStatusCode.Unauthorized, client.post(ack).status)
        assertEquals(HttpStatusCode.NotFound, client.post(ack) { bearerAuth(other.token) }.status)
        assertEquals(next, season())
        repeat(2) { assertEquals(HttpStatusCode.NoContent, client.post(ack) { bearerAuth(user.token) }.status) }
        assertTrue(season().getValue("pending").jsonArray.isEmpty())
        assertEquals(HttpStatusCode.NoContent, client.post(end) { bearerAuth(user.token) }.status)
        assertTrue(season().getValue("pending").jsonArray.single().jsonObject.getValue("deadlineIds").jsonArray.isEmpty())
    }

    @Test
    fun `season rollover keeps old meals and skips empty months`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/debug/end-season") { bearerAuth(user.token) }.status)
        val owner = uuid(user.id)
        fun at(utc: String) = ru.zaglotus.pets.application.PetService(
            ru.zaglotus.pets.application.R2dbcPetStorage(
                backend.petsDb,
                java.time.Clock.fixed(java.time.Instant.parse(utc), java.time.ZoneOffset.UTC),
            ),
        )
        val old = at("2024-12-31T20:59:59Z")
        val new = at("2024-12-31T21:00:00Z")
        val empty = at("2025-03-01T22:00:00Z")
        val meal = BusinessEvent(UUID.randomUUID().toString(), "DEADLINE_COMPLETED", user.id, UUID.randomUUID().toString(), reward = 100)
        old.handle(meal)
        assertEquals(100, old.season(owner).xp)
        assertEquals(0, new.season(owner).xp)
        assertEquals(0, new.leaderboard().single { it.pet.userId == owner }.seasonXp)
        new.handle(meal.copy(id = UUID.randomUUID().toString()))
        assertEquals(0, new.season(owner).xp)
        assertEquals(1, empty.season(owner).pending.size)
        assertEquals(listOf(uuid(meal.subjectId)), empty.season(owner).pending.single().deadlineIds)
        assertEquals(100, empty.get(owner).experience)
        assertEquals(2, empty.get(owner).level)
        assertEquals(1, empty.get(owner).meals)
    }

    @Test
    fun `leaderboard only reveals pet stats and identifies viewer even when names coincide`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val path = "/api/v1/leaderboard"
        assertEquals(HttpStatusCode.Unauthorized, client.get(path).status)
        val first = register(client)
        val second = register(client)
        awaitPet(client, first.token)
        awaitPet(client, second.token)
        backend.petsDb.transaction {
            update("UPDATE pets SET experience = 300, meals = 3 WHERE user_id = $1", uuid(first.id))
        }
        for (viewer in listOf(first, second)) {
            val response = client.get(path) { bearerAuth(viewer.token) }
            assertEquals(HttpStatusCode.OK, response.status)
            val board = Json.parseToJsonElement(response.bodyAsText()).jsonArray.map { it.jsonObject }
            val xp = board.map { it.getValue("seasonXp").jsonPrimitive.int }
            assertEquals(xp.sortedDescending(), xp)
            assertTrue(board.size >= 2)
            board.forEach { assertEquals(setOf("name", "experience", "level", "meals", "isMe", "seasonXp"), it.keys) }
            val mine = board.single { it.getValue("isMe").jsonPrimitive.boolean }
            assertEquals(if (viewer == first) 300 else 0, mine.getValue("experience").jsonPrimitive.int)
            assertEquals(if (viewer == first) 3 else 1, mine.getValue("level").jsonPrimitive.int)
        }
    }

    @Test
    fun `unavailable pet service does not close deadline or enqueue reward`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        val id = createDeadline(client, user.token)["id"]!!.jsonPrimitive.content
        backend.stopPets()
        try {
            val response = client.post("/api/v1/deadlines/$id/complete") { bearerAuth(user.token) }
            assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
            assertEquals("service_unavailable", response.json()["code"]!!.jsonPrimitive.content)
            val current = client.get("/api/v1/deadlines/$id") { bearerAuth(user.token) }
            assertEquals("OPEN", current.json()["status"]!!.jsonPrimitive.content)
            val count = backend.deadlinesDb.read {
                query("SELECT count(*) AS total FROM outbox WHERE user_id = $1", uuid(user.id)) { it.long("total") }.single()
            }
            assertEquals(0L, count)
        } finally {
            backend.restartPets()
        }
    }

    @Test
    fun `Kafka outage keeps reward in outbox and delivery resumes after recovery`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        val id = createDeadline(client, user.token)["id"]!!.jsonPrimitive.content
        val docker = DockerClientFactory.instance().client()
        docker.pauseContainerCmd(backend.kafka.containerId).exec()
        try {
            val response = client.post("/api/v1/deadlines/$id/complete") { bearerAuth(user.token) }
            assertEquals(HttpStatusCode.Accepted, response.status)
            delay(6500)
            val pending = backend.deadlinesDb.read {
                query("SELECT count(*) AS total FROM outbox WHERE user_id = $1 AND published_at IS NULL", uuid(user.id)) {
                    it.long("total")
                }.single()
            }
            assertEquals(1L, pending)
            val reward = client.get("/api/v1/deadlines/$id/reward") { bearerAuth(user.token) }
            assertEquals("PENDING", reward.json()["status"]!!.jsonPrimitive.content)
        } finally {
            docker.unpauseContainerCmd(backend.kafka.containerId).exec()
        }
        eventually {
            client.get("/api/v1/deadlines/$id/reward") { bearerAuth(user.token) }.json()["status"]?.jsonPrimitive?.content == "APPLIED"
        }
        assertEquals("100", client.get("/api/v1/pet") { bearerAuth(user.token) }.json()["experience"]!!.jsonPrimitive.content)
    }

    @Test
    fun `parallel completion requests cannot grant two rewards`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val user = register(client)
        awaitPet(client, user.token)
        val id = createDeadline(client, user.token)["id"]!!.jsonPrimitive.content
        val responses = coroutineScope {
            List(2) { async { client.post("/api/v1/deadlines/$id/complete") { bearerAuth(user.token) }.status } }.awaitAll()
        }
        assertEquals(setOf(HttpStatusCode.Accepted, HttpStatusCode.Conflict), responses.toSet())
        eventually { client.get("/api/v1/pet") { bearerAuth(user.token) }.json()["meals"]?.jsonPrimitive?.content == "1" }
        assertEquals("100", client.get("/api/v1/pet") { bearerAuth(user.token) }.json()["experience"]!!.jsonPrimitive.content)
    }

    @Test
    fun `validation authorization ownership login and idempotency are enforced`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/pet").status)
        val invalid = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        assertEquals(HttpStatusCode.BadRequest, invalid.status)
        val email = "${UUID.randomUUID()}@example.com"
        val key = UUID.randomUUID().toString()
        val user = register(client, email, key)
        assertEquals(user.id, register(client, email, key).id)
        val duplicate = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Иван","email":"$email","password":"password123","petName":"Жора"}""")
        }
        assertEquals(HttpStatusCode.Conflict, duplicate.status)
        val login = client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","password":"wrong-password"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, login.status)
        val correctLogin = client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","password":"password123"}""")
        }
        assertEquals(HttpStatusCode.OK, correctLogin.status)
        val other = register(client)
        val deadline = createDeadline(client, user.token)
        val id = deadline["id"]!!.jsonPrimitive.content
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/deadlines/$id") { bearerAuth(other.token) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/deadlines/not-a-uuid") { bearerAuth(user.token) }.status)
        val badDeadline = client.post("/api/v1/deadlines") {
            bearerAuth(user.token)
            contentType(ContentType.Application.Json)
            setBody("""{"title":"A","dueAt":"2000-01-01T10:00:00Z","difficulty":"EASY"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, badDeadline.status)
    }

    @Test
    fun `invalid event is sent to dead letter topic and consumer keeps processing`() = testApplication {
        application { gateway(backend.clients, backend.jwt) }
        val invalid =
            BusinessEvent(
                UUID.randomUUID().toString(),
                "DEADLINE_COMPLETED",
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                reward = -21,
            )
        backend.producer.send(EVENTS_TOPIC, invalid.userId, eventJson.encodeToString(invalid))
        withContext(Dispatchers.IO) {
            KafkaConsumer(
                mapOf(
                    "bootstrap.servers" to backend.kafka.bootstrapServers,
                    "group.id" to "dlq-test-${UUID.randomUUID()}",
                    "auto.offset.reset" to "earliest",
                ),
                StringDeserializer(),
                StringDeserializer(),
            ).use { consumer ->
                consumer.subscribe(listOf(DEAD_LETTER_TOPIC))
                eventually {
                    consumer.poll(Duration.ofMillis(200)).any {
                        eventJson.decodeFromString<BusinessEvent>(it.value()).id == invalid.id
                    }
                }
            }
        }
        val user = register(client)
        awaitPet(client, user.token)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/pet") { bearerAuth(user.token) }.status)
        assertEquals(
            0L,
            backend.petsDb.read {
                query("SELECT count(*) AS total FROM processed_events WHERE event_id = $1", uuid(invalid.id)) { it.long("total") }.single()
            },
        )
    }

    private suspend fun register(
        client: HttpClient,
        email: String = "${UUID.randomUUID()}@example.com",
        key: String = UUID.randomUUID().toString(),
    ): User {
        val response = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            header("Idempotency-Key", key)
            setBody("""{"name":"Иван","email":"$email","password":"password123","petName":"Жора"}""")
        }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val json = response.json()
        return User(json["userId"]!!.jsonPrimitive.content, json["token"]!!.jsonPrimitive.content)
    }

    private suspend fun createDeadline(client: HttpClient, token: String): JsonObject {
        val response = client.post("/api/v1/deadlines") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"title":"Сдать лабораторную","dueAt":"2035-12-03T20:00:00Z","difficulty":"HARD"}""")
        }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return response.json()
    }

    private suspend fun awaitPet(client: HttpClient, token: String) = eventually {
        client.get("/api/v1/pet") { bearerAuth(token) }.status == HttpStatusCode.OK
    }

    private suspend fun eventually(condition: suspend () -> Boolean) = withTimeout(30000) {
        while (!condition()) delay(100)
    }

    private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject
    private data class User(val id: String, val token: String)
}
