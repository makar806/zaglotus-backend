package ru.zaglotus.accounts.application

import ru.zaglotus.accounts.domain.User
import java.util.UUID

interface UserRepository {
    suspend fun findByEmail(email: String): User?
    suspend fun findByRequest(requestId: UUID): User?
    suspend fun findById(userId: UUID): User?
    suspend fun replacePasswordHash(userId: UUID, expectedHash: String, newHash: String): Boolean
    suspend fun create(user: User, requestId: UUID)
    suspend fun enqueueRegistration(user: User)
}

interface AccountStorage {
    suspend fun <T> read(block: suspend UserRepository.() -> T): T
    suspend fun <T> transaction(block: suspend UserRepository.() -> T): T
}

class AccountConflict : RuntimeException()
