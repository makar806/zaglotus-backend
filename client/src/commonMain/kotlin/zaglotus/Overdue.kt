package zaglotus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

internal const val POISON_MS = 200 * 25L

internal fun rewardFor(difficulty: String): Int = when (difficulty) {
    "EASY" -> 20
    "MEDIUM" -> 50
    "HARD" -> 100
    else -> 0
}

internal fun Deadline.dueInstant() = runCatching { Instant.parse(dueAt) }.getOrNull()

internal fun Deadline.isOverdue(now: Instant = Clock.System.now()): Boolean =
    status == "OPEN" && dueInstant()?.let { it <= now } == true

// Server timestamps distinguish poison at zero XP from a regular meal after the daily cap.
// Checking the current clock would falsely poison an on-time task if Kafka was delayed.
internal fun Deadline.completedLate(): Boolean {
    val finished = completedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return false
    return dueInstant()?.let { it <= finished } == true
}

internal fun Reward.isPoisoned(deadline: Deadline?): Boolean =
    gainedExperience < 0 || (gainedExperience == 0 && deadline?.completedLate() == true)

internal fun Deadline.penalty(experience: Int) = minOf(rewardFor(difficulty), experience.coerceAtLeast(0))

internal fun Deadline.poisonLabel(experience: Int): String {
    val loss = penalty(experience)
    return tr("Отравление", "Poison") + if (loss > 0) " · −$loss XP" else " · 0 XP"
}

internal fun overdueLocked() = tr(
    "Просроченный дедлайн нельзя изменить или удалить.",
    "You can’t edit or delete an overdue deadline.",
)

// Dialogs and edit forms can stay open across the due time.
@Composable
internal fun overdueNow(deadline: Deadline): Boolean =
    produceState(deadline.isOverdue(), deadline) {
        val due = deadline.dueInstant() ?: return@produceState
        if (deadline.status != "OPEN") return@produceState
        while (true) {
            val now = Clock.System.now()
            value = due <= now
            if (value) break
            delay((due - now).inWholeMilliseconds.coerceIn(1L, 60_000L))
        }
    }.value
