package ru.zaglotus.pets.application

import org.slf4j.LoggerFactory
import ru.zaglotus.pets.domain.Pet
import ru.zaglotus.platform.*
import java.util.UUID

class PetService(private val database: Database, private val pets: PetRepository = PetRepository()) {
    private val logger = LoggerFactory.getLogger(javaClass)

    suspend fun get(userId: UUID): Pet = database.read { pets.get(this, userId) }
        ?: throw MissingError("Питомец ещё не создан: событие регистрации обрабатывается")

    suspend fun reward(userId: UUID, deadlineId: UUID): Int? = database.read {
        query("SELECT gained_experience FROM rewards WHERE user_id = $1 AND deadline_id = $2", userId, deadlineId) {
            it.int("gained_experience")
        }.firstOrNull()
    }

    suspend fun handle(event: BusinessEvent) {
        if (event.type !in setOf("USER_REGISTERED", "DEADLINE_COMPLETED")) throw ValidationError("Неизвестный тип события")
        val userId = uuid(event.userId)
        database.transaction {
            val first = update("INSERT INTO processed_events(event_id) VALUES ($1) ON CONFLICT DO NOTHING", uuid(event.id))
            if (first == 0L) return@transaction
            when (event.type) {
                "USER_REGISTERED" -> {
                    val name = event.name?.trim()?.takeIf { it.length in 2..30 } ?: throw ValidationError("Некорректное имя питомца")
                    if (event.subjectId != event.userId) throw ValidationError("Некорректный владелец питомца")
                    update("INSERT INTO pets(user_id, name) VALUES ($1, $2) ON CONFLICT DO NOTHING", userId, name)
                }
                "DEADLINE_COMPLETED" -> {
                    val reward = event.reward ?: throw ValidationError("Нет награды")
                    if (reward !in setOf(20, 50, 100)) throw ValidationError("Некорректная награда")
                    val pet = pets.get(this, userId, lock = true) ?: throw DependencyError("Питомец ещё не создан")
                    val firstReward = update(
                        "INSERT INTO rewards(deadline_id, user_id, gained_experience) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING",
                        uuid(event.subjectId),
                        userId,
                        reward,
                    )
                    if (firstReward > 0) pets.save(this, pet.feed(reward))
                }
            }
            logger.info("Pet event applied: eventId={}, type={}, userId={}", event.id, event.type, userId)
        }
    }
}
