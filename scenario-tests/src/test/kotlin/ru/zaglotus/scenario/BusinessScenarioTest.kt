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
                reward = -20,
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
