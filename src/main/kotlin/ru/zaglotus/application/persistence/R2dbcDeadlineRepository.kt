package ru.zaglotus.application.persistence

import io.r2dbc.spi.Row
import ru.zaglotus.application.transaction.R2dbcConnectionContext
import ru.zaglotus.domain.exception.ConflictException
import ru.zaglotus.domain.model.Deadline
import ru.zaglotus.domain.model.DeadlineStatus
import ru.zaglotus.domain.model.Difficulty
import java.util.UUID

class R2dbcDeadlineRepository(private val connections: R2dbcConnectionContext) {
    fun create(deadline: Deadline): Deadline {
        connections.change(
            "INSERT INTO deadlines(id, user_id, title, description, due_at, difficulty, status, created_at, completed_at) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)"
        ) {
            bind(0, deadline.id)
            bind(1, deadline.userId)
            bind(2, deadline.title)
            if (deadline.description == null) bindNull(3, String::class.java) else bind(3, deadline.description)
            bind(4, deadline.dueAt.asDatabaseTime())
            bind(5, deadline.difficulty.name)
            bind(6, deadline.status.name)
            bind(7, deadline.createdAt.asDatabaseTime())
            if (deadline.completedAt == null) bindNull(8, java.time.OffsetDateTime::class.java)
            else bind(8, deadline.completedAt.asDatabaseTime())
        }
        return deadline
    }

    fun findById(userId: UUID, deadlineId: UUID): Deadline? = find(userId, deadlineId, false)

    fun findByIdForUpdate(userId: UUID, deadlineId: UUID): Deadline? = find(userId, deadlineId, true)

    fun findAll(userId: UUID, status: DeadlineStatus?): List<Deadline> {
        val filter = if (status == null) "" else " AND status = $2"
        return connections.query(
            "SELECT * FROM deadlines WHERE user_id = $1$filter ORDER BY due_at, created_at",
            {
                bind(0, userId)
                if (status != null) bind(1, status.name)
            },
            { it.toDeadline() }
        )
    }

    fun update(deadline: Deadline) {
        if (deadline.status == DeadlineStatus.COMPLETED) complete(deadline) else updateOpen(deadline)
    }

    fun deleteOpen(userId: UUID, deadlineId: UUID): Boolean = connections.change(
        "DELETE FROM deadlines WHERE id = $1 AND user_id = $2 AND status = 'OPEN'"
    ) {
        bind(0, deadlineId)
        bind(1, userId)
    } == 1L

    private fun updateOpen(deadline: Deadline) {
        val changed = connections.change(
            "UPDATE deadlines SET title = $1, description = $2, due_at = $3, difficulty = $4 WHERE id = $5 AND user_id = $6 AND status = 'OPEN'"
        ) {
            bind(0, deadline.title)
            if (deadline.description == null) bindNull(1, String::class.java) else bind(1, deadline.description)
            bind(2, deadline.dueAt.asDatabaseTime())
            bind(3, deadline.difficulty.name)
            bind(4, deadline.id)
            bind(5, deadline.userId)
        }
        if (changed == 0L) throw ConflictException("Дедлайн уже был закрыт или удалён")
    }

    private fun complete(deadline: Deadline) {
        val changed = connections.change(
            "UPDATE deadlines SET status = 'COMPLETED', completed_at = $1 WHERE id = $2 AND user_id = $3 AND status = 'OPEN'"
        ) {
            bind(0, requireNotNull(deadline.completedAt).asDatabaseTime())
            bind(1, deadline.id)
            bind(2, deadline.userId)
        }
        if (changed == 0L) throw ConflictException("Дедлайн уже закрыт")
    }

    private fun find(userId: UUID, deadlineId: UUID, forUpdate: Boolean): Deadline? {
        val lock = if (forUpdate) " FOR UPDATE" else ""
        return connections.query(
            "SELECT * FROM deadlines WHERE id = $1 AND user_id = $2$lock",
            {
                bind(0, deadlineId)
                bind(1, userId)
            },
            { it.toDeadline() }
        ).firstOrNull()
    }

    private fun Row.toDeadline() = Deadline(
        id = requireNotNull(get("id", UUID::class.java)),
        userId = requireNotNull(get("user_id", UUID::class.java)),
        title = requireNotNull(get("title", String::class.java)),
        description = get("description", String::class.java),
        dueAt = instant("due_at"),
        difficulty = Difficulty.valueOf(requireNotNull(get("difficulty", String::class.java))),
        status = DeadlineStatus.valueOf(requireNotNull(get("status", String::class.java))),
        createdAt = instant("created_at"),
        completedAt = optionalInstant("completed_at")
    )
}
