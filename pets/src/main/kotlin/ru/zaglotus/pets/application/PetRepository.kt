package ru.zaglotus.pets.application

import ru.zaglotus.pets.domain.Pet
import java.util.UUID

interface PetRepository {
    suspend fun get(userId: UUID, lock: Boolean = false): Pet?
    suspend fun save(pet: Pet)
    suspend fun reward(userId: UUID, deadlineId: UUID): Int?
    suspend fun recordEvent(eventId: UUID): Boolean
    suspend fun create(userId: UUID, name: String)
    suspend fun recordReward(userId: UUID, deadlineId: UUID, reward: Int): Boolean
}

interface PetStorage {
    suspend fun <T> read(block: suspend PetRepository.() -> T): T
    suspend fun <T> transaction(block: suspend PetRepository.() -> T): T
}
