package ru.zaglotus.pets.application

import ru.zaglotus.pets.domain.*
import ru.zaglotus.platform.*
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class R2dbcPetStorage(private val database: Database, private val clock: Clock = Clock.systemUTC()) : PetStorage {
    override suspend fun <T> read(block: suspend PetRepository.() -> T): T = database.read { block(R2dbcPetRepository(this, clock)) }

    override suspend fun <T> transaction(block: suspend PetRepository.() -> T): T = database.transaction { block(R2dbcPetRepository(this, clock)) }
}

private class R2dbcPetRepository(private val session: SqlSession, private val clock: Clock) : PetRepository {
    private fun now(): Instant = clock.instant().truncatedTo(ChronoUnit.MICROS)

    override suspend fun leaderboard(): List<SeasonRank> = session.query(
        """
        SELECT p.user_id, p.name, p.experience, p.meals, COALESCE(s.xp, 0) AS season_xp
        FROM pets p LEFT JOIN pet_seasons s
            ON s.user_id = p.user_id AND s.ends_at = $1
        ORDER BY season_xp DESC, p.name, p.user_id
        """.trimIndent(),
        SeasonPeriod.containing(now()).endsAt,
    ) {
        SeasonRank(Pet(it.uuid("user_id"), it.string("name"), it.int("experience"), it.int("meals")), it.int("season_xp"))
    }

    override suspend fun season(userId: UUID): SeasonState {
        val at = now()
        val calendar = SeasonPeriod.containing(at)
        // One snapshot for the current period and all unacknowledged meals.
        val rows = session.query(
            """
            SELECT s.id, s.starts_at, s.ends_at, s.xp, s.end_key IS NOT NULL AS forced, r.deadline_id
            FROM pet_seasons s LEFT JOIN rewards r ON r.season_id = s.id AND s.ends_at <= $2
            WHERE s.user_id = $1 AND NOT s.acknowledged AND s.starts_at <= $2
            ORDER BY s.ends_at, r.applied_at, r.deadline_id
            """.trimIndent(),
            userId,
            at,
        ) {
            val meal = it.get("deadline_id", UUID::class.java)
            val period = SeasonPeriod(it.instant("starts_at"), it.instant("ends_at"))
            val result = SeasonResult(it.uuid("id"), period, it.int("xp"), listOfNotNull(meal))
            result to (it.get("forced", Boolean::class.javaObjectType) == true)
        }
        val current = rows.lastOrNull()?.first?.takeIf { it.period.endsAt > at }
        val pending = rows.filter { (row, forced) -> row.period.endsAt <= at && (forced || row.deadlineIds.isNotEmpty()) }
            .groupBy { it.first.id }.values.map { group ->
                group.first().first.copy(deadlineIds = group.flatMap { it.first.deadlineIds })
            }
        return SeasonState(current?.period ?: calendar, current?.xp ?: 0, pending)
    }

    override suspend fun acknowledgeSeason(userId: UUID, id: UUID): Boolean = session.update(
        "UPDATE pet_seasons SET acknowledged = true WHERE user_id = $1 AND id = $2 AND ends_at <= $3",
        userId,
        id,
        now(),
    ) == 1L

    // All season mutations are serialized with feeding on the owner's existing pet row.
    private suspend fun activeSeason(userId: UUID, period: SeasonPeriod): UUID = session.query(
        """
        INSERT INTO pet_seasons(user_id, starts_at, ends_at) VALUES ($1, $2, $3)
        ON CONFLICT (user_id, ends_at) DO UPDATE SET ends_at = EXCLUDED.ends_at RETURNING id
        """.trimIndent(),
        userId,
        period.startsAt,
        period.endsAt,
    ) { it.uuid("id") }.single()

    override suspend fun endSeason(userId: UUID, key: UUID) {
        val repeated = session.query("SELECT id FROM pet_seasons WHERE user_id = $1 AND end_key = $2", userId, key) { it.uuid("id") }
        if (repeated.isNotEmpty()) return
        val at = now()
        val period = SeasonPeriod.containing(at)
        val current = activeSeason(userId, period)
        val changed = session.update(
            "UPDATE pet_seasons SET ends_at = $1, end_key = $2 WHERE id = $3 AND starts_at < $1",
            at,
            key,
            current,
        )
        if (changed == 0L) throw ConflictError("Сезон только начался")
        activeSeason(userId, SeasonPeriod(at, period.endsAt))
    }

    override suspend fun clearSeasonXp(userId: UUID) {
        session.update("UPDATE pet_seasons SET xp = 0 WHERE user_id = $1 AND ends_at = $2", userId, SeasonPeriod.containing(now()).endsAt)
    }

    override suspend fun get(userId: UUID, lock: Boolean): Pet? {
        if (lock) {
            // A second statement after acquiring the lock sees the previous feeder's committed reward.
            session.query("SELECT user_id FROM pets WHERE user_id = $1 FOR UPDATE", userId) { it.uuid("user_id") }
        }
        // Daily limits remain on UTC days, independent of the Kirov calendar month.
        return session.query(
            """
            SELECT p.*,
                   (SELECT COALESCE(SUM(gained_experience), 0)
                    FROM rewards
                    WHERE user_id = p.user_id AND gained_experience > 0
                      AND daily_generation = p.daily_generation
                      AND applied_at >= date_trunc('day', now(), 'UTC')
                      AND applied_at < date_trunc('day', now(), 'UTC') + interval '24 hours') AS daily_xp
            FROM pets p WHERE p.user_id = $1
            """.trimIndent(),
            userId,
        ) {
            Pet(
                it.uuid("user_id"),
                it.string("name"),
                it.int("experience"),
                it.int("meals"),
                it.long("daily_xp").coerceAtMost(Pet.DAILY_LIMIT.toLong()).toInt(),
            )
        }.firstOrNull()
    }

    override suspend fun save(pet: Pet) {
        session.update("UPDATE pets SET experience = $1, meals = $2 WHERE user_id = $3", pet.experience, pet.meals, pet.userId)
    }

    override suspend fun renewDailyAllowance(userId: UUID) {
        session.update("UPDATE pets SET daily_generation = daily_generation + 1 WHERE user_id = $1", userId)
    }

    override suspend fun reward(userId: UUID, deadlineId: UUID): Int? =
        session.query("SELECT gained_experience FROM rewards WHERE user_id = $1 AND deadline_id = $2", userId, deadlineId) {
            it.int("gained_experience")
        }.firstOrNull()

    override suspend fun recordEvent(eventId: UUID): Boolean =
        session.update("INSERT INTO processed_events(event_id) VALUES ($1) ON CONFLICT DO NOTHING", eventId) > 0

    override suspend fun create(userId: UUID, name: String) {
        session.update("INSERT INTO pets(user_id, name) VALUES ($1, $2) ON CONFLICT DO NOTHING", userId, name)
    }

    override suspend fun recordReward(userId: UUID, deadlineId: UUID, reward: Int): Boolean {
        val at = now()
        val seasonId = activeSeason(userId, SeasonPeriod.containing(at))
        val inserted = session.update(
            """
            INSERT INTO rewards(deadline_id, user_id, gained_experience, daily_generation, season_id, applied_at)
            SELECT $1, user_id, $3, daily_generation, $4, $5 FROM pets WHERE user_id = $2
            ON CONFLICT DO NOTHING
            """.trimIndent(),
            deadlineId,
            userId,
            reward,
            seasonId,
            at,
        )
        if (inserted == 0L) return false
        session.update("UPDATE pet_seasons SET xp = GREATEST(0, xp + $1) WHERE id = $2", reward, seasonId)
        return true
    }
}
