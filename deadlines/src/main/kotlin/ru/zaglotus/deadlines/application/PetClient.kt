package ru.zaglotus.deadlines.application

import io.grpc.Channel
import io.grpc.Status
import io.grpc.StatusException
import ru.zaglotus.contracts.PetsGrpcKt
import ru.zaglotus.contracts.UserId
import ru.zaglotus.platform.DependencyError
import ru.zaglotus.platform.retryRpc
import java.util.UUID
import java.util.concurrent.TimeUnit

class PetClient(channel: Channel) {
    private val stub = PetsGrpcKt.PetsCoroutineStub(channel)

    suspend fun requirePet(userId: UUID) {
        try {
            retryRpc(attempts = 2) {
                stub.withDeadlineAfter(700, TimeUnit.MILLISECONDS).get(UserId.newBuilder().setUserId(userId.toString()).build())
            }
        } catch (error: StatusException) {
            if (error.status.code == Status.Code.NOT_FOUND) throw DependencyError("Создание питомца ещё не завершено")
            throw DependencyError("Сервис питомцев временно недоступен")
        }
    }
}
