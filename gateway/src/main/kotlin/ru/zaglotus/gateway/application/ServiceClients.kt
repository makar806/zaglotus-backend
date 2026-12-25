package ru.zaglotus.gateway.application

import io.grpc.Channel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import ru.zaglotus.contracts.*
import ru.zaglotus.platform.retryRpc
import java.util.concurrent.TimeUnit

class ServiceClients(accounts: Channel, deadlines: Channel, pets: Channel) {
    private val accounts = AccountsGrpcKt.AccountsCoroutineStub(accounts)
    private val deadlines = DeadlinesGrpcKt.DeadlinesCoroutineStub(deadlines)
    private val pets = PetsGrpcKt.PetsCoroutineStub(pets)
    private val health = listOf(accounts, deadlines, pets).map { HealthGrpcKt.HealthCoroutineStub(it) }

    suspend fun register(request: RegisterCommand): AuthResult = retry {
        accounts.withDeadlineAfter(1800, TimeUnit.MILLISECONDS).register(request)
    }
    suspend fun login(request: LoginCommand): AuthResult = retry {
        accounts.withDeadlineAfter(1800, TimeUnit.MILLISECONDS).login(request)
    }
    suspend fun changePassword(request: ChangePasswordCommand) {
        accounts.withDeadlineAfter(5000, TimeUnit.MILLISECONDS).changePassword(request)
    }
    suspend fun profile(userId: UserId): UserProfile = retry {
        accounts.withDeadlineAfter(1500, TimeUnit.MILLISECONDS).profile(userId)
    }
    suspend fun pet(userId: UserId): PetView = retry {
        pets.withDeadlineAfter(1500, TimeUnit.MILLISECONDS).get(userId)
    }
    suspend fun resetDaily(userId: UserId) {
        pets.withDeadlineAfter(2000, TimeUnit.MILLISECONDS).resetDaily(userId)
    }
    suspend fun resetLevel(userId: UserId) {
        pets.withDeadlineAfter(2000, TimeUnit.MILLISECONDS).resetLevel(userId)
    }
    suspend fun season(userId: UserId): SeasonView = retry {
        pets.withDeadlineAfter(2000, TimeUnit.MILLISECONDS).season(userId)
    }
    suspend fun acknowledgeSeason(request: ResourceId) {
        pets.withDeadlineAfter(2000, TimeUnit.MILLISECONDS).acknowledgeSeason(request)
    }
    suspend fun endSeason(request: ResourceId) {
        pets.withDeadlineAfter(2000, TimeUnit.MILLISECONDS).endSeason(request)
    }
    suspend fun leaderboard(userId: UserId): PetLeaderboard = retry {
        pets.withDeadlineAfter(1500, TimeUnit.MILLISECONDS).leaderboard(userId)
    }
    suspend fun reward(id: ResourceId): RewardView = retry {
        pets.withDeadlineAfter(1500, TimeUnit.MILLISECONDS).reward(id)
    }
    suspend fun list(request: ListCommand): DeadlineList = retry {
        deadlines.withDeadlineAfter(1500, TimeUnit.MILLISECONDS).list(request)
    }
    suspend fun get(id: ResourceId): DeadlineView = retry {
        deadlines.withDeadlineAfter(1500, TimeUnit.MILLISECONDS).get(id)
    }
    suspend fun create(request: DeadlineCommand): DeadlineView = retry {
        deadlines.withDeadlineAfter(1800, TimeUnit.MILLISECONDS).create(request)
    }
    suspend fun update(request: DeadlineCommand): DeadlineView = retry {
        deadlines.withDeadlineAfter(1800, TimeUnit.MILLISECONDS).update(request)
    }
    suspend fun delete(id: ResourceId) {
        deadlines.withDeadlineAfter(1800, TimeUnit.MILLISECONDS).delete(id)
    }
    suspend fun complete(request: CompleteCommand): DeadlineView = retry {
        deadlines.withDeadlineAfter(2000, TimeUnit.MILLISECONDS).complete(request)
    }

    suspend fun ready() = coroutineScope {
        health.map { stub ->
            async { stub.withDeadlineAfter(1000, TimeUnit.MILLISECONDS).check(Empty.getDefaultInstance()) }
        }.awaitAll()
        Unit
    }

    private suspend fun <T> retry(block: suspend () -> T): T = withTimeout(6000) { retryRpc(block = block) }
}
