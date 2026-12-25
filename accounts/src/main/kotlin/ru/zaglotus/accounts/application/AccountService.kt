package ru.zaglotus.accounts.application

import at.favre.lib.crypto.bcrypt.BCrypt
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import ru.zaglotus.accounts.domain.*
import ru.zaglotus.platform.*
import java.time.Clock
import java.time.Duration
import java.util.UUID

data class LoginResult(val userId: UUID, val name: String, val token: String)

class AccountService(private val storage: AccountStorage, private val jwt: JwtConfig, private val clock: Clock = Clock.systemUTC()) {
    private val logger = LoggerFactory.getLogger(javaClass)

    suspend fun register(name: String, email: String, password: String, petName: String, requestId: UUID): LoginResult {
        val normalizedName = cleanName(name)
        val normalizedEmail = cleanEmail(email)
        val normalizedPetName = cleanName(petName, 30)
        validatePassword(password)
        val existing = storage.read { findByRequest(requestId) }
        if (existing != null) return replay(existing, normalizedName, normalizedEmail, password, normalizedPetName)
        val hash = hashPassword(password)
        val user = User(UUID.randomUUID(), normalizedName, normalizedEmail, hash, normalizedPetName)
        try {
            storage.transaction {
                create(user, requestId)
                enqueueRegistration(user)
            }
        } catch (error: AccountConflict) {
            val replayed = storage.read { findByRequest(requestId) }
            if (replayed != null) return replay(replayed, normalizedName, normalizedEmail, password, normalizedPetName)
            throw ConflictError("Пользователь с таким email уже существует")
        }
        logger.info("User registered: userId={}", user.id)
        return result(user)
    }

    suspend fun login(email: String, password: String): LoginResult {
        validatePassword(password)
        val user = storage.read { findByEmail(cleanEmail(email)) } ?: throw AuthenticationError()
        if (!verify(password, user.passwordHash)) throw AuthenticationError()
        return result(user)
    }

    suspend fun profile(userId: UUID): User = storage.read { findById(userId) } ?: throw MissingError("Пользователь не найден")

    suspend fun changePassword(userId: UUID, currentPassword: String, newPassword: String) {
        validatePassword(currentPassword)
        validatePassword(newPassword)
        val user = profile(userId)
        if (!verify(currentPassword, user.passwordHash)) throw ValidationError("Неверный текущий пароль")
        if (newPassword == currentPassword) throw ValidationError("Новый пароль должен отличаться от текущего")
        // Keep BCrypt outside the transaction and prevent concurrent changes from overwriting one another.
        val newHash = hashPassword(newPassword)
        val changed = storage.transaction { replacePasswordHash(userId, user.passwordHash, newHash) }
        if (!changed) throw ConflictError("Пароль уже изменён. Проверьте текущий пароль")
    }

    private suspend fun hashPassword(password: String): String = withContext(Dispatchers.Default) {
        BCrypt.withDefaults().hashToString(12, password.toCharArray())
    }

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
