package ru.zaglotus.application.persistence

import io.r2dbc.spi.Row
import ru.zaglotus.application.transaction.R2dbcConnectionContext
import ru.zaglotus.domain.exception.ConflictException
import ru.zaglotus.domain.model.Pet
import java.util.UUID

class R2dbcPetRepository(private val connections: R2dbcConnectionContext) {
    fun create(pet: Pet) {
        connections.change("INSERT INTO pets(user_id, name, experience, meals, version) VALUES ($1, $2, $3, $4, $5)") {
            bind(0, pet.userId)
            bind(1, pet.name)
            bind(2, pet.experience)
            bind(3, pet.meals)
            bind(4, pet.version)
        }
    }

    fun findByUserId(userId: UUID): Pet? = find(userId, false)

    fun findByUserIdForUpdate(userId: UUID): Pet? = find(userId, true)

    fun update(pet: Pet) {
        val changed = connections.change(
            "UPDATE pets SET name = $1, experience = $2, meals = $3, version = $4 WHERE user_id = $5 AND version = $6"
        ) {
            bind(0, pet.name)
            bind(1, pet.experience)
            bind(2, pet.meals)
            bind(3, pet.version)
            bind(4, pet.userId)
            bind(5, pet.version - 1)
        }
        if (changed == 0L) throw ConflictException("Питомец уже был изменён другим запросом")
    }

    private fun find(userId: UUID, forUpdate: Boolean): Pet? {
        val lock = if (forUpdate) " FOR UPDATE" else ""
        return connections.query(
            "SELECT user_id, name, experience, meals, version FROM pets WHERE user_id = $1$lock",
            { bind(0, userId) },
            { it.toPet() }
        ).firstOrNull()
    }

    private fun Row.toPet() = Pet(
        userId = requireNotNull(get("user_id", UUID::class.java)),
        name = requireNotNull(get("name", String::class.java)),
        experience = requireNotNull(get("experience", Integer::class.java)).toInt(),
        meals = requireNotNull(get("meals", Integer::class.java)).toInt(),
        version = requireNotNull(get("version", java.lang.Long::class.java)).toLong()
    )
}
