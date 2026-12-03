package ru.zaglotus.accounts.application

import io.r2dbc.spi.Row
import ru.zaglotus.accounts.domain.User
import ru.zaglotus.platform.SqlSession
import ru.zaglotus.platform.string
import ru.zaglotus.platform.uuid
import java.util.UUID

class UserRepository {
    suspend fun findByEmail(session: SqlSession, email: String): User? =
        session.query("SELECT * FROM users WHERE email = $1", email) { it.toUser() }.firstOrNull()

    suspend fun findByRequest(session: SqlSession, requestId: UUID): User? =
        session.query("SELECT * FROM users WHERE request_id = $1", requestId) { it.toUser() }.firstOrNull()

    suspend fun findById(session: SqlSession, userId: UUID): User? =
        session.query("SELECT * FROM users WHERE id = $1", userId) { it.toUser() }.firstOrNull()

    suspend fun create(session: SqlSession, user: User, requestId: UUID) {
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

    private fun Row.toUser() = User(uuid("id"), string("name"), string("email"), string("password_hash"), string("pet_name"))
}
