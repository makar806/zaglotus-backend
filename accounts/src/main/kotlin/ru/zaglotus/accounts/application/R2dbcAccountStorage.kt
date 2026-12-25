package ru.zaglotus.accounts.application

import io.r2dbc.spi.R2dbcException
import io.r2dbc.spi.Row
import ru.zaglotus.accounts.domain.User
import ru.zaglotus.platform.*
import java.util.UUID

class R2dbcAccountStorage(private val database: Database) : AccountStorage {
    override suspend fun <T> read(block: suspend UserRepository.() -> T): T = database.read { block(R2dbcUserRepository(this)) }

    override suspend fun <T> transaction(block: suspend UserRepository.() -> T): T = try {
        database.transaction { block(R2dbcUserRepository(this)) }
    } catch (error: R2dbcException) {
        if (error.sqlState == "23505") throw AccountConflict()
        throw error
    }
}

private class R2dbcUserRepository(private val session: SqlSession) : UserRepository {
    override suspend fun findByEmail(email: String): User? =
        session.query("SELECT * FROM users WHERE email = $1", email) { it.toUser() }.firstOrNull()

    override suspend fun findByRequest(requestId: UUID): User? =
        session.query("SELECT * FROM users WHERE request_id = $1", requestId) { it.toUser() }.firstOrNull()

    override suspend fun findById(userId: UUID): User? =
        session.query("SELECT * FROM users WHERE id = $1", userId) { it.toUser() }.firstOrNull()

    override suspend fun replacePasswordHash(userId: UUID, expectedHash: String, newHash: String): Boolean =
        session.update(
            "UPDATE users SET password_hash = $1 WHERE id = $2 AND password_hash = $3",
            newHash,
            userId,
            expectedHash,
        ) == 1L

    override suspend fun create(user: User, requestId: UUID) {
        session.update(
            "INSERT INTO users(id, name, email, password_hash, pet_name, request_id) VALUES ($1, $2, $3, $4, $5, $6)",
            user.id,
            user.name,
            user.email,
            user.passwordHash,
            user.petName,
            requestId,
        )
    }

    override suspend fun enqueueRegistration(user: User) {
        session.enqueue(
            BusinessEvent(UUID.randomUUID().toString(), "USER_REGISTERED", user.id.toString(), user.id.toString(), user.petName),
        )
    }

    private fun Row.toUser() = User(uuid("id"), string("name"), string("email"), string("password_hash"), string("pet_name"))
}
