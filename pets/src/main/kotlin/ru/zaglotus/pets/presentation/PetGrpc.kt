package ru.zaglotus.pets.presentation

import ru.zaglotus.contracts.*
import ru.zaglotus.pets.application.PetService
import ru.zaglotus.platform.grpcCall
import ru.zaglotus.platform.uuid

class PetGrpc(private val service: PetService) : PetsGrpcKt.PetsCoroutineImplBase() {
    override suspend fun get(request: UserId): PetView = grpcCall {
        val pet = service.get(uuid(request.userId))
        PetView.newBuilder().setName(pet.name).setExperience(pet.experience).setMeals(pet.meals).setLevel(pet.level).build()
    }

    override suspend fun reward(request: ResourceId): RewardView = grpcCall {
        val reward = service.reward(uuid(request.userId), uuid(request.id))
        RewardView.newBuilder().setDeadlineId(request.id).setStatus(if (reward == null) "PENDING" else "APPLIED")
            .setGainedExperience(reward ?: 0).build()
    }
}
