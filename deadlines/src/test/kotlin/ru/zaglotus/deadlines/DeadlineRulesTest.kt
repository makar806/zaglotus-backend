package ru.zaglotus.deadlines

import ru.zaglotus.deadlines.domain.*
import ru.zaglotus.platform.ConflictError
import ru.zaglotus.platform.ValidationError
import java.time.Instant
import java.util.UUID
import kotlin.test.*

class DeadlineRulesTest {
    private val now = Instant.parse("2026-12-03T10:00:00Z")

    @Test
    fun `deadline validates and normalizes fields`() {
        val deadline = create("  Сдать работу  ", "   ")
        assertEquals("Сдать работу", deadline.title)
        assertNull(deadline.description)
        assertEquals(DeadlineStatus.OPEN, deadline.status)
    }

    @Test
    fun `invalid title description and date are rejected`() {
        assertFailsWith<ValidationError> { create("A") }
        assertFailsWith<ValidationError> { create(description = "a".repeat(1001)) }
        assertFailsWith<ValidationError> {
            validatedDeadline(UUID.randomUUID(), UUID.randomUUID(), "Сдать работу", null, now, Difficulty.EASY, now)
        }
    }

    @Test
    fun `completed deadline allows only replay of same operation`() {
        val key = UUID.randomUUID()
        val completed = create().complete(key, now)
        assertEquals(completed, completed.complete(key, now.plusSeconds(5)))
        assertFailsWith<ConflictError> { completed.complete(UUID.randomUUID(), now) }
        assertFailsWith<ConflictError> { completed.edit("Другое название", null, now.plusSeconds(50), Difficulty.EASY, now) }
    }

    @Test
    fun `overdue status depends on the original due time and cannot be undone by editing`() {
        val key = UUID.randomUUID()
        for (difficulty in Difficulty.entries) {
            val deadline = create().copy(difficulty = difficulty)
            val due = deadline.dueAt
            val onTime = deadline.complete(key, due.minusNanos(1))
            assertEquals(difficulty.reward, onTime.complete(key, due.plusSeconds(5)).completionReward)
            assertEquals(-difficulty.reward, deadline.complete(key, due).completionReward)
            assertEquals(-difficulty.reward, deadline.complete(key, due.plusSeconds(5)).completionReward)
            assertFailsWith<ConflictError> {
                deadline.edit("Перенос", null, due.plusSeconds(3600), Difficulty.EASY, due)
            }
        }
    }

    @Test
    fun `difficulty defines reward and invalid enums are rejected`() {
        assertEquals(listOf(20, 50, 100), Difficulty.entries.map { it.reward })
        assertEquals(Difficulty.HARD, difficulty("hard"))
        assertFailsWith<ValidationError> { difficulty("IMPOSSIBLE") }
        assertFailsWith<ValidationError> { status("INVALID") }
    }

    private fun create(title: String = "Сдать работу", description: String? = null): Deadline =
        validatedDeadline(UUID.randomUUID(), UUID.randomUUID(), title, description, now.plusSeconds(3600), Difficulty.HARD, now)
}
