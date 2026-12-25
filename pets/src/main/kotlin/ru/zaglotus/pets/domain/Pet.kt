package ru.zaglotus.pets.domain

import ru.zaglotus.platform.ValidationError
import java.util.UUID
import kotlin.math.sqrt

data class Pet(
    val userId: UUID,
    val name: String,
    val experience: Int = 0,
    val meals: Int = 0,
    val dailyXp: Int = 0,
) {
    companion object {
        const val DAILY_LIMIT = 200
        fun validateReward(reward: Int) {
            if (reward !in setOf(-100, -50, -20, 20, 50, 100)) throw ValidationError("Некорректная награда")
        }
    }

    // Level L starts at 100 * (1 + ... + L - 1) = 50 * L * (L - 1) lifetime XP.
    val level: Int get() = ((1 + sqrt(1 + 8.0 * experience / 100)) / 2).toInt()

    fun feed(reward: Int): Pet {
        validateReward(reward)
        val gained = reward.coerceIn(-experience, (DAILY_LIMIT - dailyXp).coerceAtLeast(0))
        return copy(
            experience = Math.addExact(experience, gained),
            meals = Math.addExact(meals, 1),
            dailyXp = dailyXp + gained.coerceAtLeast(0),
        )
    }
}
