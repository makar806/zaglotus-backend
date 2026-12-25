package ru.zaglotus.gateway.presentation

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.plugins.swagger.swaggerUI
import io.ktor.server.request.receive
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import ru.zaglotus.contracts.*
import ru.zaglotus.gateway.application.ServiceClients
import ru.zaglotus.platform.uuid
import java.util.UUID

fun Route.api(clients: ServiceClients, debugResetsEnabled: Boolean = false) {
    get("/health") { call.respond(HealthResponse("ok")) }
    get("/ready") {
        clients.ready()
        call.respond(HealthResponse("ready"))
    }
    swaggerUI("/swagger", "openapi/documentation.yaml")
    get("/openapi.yaml") {
        val bytes = checkNotNull(object {}.javaClass.classLoader.getResourceAsStream("openapi/documentation.yaml"))
            .use { it.readBytes() }
        call.respondBytes(bytes, ContentType.parse("application/yaml"))
    }
    route("/api/v1/auth") {
        post("/register") {
            val body = call.receive<RegisterRequest>()
            val key = call.idempotencyKey()
            val request = RegisterCommand.newBuilder().setName(body.name).setEmail(body.email).setPassword(body.password)
                .setPetName(body.petName).setRequestId(key.toString()).build()
            call.respond(HttpStatusCode.Created, clients.register(request).toResponse("PENDING"))
        }
        post("/login") {
            val body = call.receive<LoginRequest>()
            call.respond(clients.login(LoginCommand.newBuilder().setEmail(body.email).setPassword(body.password).build()).toResponse())
        }
    }
    authenticate("jwt") {
        route("/api/v1") {
            post("/auth/change-password") {
                val body = call.receive<ChangePasswordRequest>()
                val command = ChangePasswordCommand.newBuilder()
                    .setUserId(call.userId().userId)
                    .setCurrentPassword(body.currentPassword)
                    .setNewPassword(body.newPassword)
                    .build()
                clients.changePassword(command)
                call.respond(HttpStatusCode.NoContent)
            }
            get("/me") {
                val user = clients.profile(call.userId())
                call.respond(ProfileResponse(user.userId, user.name, user.email))
            }
            post("/seasons/{id}/ack") {
                clients.acknowledgeSeason(call.resourceId())
                call.respond(HttpStatusCode.NoContent)
            }
            if (debugResetsEnabled) {
                post("/debug/end-season") {
                    val request = ResourceId.newBuilder()
                        .setUserId(call.userId().userId).setId(call.idempotencyKey().toString()).build()
                    clients.endSeason(request)
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/debug/reset-daily") {
                    clients.resetDaily(call.userId())
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/debug/reset-level") {
                    clients.resetLevel(call.userId())
                    call.respond(HttpStatusCode.NoContent)
                }
            }
            get("/pet") { call.respond(clients.pet(call.userId()).toResponse()) }
            get("/leaderboard") {
                val entries = clients.leaderboard(call.userId()).entriesList.map { entry ->
                    val pet = entry.pet
                    RankedPetResponse(pet.name, pet.experience, pet.level, pet.meals, entry.isMe, entry.seasonXp)
                }
                call.respond(entries)
            }
            get("/dashboard") {
                val userId = call.userId()
                val result = coroutineScope {
                    val user = async { clients.profile(userId) }
                    val pet = async { clients.pet(userId) }
                    val season = async { clients.season(userId) }
                    val deadlines = async { clients.list(ListCommand.newBuilder().setUserId(userId.userId).build()) }
                    val profile = user.await()
                    val companion = pet.await()
                    DashboardResponse(
                        ProfileResponse(profile.userId, profile.name, profile.email),
                        companion.toResponse(),
                        deadlines.await().deadlinesList.map { it.toResponse() },
                        debugResetsEnabled && companion.debugResetsEnabled,
                        season.await().toResponse(),
                    )
                }
                call.respond(result)
            }
            route("/deadlines") {
                post {
                    val body = call.receive<DeadlineRequest>()
                    val key = call.idempotencyKey()
                    val id = UUID.nameUUIDFromBytes("${call.userId().userId}:$key:create".toByteArray()).toString()
                    call.respond(HttpStatusCode.Created, clients.create(body.toCommand(call.userId().userId, id)).toResponse())
                }
                get {
                    val request = ListCommand.newBuilder().setUserId(call.userId().userId).also { builder ->
                        call.request.queryParameters["status"]?.let { builder.setStatus(it) }
                    }.build()
                    call.respond(clients.list(request).deadlinesList.map { it.toResponse() })
                }
                get("/{id}") { call.respond(clients.get(call.resourceId()).toResponse()) }
                put("/{id}") {
                    val body = call.receive<DeadlineRequest>()
                    val id = call.resourceId()
                    call.respond(clients.update(body.toCommand(id.userId, id.id)).toResponse())
                }
                delete("/{id}") {
                    clients.delete(call.resourceId())
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/{id}/complete") {
                    val id = call.resourceId()
                    val key = call.idempotencyKey()
                    val request = CompleteCommand.newBuilder().setUserId(id.userId).setId(id.id).setRequestId(key.toString()).build()
                    call.response.headers.append(HttpHeaders.Location, "/api/v1/deadlines/${id.id}/reward")
                    call.respond(HttpStatusCode.Accepted, CompletionResponse(clients.complete(request).toResponse()))
                }
                get("/{id}/reward") {
                    val id = call.resourceId()
                    val deadline = clients.get(id)
                    val reward = clients.reward(id)
                    call.respond(
                        RewardResponse(
                            id.id,
                            if (deadline.status ==
                                "OPEN"
                            ) {
                                "NOT_REQUESTED"
                            } else {
                                reward.status
                            },
                            reward.gainedExperience,
                        ),
                    )
                }
            }
        }
    }
}

private fun ApplicationCall.userId(): UserId =
    UserId.newBuilder().setUserId(requireNotNull(principal<JWTPrincipal>()?.payload?.subject)).build()

private fun ApplicationCall.resourceId(): ResourceId = ResourceId.newBuilder()
    .setUserId(userId().userId).setId(uuid(parameters["id"] ?: "").toString()).build()

private fun ApplicationCall.idempotencyKey(): UUID {
    val key = request.headers["Idempotency-Key"]?.let(::uuid) ?: UUID.randomUUID()
    response.headers.append("Idempotency-Key", key.toString())
    return key
}

private fun DeadlineRequest.toCommand(userId: String, id: String): DeadlineCommand = DeadlineCommand.newBuilder()
    .setUserId(userId).setId(id).setTitle(title).setDueAt(dueAt).setDifficulty(difficulty)
    .also { builder -> description?.let { builder.setDescription(it) } }.build()
