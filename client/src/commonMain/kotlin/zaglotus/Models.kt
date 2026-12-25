package zaglotus

import kotlinx.serialization.Serializable

@Serializable
data class Deadline(
    val id: String,
    val title: String,
    val description: String? = null,
    val dueAt: String,
    val difficulty: String,
    val status: String,
    val completedAt: String? = null,
)

@Serializable
data class Draft(
    val title: String,
    val dueAt: String,
    val difficulty: String,
    val description: String?,
)

@Serializable
data class Profile(val userId: String, val name: String, val email: String)

@Serializable
data class Pet(val name: String, val experience: Int, val meals: Int, val level: Int, val dailyXp: Int = 0)

@Serializable
data class Dashboard(
    val user: Profile,
    val pet: Pet,
    val deadlines: List<Deadline>,
    val debugResetsEnabled: Boolean = false,
    val season: Season? = null,
)

@Serializable
data class Season(
    val startsAt: String,
    val endsAt: String,
    val pending: List<SeasonSummary> = emptyList(),
    val xp: Int = 0,
)

@Serializable
data class SeasonSummary(
    val id: String,
    val startsAt: String,
    val endsAt: String,
    val deadlineIds: List<String>,
    val xp: Int,
)

enum class Screen { LOGIN, REGISTER, HOME, SETTINGS, LEADERBOARD, PROFILE, DETAIL, CREATE, EDIT }

data class UiState(
    val screen: Screen,
    val server: String,
    val dashboard: Dashboard? = null,
    val selected: Deadline? = null,
    val busy: Boolean = false,
    val loading: String? = null,
    val error: String? = null,
    val message: String? = null,
    val pendingId: String? = null,
    val animation: String? = null,
    val eventId: Long = 0,
    val rankings: List<Ranking>? = null,
    val passwordRevision: Int = 0,
)

@Serializable
internal data class Login(val email: String, val password: String)

@Serializable
internal data class Registration(val name: String, val email: String, val password: String, val petName: String)

@Serializable
internal data class Session(val token: String, val petStatus: String? = null)

@Serializable
internal data class Completion(val deadline: Deadline, val rewardStatus: String)

@Serializable
internal data class Reward(val deadlineId: String, val status: String, val gainedExperience: Int)

@Serializable
internal data class ServerError(val code: String, val message: String)

@Serializable
internal data class Health(val status: String)

@Serializable
data class Ranking(
    val name: String,
    val level: Int,
    val experience: Int,
    val meals: Int,
    val isMe: Boolean,
    val seasonXp: Int = 0,
)

@Serializable
internal data class PasswordChange(val currentPassword: String, val newPassword: String)

internal fun progressAtLevel(experience: Int, level: Int): Int =
    (experience - 50L * level * (level - 1)).coerceIn(0L, 100L * level).toInt()

internal const val DAILY_XP_LIMIT = 200
internal fun availableXp(base: Int, dailyXp: Int): Int =
    minOf(base, (DAILY_XP_LIMIT - dailyXp).coerceAtLeast(0))
