package ru.zaglotus.pets.application

import org.slf4j.LoggerFactory
import ru.zaglotus.pets.domain.*
import ru.zaglotus.platform.*
import java.util.UUID

class PetService(private val storage: PetStorage) {
    private val logger = LoggerFactory.getLogger(javaClass)

    suspend fun leaderboard(): List<SeasonRank> = storage.read { leaderboard() }

    suspend fun season(userId: UUID): SeasonState = storage.read { season(userId) }

    suspend fun acknowledgeSeason(userId: UUID, id: UUID) = storage.transaction {
        if (!acknowledgeSeason(userId, id)) throw MissingError("Завершённый сезон не найден")
    }

    suspend fun endSeason(userId: UUID, key: UUID) = storage.transaction {
        get(userId, lock = true) ?: throw MissingError("Питомец не найден")
        endSeason(userId, key)
    }

    suspend fun get(userId: UUID): Pet = storage.read { get(userId) }
        ?: throw MissingError("Питомец ещё не создан: событие регистрации обрабатывается")

    suspend fun reward(userId: UUID, deadlineId: UUID): Int? = storage.read { reward(userId, deadlineId) }

    suspend fun resetDaily(userId: UUID) = storage.transaction {
        get(userId, lock = true) ?: throw MissingError("Питомец не найден")
        renewDailyAllowance(userId)
    }

    suspend fun resetLevel(userId: UUID) = storage.transaction {
        val pet = get(userId, lock = true) ?: throw MissingError("Питомец не найден")
        save(pet.copy(experience = 0))
        clearSeasonXp(userId)
    }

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
                    Pet.validateReward(reward)
                    val pet = get(userId, lock = true) ?: throw DependencyError("Питомец ещё не создан")
                    val fed = pet.feed(reward)
                    val gained = fed.experience - pet.experience
                    if (recordReward(userId, uuid(event.subjectId), gained)) save(fed)
                }
            }
            logger.info("Pet event applied: eventId={}, type={}, userId={}", event.id, event.type, userId)
        }
    }
}
