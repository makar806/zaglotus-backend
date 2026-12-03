package ru.zaglotus.pets.domain

import ru.zaglotus.platform.ValidationError
import java.util.UUID

data class Pet(val userId: UUID, val name: String, val experience: Int = 0, val meals: Int = 0) {
    val level: Int get() = experience / 100 + 1

    fun feed(reward: Int): Pet {
        if (reward !in setOf(20, 50, 100)) throw ValidationError("Некорректная награда")
        return copy(experience = Math.addExact(experience, reward), meals = Math.addExact(meals, 1))
    }
}
