package ru.zaglotus

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.testcontainers.containers.PostgreSQLContainer
import ru.zaglotus.application.config.AppConfig
import ru.zaglotus.application.config.DatabaseConfig
import ru.zaglotus.application.config.DatabaseFactory
import ru.zaglotus.application.config.JwtConfig
import ru.zaglotus.application.persistence.R2dbcPetRepository
import ru.zaglotus.application.persistence.R2dbcUserRepository
import ru.zaglotus.application.persistence.change
import ru.zaglotus.application.persistence.query
import ru.zaglotus.application.transaction.R2dbcConnectionContext
import ru.zaglotus.application.transaction.R2dbcTransactionManager
import ru.zaglotus.domain.model.createPet
import ru.zaglotus.domain.model.createUser
import ru.zaglotus.presentation.configureZaglotus
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private class TestPostgres(imageName: String) : PostgreSQLContainer<TestPostgres>(imageName)

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZaglotusIntegrationTest {
    private val postgres = TestPostgres("postgres:17-alpine")
    private val databaseConfig by lazy {
        postgres.start()
        DatabaseConfig(postgres.jdbcUrl, postgres.username, postgres.password)
    }
    private val appConfig by lazy {
        AppConfig(
            databaseConfig,
            JwtConfig(
                secret = "integration-test-secret-that-is-long-enough",
                issuer = "zaglotus-test",
                audience = "zaglotus-test-users",
                realm = "zaglotus-test-api"
            )
        )
    }
    private val pool by lazy { DatabaseFactory.create(databaseConfig) }

    @BeforeAll
    fun startDatabase() {
        pool
    }

    @AfterAll
    fun stopDatabase() {
        pool.dispose()
        postgres.stop()
    }

    @BeforeEach
    fun cleanDatabase() {
        R2dbcConnectionContext(pool).change("TRUNCATE TABLE deadlines, pets, users CASCADE")
    }

    @Test
    fun `flyway creates required tables`() {
        val tables = R2dbcConnectionContext(pool).query(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
        ) { row -> requireNotNull(row.get("table_name", String::class.java)) }
        assertEquals(true, tables.containsAll(setOf("users", "pets", "deadlines", "flyway_schema_history")))
    }

    @Test
    fun `transaction rollback removes all changes`() {
        val connections = R2dbcConnectionContext(pool)
        val transactions = R2dbcTransactionManager(connections)
        val users = R2dbcUserRepository(connections)
        val pets = R2dbcPetRepository(connections)
        val userId = UUID.randomUUID()
        val user = createUser(
            userId,
            "Макар",
            "rollback@example.com",
            "password-hash",
            Instant.parse("2026-10-22T12:00:00Z")
        )
        val pet = createPet(userId, "Жора")

        assertFailsWith<IllegalStateException> {
            transactions.execute {
                users.create(user)
                pets.create(pet)
                throw IllegalStateException("test rollback")
            }
        }

        assertNull(users.findByEmail(user.email))
        assertNull(pets.findByUserId(userId))
    }

    @Test
    fun `http scenario registers user completes deadline and feeds pet`() = testApplication {
        application { configureZaglotus(appConfig) }

        val registerResponse = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"name":"Макар","email":"makar@example.com","password":"password123","petName":"Жора"}"""
            )
        }
        assertEquals(HttpStatusCode.Created, registerResponse.status)
        val token = Json.parseToJsonElement(registerResponse.bodyAsText())
            .jsonObject["token"]
            ?.jsonPrimitive
            ?.content
        assertNotNull(token)

        val deadlineResponse = client.post("/api/v1/deadlines") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(
                """{"title":"Сдать лабораторную","description":"До дедлайна","dueAt":"2030-10-22T20:00:00Z","difficulty":"HARD"}"""
            )
        }
        assertEquals(HttpStatusCode.Created, deadlineResponse.status)
        val deadlineId = Json.parseToJsonElement(deadlineResponse.bodyAsText())
            .jsonObject["id"]
            ?.jsonPrimitive
            ?.content
        assertNotNull(deadlineId)

        val completionResponse = client.post("/api/v1/deadlines/$deadlineId/complete") {
            bearerAuth(token)
        }
        assertEquals(HttpStatusCode.OK, completionResponse.status)

        val petResponse = client.get("/api/v1/pet") {
            bearerAuth(token)
        }
        assertEquals(HttpStatusCode.OK, petResponse.status)
        val pet = Json.parseToJsonElement(petResponse.bodyAsText()).jsonObject
        assertEquals(100, pet["experience"]?.jsonPrimitive?.content?.toInt())
        assertEquals(1, pet["meals"]?.jsonPrimitive?.content?.toInt())
        assertEquals(2, pet["level"]?.jsonPrimitive?.content?.toInt())
    }

    @Test
    fun `duplicate registration wrong password and invalid deadline return client errors`() = testApplication {
        application { configureZaglotus(appConfig) }
        val body = """{"name":"Иван","email":"ivan@example.com","password":"password123","petName":"Жора"}"""
        val registered = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(HttpStatusCode.Created, registered.status)

        val duplicate = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(HttpStatusCode.Conflict, duplicate.status)

        val badLogin = client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"ivan@example.com","password":"wrong-password"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, badLogin.status)

        val missingToken = client.get("/api/v1/pet")
        assertEquals(HttpStatusCode.Unauthorized, missingToken.status)

        val token = Json.parseToJsonElement(registered.bodyAsText()).jsonObject["token"]?.jsonPrimitive?.content
        assertNotNull(token)
        val invalidDeadline = client.post("/api/v1/deadlines") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"title":"A","dueAt":"2030-10-22T20:00:00Z","difficulty":"EASY"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, invalidDeadline.status)
    }

    @Test
    fun `deadline can be completed only once`() = testApplication {
        application { configureZaglotus(appConfig) }
        val registered = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Иван","email":"once@example.com","password":"password123","petName":"Жора"}""")
        }
        val token = Json.parseToJsonElement(registered.bodyAsText()).jsonObject["token"]?.jsonPrimitive?.content
        assertNotNull(token)
        val created = client.post("/api/v1/deadlines") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody("""{"title":"Сдать работу","dueAt":"2030-10-22T20:00:00Z","difficulty":"HARD"}""")
        }
        val id = Json.parseToJsonElement(created.bodyAsText()).jsonObject["id"]?.jsonPrimitive?.content
        assertNotNull(id)

        assertEquals(HttpStatusCode.OK, client.post("/api/v1/deadlines/$id/complete") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.Conflict, client.post("/api/v1/deadlines/$id/complete") { bearerAuth(token) }.status)
        val pet = Json.parseToJsonElement(client.get("/api/v1/pet") { bearerAuth(token) }.bodyAsText()).jsonObject
        assertEquals("100", pet["experience"]?.jsonPrimitive?.content)
        assertEquals("1", pet["meals"]?.jsonPrimitive?.content)
    }
}
