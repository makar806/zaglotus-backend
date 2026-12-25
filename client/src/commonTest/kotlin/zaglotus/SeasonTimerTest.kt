package zaglotus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

class SeasonTimerTest {
    @Test fun kirovDateRollsOverYearBoundary() {
        val midnight = assertNotNull(seasonInstant("2026-12-31T21:00:00Z"))
        assertEquals("01.01.2027 · 00:00", seasonEndDate(midnight))
        assertNull(seasonInstant("not-a-date"))
    }

    @Test fun countdownRoundsUpAndNeverRunsNegative() {
        assertEquals("00:00:00", seasonCountdown(-500))
        assertEquals("00:00:00", seasonCountdown(0))
        assertEquals("00:00:01", seasonCountdown(1))
        assertEquals("00:01:00", seasonCountdown(60_000))
        assertEquals("23:59:59", seasonCountdown(86_399_000))
        assertEquals("1 д 00:00:00", seasonCountdown(86_400_000))
    }

    @Test fun leaderboardKeepsSeasonXpDistinctFromPetProgress() {
        val row = Json.decodeFromString<Ranking>(
            """{"name":"Щёчки","level":4,"experience":620,"meals":9,"seasonXp":-15,"isMe":true}"""
        )
        assertEquals(620, row.experience)
        assertEquals(-15, row.seasonXp)
        assertEquals(4, row.level)
    }
}
