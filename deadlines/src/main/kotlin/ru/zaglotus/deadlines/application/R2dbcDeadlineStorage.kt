package ru.zaglotus.deadlines.application

import io.r2dbc.spi.Row
import ru.zaglotus.deadlines.domain.*
import ru.zaglotus.platform.*
import java.util.UUID

class R2dbcDeadlineStorage(private val database: Database) : DeadlineStorage {
    override suspend fun <T> read(block: suspend DeadlineRepository.() -> T): T = database.read { block(R2dbcDeadlineRepository(this)) }

    override suspend fun <T> transaction(block: suspend DeadlineRepository.() -> T): T =
        database.transaction { block(R2dbcDeadlineRepository(this)) }
}

private class R2dbcDeadlineRepository(private val session: SqlSession) : DeadlineRepository {
    override suspend fun lockFeeding(userId: UUID): UUID? {
        // Serialize requests from different devices until the last meal has been applied.
        session.query("SELECT pg_advisory_xact_lock($1)", userId.mostSignificantBits) { Unit }
        return session.query(
            "SELECT id FROM deadlines WHERE user_id = $1 AND status = 'COMPLETED' ORDER BY completed_at DESC, id LIMIT 1",
            userId,
        ) { it.uuid("id") }.firstOrNull()
    }

    override suspend fun find(userId: UUID, id: UUID, lock: Boolean): Deadline? {
        val suffix = if (lock) " FOR UPDATE" else ""
        return session.query("SELECT * FROM deadlines WHERE id = $1 AND user_id = $2$suffix", id, userId) { it.toDeadline() }
            .firstOrNull()
    }

    override suspend fun create(deadline: Deadline): Boolean = session.update(
        """INSERT INTO deadlines(id, user_id, title, description, due_at, difficulty, status, created_at)
            VALUES ($1, $2, $3, $4, $5, $6, 'OPEN', $7) ON CONFLICT DO NOTHING""",
        deadline.id,
        deadline.userId,
        deadline.title,
        deadline.description,
        deadline.dueAt,
        deadline.difficulty.name,
        deadline.createdAt,
    ) == 1L

    override suspend fun list(userId: UUID, status: DeadlineStatus?): List<Deadline> {
        val filter = if (status == null) "" else " AND status = $2"
        val parameters: Array<Any> = if (status == null) arrayOf(userId) else arrayOf(userId, status.name)
        return session.query("SELECT * FROM deadlines WHERE user_id = $1$filter ORDER BY due_at, id", *parameters) { it.toDeadline() }
    }

    override suspend fun edit(deadline: Deadline) {
        val changed = session.update(
            """UPDATE deadlines SET title = $1, description = $2, due_at = $3, difficulty = $4
                WHERE id = $5 AND user_id = $6 AND status = 'OPEN'""",
            deadline.title,
            deadline.description,
            deadline.dueAt,
            deadline.difficulty.name,
            deadline.id,
            deadline.userId,
        )
        if (changed == 0L) throw ConflictError("Дедлайн уже закрыт или удалён")
    }

    override suspend fun complete(deadline: Deadline) {
        session.update(
            "UPDATE deadlines SET status = 'COMPLETED', completed_at = $1, completion_key = $2 WHERE id = $3 AND user_id = $4",
            requireNotNull(deadline.completedAt),
            requireNotNull(deadline.completionKey),
            deadline.id,
            deadline.userId,
        )
    }

    override suspend fun delete(userId: UUID, id: UUID): Boolean =
        session.update("DELETE FROM deadlines WHERE id = $1 AND user_id = $2 AND status = 'OPEN'", id, userId) == 1L

    override suspend fun enqueueCompletion(deadline: Deadline) {
        session.enqueue(
            BusinessEvent(
                UUID.randomUUID().toString(),
                "DEADLINE_COMPLETED",
                deadline.userId.toString(),
                deadline.id.toString(),
                reward = deadline.completionReward,
            ),
        )
    }

    private fun Row.toDeadline() = Deadline(
        uuid("id"), uuid("user_id"), string("title"), get("description", String::class.java), instant("due_at"),
        Difficulty.valueOf(string("difficulty")), DeadlineStatus.valueOf(string("status")), instant("created_at"),
        optionalInstant("completed_at"), get("completion_key", UUID::class.java),
    )
}
