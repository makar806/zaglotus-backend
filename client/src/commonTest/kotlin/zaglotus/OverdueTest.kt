package zaglotus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.Instant

class OverdueTest {
    private val due = "2026-12-24T10:00:00Z"
    private val task = Deadline("task", "Практика", dueAt = due, difficulty = "HARD", status = "OPEN")

    @Test fun expiredFromExactDueTimeOnlyWhileOpen() {
        assertFalse(task.isOverdue(Instant.parse("2026-12-24T09:59:59.999Z")))
        assertTrue(task.isOverdue(Instant.parse(due)))
        assertFalse(task.copy(status = "COMPLETED").isOverdue(Instant.parse(due)))
    }

    @Test fun poisonCannotTakeMoreThanCurrentBalance() {
        assertEquals(0, task.penalty(0))
        assertEquals(27, task.penalty(27))
        assertEquals(100, task.penalty(300))
        assertEquals(50, task.copy(difficulty = "MEDIUM").penalty(300))
        assertEquals(20, task.copy(difficulty = "EASY").penalty(300))
    }

    @Test fun poisonAtZeroDependsOnCompletionTimeNotRewardDeliveryTime() {
        val zero = Reward("task", "APPLIED", 0)
        val closed = task.copy(status = "COMPLETED", completedAt = due)
        assertTrue(zero.isPoisoned(closed))
        assertFalse(zero.isPoisoned(closed.copy(completedAt = "2026-12-24T09:59:59Z")))
        assertTrue(zero.copy(gainedExperience = -10).isPoisoned(null))
        assertFalse(zero.copy(gainedExperience = 10).isPoisoned(closed))
        assertEquals(5000L, POISON_MS)
    }
}
