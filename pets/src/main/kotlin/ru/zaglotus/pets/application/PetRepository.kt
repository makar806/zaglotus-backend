package ru.zaglotus.pets.application

import ru.zaglotus.pets.domain.Pet
import ru.zaglotus.platform.*
import java.util.UUID

class PetRepository {
    suspend fun get(session: SqlSession, userId: UUID, lock: Boolean = false): Pet? {
        val suffix = if (lock) " FOR UPDATE" else ""
        return session.query("SELECT * FROM pets WHERE user_id = $1$suffix", userId) {
            Pet(it.uuid("user_id"), it.string("name"), it.int("experience"), it.int("meals"))
        }.firstOrNull()
    }

    suspend fun save(session: SqlSession, pet: Pet) {
        session.update("UPDATE pets SET experience = $1, meals = $2 WHERE user_id = $3", pet.experience, pet.meals, pet.userId)
    }
}
