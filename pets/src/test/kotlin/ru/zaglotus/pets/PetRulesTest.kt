package ru.zaglotus.pets

import ru.zaglotus.pets.domain.Pet
import ru.zaglotus.platform.ValidationError
import java.util.UUID
import kotlin.test.*

class PetRulesTest {
    @Test
    fun `every next level requires another hundred XP and preserves overflow`() {
        val pet = Pet(UUID.randomUUID(), "Жора")
        var threshold = 0L
        var level = 1
        while (threshold + level * 100L <= Int.MAX_VALUE) {
            threshold += level * 100L
            assertEquals(level, pet.copy(experience = threshold.toInt() - 1).level)
            level++
            assertEquals(level, pet.copy(experience = threshold.toInt()).level)
        }
        assertEquals(level, pet.copy(experience = Int.MAX_VALUE).level)
        val fed = pet.copy(experience = 280).feed(50)
        assertEquals(330, fed.experience)
        assertEquals(3, fed.level)
    }

    @Test
    fun `feeding increases experience meals and level without changing original pet`() {
        val pet = Pet(UUID.randomUUID(), "Жора")
        val fed = pet.feed(100)
        assertEquals(100, fed.experience)
        assertEquals(1, fed.meals)
        assertEquals(2, fed.level)
        assertEquals(0, pet.experience)
    }

    @Test
    fun `daily limit clips the last reward and still counts meals`() {
        val hungry = Pet(UUID.randomUUID(), "Жора", experience = 490, meals = 12, dailyXp = 190)
        val fed = hungry.feed(100)
        assertEquals(500, fed.experience)
        assertEquals(200, fed.dailyXp)
        assertEquals(13, fed.meals)
        assertEquals(fed.copy(meals = 14), fed.feed(50))
        assertFailsWith<ValidationError> { fed.feed(300) }
        val tomorrow = fed.copy(dailyXp = 0).feed(100)
        assertEquals(600, tomorrow.experience)
        assertEquals(100, tomorrow.dailyXp)
        assertEquals(4, tomorrow.level)
    }

    @Test
    fun `daily cap is independent of task order and number of completions`() {
        for (reward in listOf(20, 50, 100)) {
            var pet = Pet(UUID.randomUUID(), "Жора", experience = 350)
            repeat(1000) { pet = pet.feed(reward) }
            assertEquals(200, pet.dailyXp)
            assertEquals(550, pet.experience)
            assertEquals(1000, pet.meals)
        }
    }

    @Test
    fun `overdue penalties can lower a level without changing the positive daily sum`() {
        val full = Pet(UUID.randomUUID(), "Жора", experience = 310, meals = 5, dailyXp = 200)
        val penalized = full.feed(-100)
        assertEquals(2, penalized.level)
        assertEquals(210, penalized.experience)
        assertEquals(200, penalized.dailyXp)
        assertEquals(6, penalized.meals)
        assertEquals(210, penalized.feed(100).experience)
        val low = full.copy(experience = 15, dailyXp = 15)
        assertEquals(low.copy(experience = 0, meals = 6), low.feed(-50))
        assertEquals(0, low.feed(-20).feed(-20).experience)
    }

    @Test
    fun `invalid reward is rejected`() {
        listOf(-101, -21, -1, 0, 21, 1000).forEach { reward ->
            assertFailsWith<ValidationError> { Pet(UUID.randomUUID(), "Жора").feed(reward) }
        }
    }
}
