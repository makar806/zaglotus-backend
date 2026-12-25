package ru.zaglotus.pets

import ru.zaglotus.pets.domain.SeasonPeriod
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class SeasonPeriodTest {
    @Test
    fun `season starts at Kirov midnight even at leap and year boundaries`() {
        val march = Instant.parse("2028-02-29T21:00:00Z")
        val february = SeasonPeriod.containing(march.minusNanos(1))
        assertEquals(Instant.parse("2028-01-31T21:00:00Z"), february.startsAt)
        assertEquals(march, february.endsAt)
        assertEquals(march, SeasonPeriod.containing(march).startsAt)
        val january = SeasonPeriod.containing(Instant.parse("2026-12-31T21:00:00Z"))
        assertEquals(Instant.parse("2026-12-31T21:00:00Z"), january.startsAt)
        assertEquals(Instant.parse("2027-01-31T21:00:00Z"), january.endsAt)
    }
}
