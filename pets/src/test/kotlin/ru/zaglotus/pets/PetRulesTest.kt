package ru.zaglotus.pets

import ru.zaglotus.pets.domain.Pet
import ru.zaglotus.platform.ValidationError
import java.util.UUID
import kotlin.test.*

class PetRulesTest {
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
    fun `invalid reward is rejected`() {
        listOf(-1, 0, 21, 1000).forEach { reward ->
            assertFailsWith<ValidationError> { Pet(UUID.randomUUID(), "Жора").feed(reward) }
        }
    }
}
