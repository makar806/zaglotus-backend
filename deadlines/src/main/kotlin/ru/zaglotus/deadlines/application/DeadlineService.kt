package ru.zaglotus.deadlines.application

import org.slf4j.LoggerFactory
import ru.zaglotus.deadlines.domain.*
import ru.zaglotus.platform.*
import java.time.Clock
import java.time.Instant
import java.util.UUID

class DeadlineService(private val storage: DeadlineStorage, private val pets: PetClient, private val clock: Clock = Clock.systemUTC()) {
    private val logger = LoggerFactory.getLogger(javaClass)

    suspend fun create(userId: UUID, id: UUID, title: String, description: String?, dueAt: Instant, difficulty: Difficulty): Deadline {
        val deadline = validatedDeadline(id, userId, title, description, dueAt, difficulty, clock.instant())
        return storage.transaction {
            if (create(deadline)) return@transaction deadline
            val existing = find(userId, id) ?: throw ConflictError("Idempotency-Key уже использован")
            if (existing.title != deadline.title ||
                existing.description != deadline.description ||
                existing.dueAt != deadline.dueAt ||
                existing.difficulty != deadline.difficulty
            ) {
                throw ConflictError("Idempotency-Key уже использован для другого дедлайна")
            }
            existing
        }
    }

    suspend fun get(userId: UUID, id: UUID): Deadline = storage.read { find(userId, id) }
        ?: throw MissingError("Дедлайн не найден")

    suspend fun list(userId: UUID, status: DeadlineStatus?): List<Deadline> = storage.read { list(userId, status) }

    suspend fun update(userId: UUID, id: UUID, title: String, description: String?, dueAt: Instant, difficulty: Difficulty): Deadline =
        storage.transaction {
            val current = find(userId, id, lock = true) ?: throw MissingError("Дедлайн не найден")
            val edited = current.edit(title, description, dueAt, difficulty, clock.instant())
            edit(edited)
            edited
        }

    suspend fun delete(userId: UUID, id: UUID) {
        storage.transaction {
            val current = find(userId, id, lock = true) ?: throw MissingError("Открытый дедлайн не найден")
            if (current.status != DeadlineStatus.OPEN) throw MissingError("Открытый дедлайн не найден")
            current.requireNotOverdue(clock.instant())
            if (!delete(userId, id)) throw MissingError("Открытый дедлайн не найден")
        }
    }

    suspend fun complete(userId: UUID, id: UUID, requestId: UUID): Deadline = storage.transaction {
        val current = find(userId, id, lock = true) ?: throw MissingError("Дедлайн не найден")
        val completed = current.complete(requestId, clock.instant())
        if (current.status == DeadlineStatus.COMPLETED) return@transaction completed
        pets.requireAppetite(userId, lockFeeding(userId))
        complete(completed)
        enqueueCompletion(completed)
        logger.info("Deadline completed, reward queued: deadlineId={}, userId={}", id, userId)
        completed
    }
}
