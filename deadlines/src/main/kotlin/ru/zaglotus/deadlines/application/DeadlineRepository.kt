package ru.zaglotus.deadlines.application

import ru.zaglotus.deadlines.domain.Deadline
import ru.zaglotus.deadlines.domain.DeadlineStatus
import java.util.UUID

interface DeadlineRepository {
    suspend fun lockFeeding(userId: UUID): UUID?
    suspend fun find(userId: UUID, id: UUID, lock: Boolean = false): Deadline?
    suspend fun create(deadline: Deadline): Boolean
    suspend fun list(userId: UUID, status: DeadlineStatus?): List<Deadline>
    suspend fun edit(deadline: Deadline)
    suspend fun complete(deadline: Deadline)
    suspend fun delete(userId: UUID, id: UUID): Boolean
    suspend fun enqueueCompletion(deadline: Deadline)
}

interface DeadlineStorage {
    suspend fun <T> read(block: suspend DeadlineRepository.() -> T): T
    suspend fun <T> transaction(block: suspend DeadlineRepository.() -> T): T
}
