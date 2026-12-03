package ru.zaglotus.accounts.application

import at.favre.lib.crypto.bcrypt.BCrypt
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.r2dbc.spi.R2dbcException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import ru.zaglotus.accounts.domain.*
import ru.zaglotus.platform.*
import java.time.Clock
import java.time.Duration
import java.util.UUID

data class LoginResult(val userId: UUID, val name: String, val token: String)

class AccountService(
    private val database: Database,
    private val jwt: JwtConfig,
    private val users: UserRepository = UserRepository(),
    private val clock: Clock = Clock.systemUTC(),
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    suspend fun register(name: String, email: String, password: String, petName: String, requestId: UUID): LoginResult {
        val normalizedName = cleanName(name)
        val normalizedEmail = cleanEmail(email)
        val normalizedPetName = cleanName(petName, 30)
        validatePassword(password)
        val existing = database.read { users.findByRequest(this, requestId) }
        if (existing != null) return replay(existing, normalizedName, normalizedEmail, password, normalizedPetName)
        val hash = withContext(Dispatchers.Default) { BCrypt.withDefaults().hashToString(12, password.toCharArray()) }
        val user = User(UUID.randomUUID(), normalizedName, normalizedEmail, hash, normalizedPetName)
        try {
            database.transaction {
                users.create(this, user, requestId)
                enqueue(
                    BusinessEvent(UUID.randomUUID().toString(), "USER_REGISTERED", user.id.toString(), user.id.toString(), user.petName),
                )
            }
        } catch (error: R2dbcException) {
            if (error.sqlState != "23505") throw error
            val replayed = database.read { users.findByRequest(this, requestId) }
            if (replayed != null) return replay(replayed, normalizedName, normalizedEmail, password, normalizedPetName)
            throw ConflictError("Пользователь с таким email уже существует")
        }
        logger.info("User registered: userId={}", user.id)
        return result(user)
    }

    suspend fun login(email: String, password: String): LoginResult {
        validatePassword(password)
        val user = database.read { users.findByEmail(this, cleanEmail(email)) } ?: throw AuthenticationError()
        if (!verify(password, user.passwordHash)) throw AuthenticationError()
        return result(user)
    }

    suspend fun profile(userId: UUID): User = database.read { users.findById(this, userId) } ?: throw MissingError("Пользователь не найден")

    private suspend fun replay(user: User, name: String, email: String, password: String, petName: String): LoginResult {
        if (user.name != name || user.email != email || user.petName != petName || !verify(password, user.passwordHash)) {
            throw ConflictError("Idempotency-Key уже использован для другого запроса")
        }
        return result(user)
    }

    private suspend fun verify(password: String, hash: String): Boolean = withContext(Dispatchers.Default) {
        BCrypt.verifyer().verify(password.toCharArray(), hash).verified
    }

    private fun result(user: User): LoginResult {
        val now = clock.instant()
        val token = JWT.create().withIssuer(jwt.issuer).withAudience(jwt.audience).withSubject(user.id.toString())
            .withIssuedAt(now).withExpiresAt(now.plus(Duration.ofHours(24))).sign(Algorithm.HMAC256(jwt.secret))
        return LoginResult(user.id, user.name, token)
    }
}
