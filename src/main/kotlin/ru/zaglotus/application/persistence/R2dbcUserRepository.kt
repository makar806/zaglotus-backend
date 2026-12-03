package ru.zaglotus.application.persistence

import io.r2dbc.spi.R2dbcException
import io.r2dbc.spi.Row
import ru.zaglotus.application.transaction.R2dbcConnectionContext
import ru.zaglotus.domain.exception.ConflictException
import ru.zaglotus.domain.model.User
import java.util.UUID

class R2dbcUserRepository(private val connections: R2dbcConnectionContext) {
    fun create(user: User) {
        try {
            connections.change(
                "INSERT INTO users(id, name, email, password_hash, created_at) VALUES ($1, $2, $3, $4, $5)"
            ) {
                bind(0, user.id)
                bind(1, user.name)
                bind(2, user.email)
                bind(3, user.passwordHash)
                bind(4, user.createdAt.asDatabaseTime())
            }
        } catch (error: R2dbcException) {
            if (error.sqlState == "23505") {
                throw ConflictException("Пользователь с таким email уже существует")
            }
            throw error
        }
    }

    fun findByEmail(email: String): User? = connections.query(
        "SELECT id, name, email, password_hash, created_at FROM users WHERE email = $1",
        { bind(0, email) },
        { it.toUser() }
    ).firstOrNull()

    private fun Row.toUser() = User(
        id = requireNotNull(get("id", UUID::class.java)),
        name = requireNotNull(get("name", String::class.java)),
        email = requireNotNull(get("email", String::class.java)),
        passwordHash = requireNotNull(get("password_hash", String::class.java)),
        createdAt = instant("created_at")
    )
}
