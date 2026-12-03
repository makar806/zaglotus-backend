package ru.zaglotus.application.service

import org.slf4j.LoggerFactory
import ru.zaglotus.application.persistence.R2dbcPetRepository
import ru.zaglotus.application.persistence.R2dbcUserRepository
import ru.zaglotus.application.security.PasswordHasher
import ru.zaglotus.application.security.TokenService
import ru.zaglotus.application.transaction.TransactionManager
import ru.zaglotus.domain.exception.ConflictException
import ru.zaglotus.domain.exception.UnauthorizedException
import ru.zaglotus.domain.model.createPet
import ru.zaglotus.domain.model.createUser
import ru.zaglotus.domain.model.normalizeEmail
import ru.zaglotus.domain.model.validatePassword
import java.time.Clock
import java.util.UUID

private val authLogger = LoggerFactory.getLogger(AuthService::class.java)

data class AuthResult(val userId: UUID, val name: String, val token: String)

class AuthService(
    private val users: R2dbcUserRepository,
    private val pets: R2dbcPetRepository,
    private val transactions: TransactionManager,
    private val passwordHasher: PasswordHasher,
    private val tokens: TokenService,
    private val clock: Clock = Clock.systemUTC()
) {
    fun register(name: String, email: String, password: String, petName: String): AuthResult {
        validatePassword(password)
        val id = UUID.randomUUID()
        val pet = createPet(id, petName)
        val user = createUser(id, name, email, passwordHasher.hash(password), clock.instant())
        transactions.execute {
            if (users.findByEmail(user.email) != null) {
                throw ConflictException("Пользователь с таким email уже существует")
            }
            users.create(user)
            pets.create(pet)
        }
        authLogger.info("User registered: userId={}", id)
        return AuthResult(id, user.name, tokens.create(id))
    }

    fun login(email: String, password: String): AuthResult {
        val normalizedEmail = normalizeEmail(email)
        val user = users.findByEmail(normalizedEmail) ?: throw UnauthorizedException()
        if (!passwordHasher.verify(password, user.passwordHash)) throw UnauthorizedException()
        authLogger.info("User logged in: userId={}", user.id)
        return AuthResult(user.id, user.name, tokens.create(user.id))
    }
}
