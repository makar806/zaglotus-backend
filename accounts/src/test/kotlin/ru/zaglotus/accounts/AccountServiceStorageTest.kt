package ru.zaglotus.accounts

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import ru.zaglotus.accounts.application.AccountService
import ru.zaglotus.accounts.application.AccountStorage
import ru.zaglotus.accounts.application.UserRepository
import ru.zaglotus.accounts.domain.User
import ru.zaglotus.platform.AuthenticationError
import ru.zaglotus.platform.ConflictError
import ru.zaglotus.platform.JwtConfig
import ru.zaglotus.platform.ValidationError
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class AccountServiceStorageTest {
    private class TestStorage :
        AccountStorage,
        UserRepository {
        val users = mutableMapOf<UUID, User>()
        val events = mutableListOf<User>()

        override suspend fun <T> read(block: suspend UserRepository.() -> T): T = block(this)
        override suspend fun <T> transaction(block: suspend UserRepository.() -> T): T = block(this)
        override suspend fun findByEmail(email: String): User? = users.values.firstOrNull { it.email == email }
        override suspend fun findByRequest(requestId: UUID): User? = users[requestId]
        override suspend fun findById(userId: UUID): User? = users.values.firstOrNull { it.id == userId }
        override suspend fun replacePasswordHash(userId: UUID, expectedHash: String, newHash: String): Boolean {
            val entry = users.entries.firstOrNull { it.value.id == userId && it.value.passwordHash == expectedHash }
                ?: return false
            entry.setValue(entry.value.copy(passwordHash = newHash))
            return true
        }
        override suspend fun create(user: User, requestId: UUID) {
            users[requestId] = user
        }
        override suspend fun enqueueRegistration(user: User) {
            events.add(user)
        }
    }

    @Test
    fun `password replacement validates credentials and preserves the account`() = runBlocking {
        val storage = TestStorage()
        val service = AccountService(storage, JwtConfig("test-secret-with-at-least-thirty-two-characters"))
        val mail = "change@example.com"
        val userId = service.register("Ирина", mail, "original123", "Плюш", UUID.randomUUID()).userId
        val user = service.profile(userId)
        assertFailsWith<ValidationError> { service.changePassword(userId, "wrong1234", "updated123") }
        assertFailsWith<ValidationError> { service.changePassword(userId, "original123", "short") }
        assertFailsWith<ValidationError> { service.changePassword(userId, "original123", "original123") }
        assertEquals(user, service.profile(userId))

        service.changePassword(userId, "original123", "updated123")
        val updated = service.profile(userId)
        assertNotEquals("updated123", updated.passwordHash)
        assertNotEquals(user.passwordHash, updated.passwordHash)
        assertEquals(user.copy(passwordHash = updated.passwordHash), updated)
        assertFailsWith<AuthenticationError> { service.login(mail, "original123") }
        assertEquals(userId, service.login(mail, "updated123").userId)
        assertEquals(1, storage.events.size)
    }

    @Test
    fun `registration uses injected storage and repeated request does not create another user`() = runBlocking {
        val storage = TestStorage()
        val service = AccountService(storage, JwtConfig("test-secret-with-at-least-thirty-two-characters"))
        val requestId = UUID.randomUUID()

        val first = service.register(" Макар ", "MAKAR@example.com", "password123", "Заглотус", requestId)
        val repeat = service.register("Макар", "makar@example.com", "password123", "Заглотус", requestId)

        assertEquals(first.userId, repeat.userId)
        assertEquals(1, storage.users.size)
        assertEquals(1, storage.events.size)
        assertEquals("makar@example.com", storage.users.getValue(requestId).email)
        assertNotEquals("password123", storage.users.getValue(requestId).passwordHash)
        assertFailsWith<ConflictError> {
            service.register("Другое имя", "makar@example.com", "password123", "Заглотус", requestId)
        }
        Unit
    }
}
