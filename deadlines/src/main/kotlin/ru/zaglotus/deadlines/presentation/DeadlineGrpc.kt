package ru.zaglotus.deadlines.presentation

import ru.zaglotus.contracts.*
import ru.zaglotus.deadlines.application.DeadlineService
import ru.zaglotus.deadlines.domain.Deadline
import ru.zaglotus.deadlines.domain.difficulty
import ru.zaglotus.deadlines.domain.status
import ru.zaglotus.platform.grpcCall
import ru.zaglotus.platform.instant
import ru.zaglotus.platform.uuid

class DeadlineGrpc(private val service: DeadlineService) : DeadlinesGrpcKt.DeadlinesCoroutineImplBase() {
    override suspend fun create(request: DeadlineCommand): DeadlineView = grpcCall {
        service.create(
            uuid(request.userId),
            uuid(request.id),
            request.title,
            request.descriptionOrNull(),
            instant(request.dueAt),
            difficulty(request.difficulty),
        ).toProto()
    }

    override suspend fun get(request: ResourceId): DeadlineView = grpcCall {
        service.get(uuid(request.userId), uuid(request.id)).toProto()
    }

    override suspend fun list(request: ListCommand): DeadlineList = grpcCall {
        DeadlineList.newBuilder().addAllDeadlines(
            service.list(uuid(request.userId), if (request.hasStatus()) status(request.status) else null).map { it.toProto() },
        ).build()
    }

    override suspend fun update(request: DeadlineCommand): DeadlineView = grpcCall {
        service.update(
            uuid(request.userId),
            uuid(request.id),
            request.title,
            request.descriptionOrNull(),
            instant(request.dueAt),
            difficulty(request.difficulty),
        ).toProto()
    }

    override suspend fun delete(request: ResourceId): Empty = grpcCall {
        service.delete(uuid(request.userId), uuid(request.id))
        Empty.getDefaultInstance()
    }

    override suspend fun complete(request: CompleteCommand): DeadlineView = grpcCall {
        service.complete(uuid(request.userId), uuid(request.id), uuid(request.requestId)).toProto()
    }
}

private fun DeadlineCommand.descriptionOrNull(): String? = if (hasDescription()) description else null

private fun Deadline.toProto(): DeadlineView = DeadlineView.newBuilder()
    .setId(id.toString()).setTitle(title).setDueAt(dueAt.toString()).setDifficulty(difficulty.name)
    .setStatus(status.name).setCreatedAt(createdAt.toString()).also { builder ->
        description?.let { builder.setDescription(it) }
        completedAt?.let { builder.setCompletedAt(it.toString()) }
    }.build()
