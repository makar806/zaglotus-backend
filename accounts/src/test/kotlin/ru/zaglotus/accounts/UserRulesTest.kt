package ru.zaglotus.accounts

import ru.zaglotus.accounts.domain.*
import ru.zaglotus.platform.ValidationError
import kotlin.test.*

class UserRulesTest {
    @Test
    fun `names and email are normalized`() {
        assertEquals("Иван", cleanName(" Иван "))
        assertEquals("ivan@example.com", cleanEmail(" IVAN@Example.com "))
    }

    @Test
    fun `invalid email and name are rejected`() {
        assertFailsWith<ValidationError> { cleanEmail("no-at-sign") }
        assertFailsWith<ValidationError> { cleanName("A") }
        assertFailsWith<ValidationError> { cleanName("a".repeat(31), 30) }
    }

    @Test
    fun `bcrypt limit is measured in bytes`() {
        validatePassword("password123")
        assertFailsWith<ValidationError> { validatePassword("short") }
        assertFailsWith<ValidationError> { validatePassword("я".repeat(37)) }
    }
}
