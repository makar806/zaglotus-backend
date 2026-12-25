package ru.zaglotus.gateway.presentation

import kotlinx.serialization.Serializable
import ru.zaglotus.contracts.*

@Serializable
data class RegisterRequest(val name: String, val email: String, val password: String, val petName: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
class ChangePasswordRequest(val currentPassword: String, val newPassword: String)

@Serializable
data class AuthResponse(val userId: String, val name: String, val token: String, val petStatus: String? = null)

@Serializable
data class DeadlineRequest(val title: String, val dueAt: String, val difficulty: String, val description: String? = null)

@Serializable
data class DeadlineResponse(
    val id: String,
    val title: String,
    val description: String?,
    val dueAt: String,
    val difficulty: String,
    val status: String,
    val createdAt: String,
    val completedAt: String?,
)

@Serializable
data class PetResponse(val name: String, val experience: Int, val meals: Int, val level: Int, val dailyXp: Int)

@Serializable
data class RankedPetResponse(
    val name: String,
    val experience: Int,
    val level: Int,
    val meals: Int,
    val isMe: Boolean,
    val seasonXp: Int,
)

@Serializable
data class SeasonSummaryResponse(val id: String, val startsAt: String, val endsAt: String, val deadlineIds: List<String>, val xp: Int)

@Serializable
data class SeasonResponse(val startsAt: String, val endsAt: String, val xp: Int, val pending: List<SeasonSummaryResponse>)

fun SeasonView.toResponse(): SeasonResponse = SeasonResponse(
    startsAt,
    endsAt,
    xp,
    pendingList.map { SeasonSummaryResponse(it.id, it.startsAt, it.endsAt, it.deadlineIdsList, it.xp) },
)

@Serializable
data class RewardResponse(val deadlineId: String, val status: String, val gainedExperience: Int)

@Serializable
data class CompletionResponse(val deadline: DeadlineResponse, val rewardStatus: String = "PENDING")

@Serializable
data class ProfileResponse(val userId: String, val name: String, val email: String)

@Serializable
data class DashboardResponse(
    val user: ProfileResponse,
    val pet: PetResponse,
    val deadlines: List<DeadlineResponse>,
    val debugResetsEnabled: Boolean = false,
    val season: SeasonResponse? = null,
)

@Serializable
data class ErrorResponse(val code: String, val message: String)

@Serializable
data class HealthResponse(val status: String)

fun AuthResult.toResponse(petStatus: String? = null): AuthResponse = AuthResponse(userId, name, token, petStatus)

fun PetView.toResponse(): PetResponse = PetResponse(name, experience, meals, level, dailyXp)

fun DeadlineView.toResponse(): DeadlineResponse = DeadlineResponse(
    id,
    title,
    if (hasDescription()) description else null,
    dueAt,
    difficulty,
    status,
    createdAt,
    if (hasCompletedAt()) completedAt else null,
)
