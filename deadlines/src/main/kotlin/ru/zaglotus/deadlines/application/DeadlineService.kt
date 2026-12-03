package ru.zaglotus.deadlines.application

import org.slf4j.LoggerFactory
import ru.zaglotus.deadlines.domain.*
import ru.zaglotus.platform.*
import java.time.Clock
import java.time.Instant
import java.util.UUID

class DeadlineService(
    private val database: Database,
    private val pets: PetClient,
    private val repository: DeadlineRepository = DeadlineRepository(),
    private val clock: Clock = Clock.systemUTC(),
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    suspend fun create(userId: UUID, id: UUID, title: String, description: String?, dueAt: Instant, difficulty: Difficulty): Deadline {
        val deadline = validatedDeadline(id, userId, title, description, dueAt, difficulty, clock.instant())
        return database.transaction {
            if (repository.create(this, deadline)) return@transaction deadline
            val existing = repository.find(this, userId, id) ?: throw ConflictError("Idempotency-Key уже использован")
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

    suspend fun get(userId: UUID, id: UUID): Deadline = database.read { repository.find(this, userId, id) }
        ?: throw MissingError("Дедлайн не найден")

    suspend fun list(userId: UUID, status: DeadlineStatus?): List<Deadline> = database.read { repository.list(this, userId, status) }

    suspend fun update(userId: UUID, id: UUID, title: String, description: String?, dueAt: Instant, difficulty: Difficulty): Deadline =
        database.transaction {
            val current = repository.find(this, userId, id, lock = true) ?: throw MissingError("Дедлайн не найден")
            val edited = current.edit(title, description, dueAt, difficulty, clock.instant())
            repository.edit(this, edited)
            edited
        }

    suspend fun delete(userId: UUID, id: UUID) {
        database.transaction {
            if (!repository.delete(this, userId, id)) throw MissingError("Открытый дедлайн не найден")
        }
    }

    suspend fun complete(userId: UUID, id: UUID, requestId: UUID): Deadline = database.transaction {
        val current = repository.find(this, userId, id, lock = true) ?: throw MissingError("Дедлайн не найден")
        val completed = current.complete(requestId, clock.instant())
        if (current.status == DeadlineStatus.COMPLETED) return@transaction completed
        pets.requirePet(userId)
        repository.complete(this, completed)
        enqueue(
            BusinessEvent(
                UUID.randomUUID().toString(),
                "DEADLINE_COMPLETED",
                userId.toString(),
                id.toString(),
                reward = current.difficulty.reward,
            ),
        )
        logger.info("Deadline completed, reward queued: deadlineId={}, userId={}", id, userId)
        completed
    }
}
