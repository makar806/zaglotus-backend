package ru.zaglotus.pets.domain

import java.time.Instant
import java.time.ZoneId
import java.util.UUID

private val seasonZone = ZoneId.of("Europe/Kirov")

data class SeasonPeriod(val startsAt: Instant, val endsAt: Instant) {
    companion object {
        fun containing(now: Instant): SeasonPeriod {
            val first = now.atZone(seasonZone).toLocalDate().withDayOfMonth(1)
            return SeasonPeriod(first.atStartOfDay(seasonZone).toInstant(), first.plusMonths(1).atStartOfDay(seasonZone).toInstant())
        }
    }
}

data class SeasonResult(val id: UUID, val period: SeasonPeriod, val xp: Int, val deadlineIds: List<UUID>)

data class SeasonState(val period: SeasonPeriod, val xp: Int = 0, val pending: List<SeasonResult> = emptyList())

data class SeasonRank(val pet: Pet, val seasonXp: Int)
