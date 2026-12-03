package ru.zaglotus.pets.application

import ru.zaglotus.pets.domain.Pet
import ru.zaglotus.platform.*
import java.util.UUID

class R2dbcPetStorage(private val database: Database) : PetStorage {
    override suspend fun <T> read(block: suspend PetRepository.() -> T): T = database.read { block(R2dbcPetRepository(this)) }

    override suspend fun <T> transaction(block: suspend PetRepository.() -> T): T = database.transaction { block(R2dbcPetRepository(this)) }
}

private class R2dbcPetRepository(private val session: SqlSession) : PetRepository {
    override suspend fun get(userId: UUID, lock: Boolean): Pet? {
        val suffix = if (lock) " FOR UPDATE" else ""
        return session.query("SELECT * FROM pets WHERE user_id = $1$suffix", userId) {
            Pet(it.uuid("user_id"), it.string("name"), it.int("experience"), it.int("meals"))
        }.firstOrNull()
    }

    override suspend fun save(pet: Pet) {
        session.update("UPDATE pets SET experience = $1, meals = $2 WHERE user_id = $3", pet.experience, pet.meals, pet.userId)
    }

    override suspend fun reward(userId: UUID, deadlineId: UUID): Int? =
        session.query("SELECT gained_experience FROM rewards WHERE user_id = $1 AND deadline_id = $2", userId, deadlineId) {
            it.int("gained_experience")
        }.firstOrNull()

    override suspend fun recordEvent(eventId: UUID): Boolean =
        session.update("INSERT INTO processed_events(event_id) VALUES ($1) ON CONFLICT DO NOTHING", eventId) > 0

    override suspend fun create(userId: UUID, name: String) {
        session.update("INSERT INTO pets(user_id, name) VALUES ($1, $2) ON CONFLICT DO NOTHING", userId, name)
    }

    override suspend fun recordReward(userId: UUID, deadlineId: UUID, reward: Int): Boolean = session.update(
        "INSERT INTO rewards(deadline_id, user_id, gained_experience) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING",
        deadlineId,
        userId,
        reward,
    ) > 0
}
