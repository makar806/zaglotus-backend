package ru.zaglotus.application.service

import ru.zaglotus.domain.exception.NotFoundException
import ru.zaglotus.domain.model.Pet
import ru.zaglotus.application.persistence.R2dbcPetRepository
import java.util.UUID

class PetService(private val pets: R2dbcPetRepository) {
    fun get(userId: UUID): Pet =
        pets.findByUserId(userId) ?: throw NotFoundException("Питомец не найден")
}
