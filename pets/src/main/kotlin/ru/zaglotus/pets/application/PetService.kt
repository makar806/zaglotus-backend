package ru.zaglotus.pets.application

import org.slf4j.LoggerFactory
import ru.zaglotus.pets.domain.Pet
import ru.zaglotus.platform.*
import java.util.UUID

class PetService(private val storage: PetStorage) {
    private val logger = LoggerFactory.getLogger(javaClass)

    suspend fun get(userId: UUID): Pet = storage.read { get(userId) }
        ?: throw MissingError("Питомец ещё не создан: событие регистрации обрабатывается")

    suspend fun reward(userId: UUID, deadlineId: UUID): Int? = storage.read { reward(userId, deadlineId) }

    suspend fun handle(event: BusinessEvent) {
        if (event.type !in setOf("USER_REGISTERED", "DEADLINE_COMPLETED")) throw ValidationError("Неизвестный тип события")
        val userId = uuid(event.userId)
        storage.transaction {
            if (!recordEvent(uuid(event.id))) return@transaction
            when (event.type) {
                "USER_REGISTERED" -> {
                    val name = event.name?.trim()?.takeIf { it.length in 2..30 } ?: throw ValidationError("Некорректное имя питомца")
                    if (event.subjectId != event.userId) throw ValidationError("Некорректный владелец питомца")
                    create(userId, name)
                }
                "DEADLINE_COMPLETED" -> {
                    val reward = event.reward ?: throw ValidationError("Нет награды")
                    if (reward !in setOf(20, 50, 100)) throw ValidationError("Некорректная награда")
                    val pet = get(userId, lock = true) ?: throw DependencyError("Питомец ещё не создан")
                    if (recordReward(userId, uuid(event.subjectId), reward)) save(pet.feed(reward))
                }
            }
            logger.info("Pet event applied: eventId={}, type={}, userId={}", event.id, event.type, userId)
        }
    }
}
