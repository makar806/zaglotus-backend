package ru.zaglotus.deadlines.domain

import ru.zaglotus.platform.ConflictError
import ru.zaglotus.platform.ValidationError
import java.time.Instant
import java.util.UUID

enum class Difficulty(val reward: Int) { EASY(20), MEDIUM(50), HARD(100) }
enum class DeadlineStatus { OPEN, COMPLETED }

data class Deadline(
    val id: UUID,
    val userId: UUID,
    val title: String,
    val description: String?,
    val dueAt: Instant,
    val difficulty: Difficulty,
    val status: DeadlineStatus,
    val createdAt: Instant,
    val completedAt: Instant? = null,
    val completionKey: UUID? = null,
) {
    // Use the time recorded at completion, never the later Kafka delivery time.
    val completionReward: Int
        get() = if (requireNotNull(completedAt) >= dueAt) -difficulty.reward else difficulty.reward

    fun requireNotOverdue(now: Instant) {
        if (now >= dueAt) throw ConflictError("Просроченный дедлайн нельзя изменить или удалить")
    }

    fun edit(title: String, description: String?, dueAt: Instant, difficulty: Difficulty, now: Instant): Deadline {
        if (status != DeadlineStatus.OPEN) throw ConflictError("Закрытый дедлайн нельзя изменить")
        requireNotOverdue(now)
        return validatedDeadline(id, userId, title, description, dueAt, difficulty, now).copy(createdAt = createdAt)
    }

    fun complete(key: UUID, now: Instant): Deadline {
        if (status == DeadlineStatus.COMPLETED) {
            if (completionKey == key) return this
            throw ConflictError("Дедлайн уже закрыт")
        }
        return copy(status = DeadlineStatus.COMPLETED, completedAt = now, completionKey = key)
    }
}

fun validatedDeadline(
    id: UUID,
    userId: UUID,
    title: String,
    description: String?,
    dueAt: Instant,
    difficulty: Difficulty,
    now: Instant,
): Deadline {
    val cleanTitle = title.trim()
    val cleanDescription = description?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanTitle.length !in 2..120) throw ValidationError("Название должно содержать от 2 до 120 символов")
    if (cleanDescription != null && cleanDescription.length > 1000) throw ValidationError("Описание слишком длинное")
    if (!dueAt.isAfter(now)) throw ValidationError("Дедлайн должен быть в будущем")
    return Deadline(id, userId, cleanTitle, cleanDescription, dueAt, difficulty, DeadlineStatus.OPEN, now)
}

fun difficulty(value: String): Difficulty = try {
    Difficulty.valueOf(value.uppercase())
} catch (_: IllegalArgumentException) {
    throw ValidationError("Сложность должна быть EASY, MEDIUM или HARD")
}

fun status(value: String): DeadlineStatus = try {
    DeadlineStatus.valueOf(value.uppercase())
} catch (_: IllegalArgumentException) {
    throw ValidationError("Статус должен быть OPEN или COMPLETED")
}
