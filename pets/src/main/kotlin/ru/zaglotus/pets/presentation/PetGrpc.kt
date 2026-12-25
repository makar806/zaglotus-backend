package ru.zaglotus.pets.presentation

import ru.zaglotus.contracts.*
import ru.zaglotus.pets.application.PetService
import ru.zaglotus.pets.domain.Pet
import ru.zaglotus.platform.MissingError
import ru.zaglotus.platform.grpcCall
import ru.zaglotus.platform.uuid

class PetGrpc(
    private val service: PetService,
    private val debugResetsEnabled: Boolean = false,
    private val debugUser: java.util.UUID? = null,
) : PetsGrpcKt.PetsCoroutineImplBase() {
    private fun canReset(request: UserId): Boolean = debugResetsEnabled || debugUser == uuid(request.userId)

    override suspend fun resetDaily(request: UserId): Empty = grpcCall {
        if (!canReset(request)) throw MissingError("Отладка недоступна")
        service.resetDaily(uuid(request.userId))
        Empty.getDefaultInstance()
    }

    override suspend fun resetLevel(request: UserId): Empty = grpcCall {
        if (!canReset(request)) throw MissingError("Отладка недоступна")
        service.resetLevel(uuid(request.userId))
        Empty.getDefaultInstance()
    }

    override suspend fun get(request: UserId): PetView = grpcCall {
        service.get(uuid(request.userId)).toView().toBuilder().setDebugResetsEnabled(canReset(request)).build()
    }

    override suspend fun season(request: UserId): SeasonView = grpcCall {
        val state = service.season(uuid(request.userId))
        val view = SeasonView.newBuilder()
            .setStartsAt(state.period.startsAt.toString())
            .setEndsAt(state.period.endsAt.toString())
            .setXp(state.xp)
        for (result in state.pending) {
            view.addPending(
                FinishedSeason.newBuilder().setId(result.id.toString())
                    .setStartsAt(result.period.startsAt.toString())
                    .setEndsAt(result.period.endsAt.toString())
                    .addAllDeadlineIds(result.deadlineIds.map { it.toString() })
                    .setXp(result.xp),
            )
        }
        view.build()
    }

    override suspend fun acknowledgeSeason(request: ResourceId): Empty = grpcCall {
        service.acknowledgeSeason(uuid(request.userId), uuid(request.id))
        Empty.getDefaultInstance()
    }

    override suspend fun endSeason(request: ResourceId): Empty = grpcCall {
        if (!canReset(UserId.newBuilder().setUserId(request.userId).build())) throw MissingError("Отладка недоступна")
        service.endSeason(uuid(request.userId), uuid(request.id))
        Empty.getDefaultInstance()
    }

    override suspend fun leaderboard(request: UserId): PetLeaderboard = grpcCall {
        val viewer = uuid(request.userId)
        val board = PetLeaderboard.newBuilder()
        for ((pet, score) in service.leaderboard()) {
            board.addEntries(RankedPet.newBuilder().setPet(pet.toView()).setIsMe(pet.userId == viewer).setSeasonXp(score))
        }
        board.build()
    }

    override suspend fun reward(request: ResourceId): RewardView = grpcCall {
        val reward = service.reward(uuid(request.userId), uuid(request.id))
        RewardView.newBuilder().setDeadlineId(request.id).setStatus(if (reward == null) "PENDING" else "APPLIED")
            .setGainedExperience(reward ?: 0).build()
    }
}

private fun Pet.toView(): PetView = PetView.newBuilder()
    .setName(name).setExperience(experience).setMeals(meals).setLevel(level).setDailyXp(dailyXp).build()
