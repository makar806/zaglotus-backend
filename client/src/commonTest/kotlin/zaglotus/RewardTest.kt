package zaglotus

import kotlin.test.Test
import kotlin.test.assertEquals

class RewardTest {
    @Test
    fun rewardPreviewMatchesRemainingAllowance() {
        assertEquals(100, availableXp(100, 0))
        assertEquals(20, availableXp(20, 150))
        assertEquals(30, availableXp(100, 170))
        assertEquals(0, availableXp(100, 200))
        assertEquals(0, availableXp(100, 250))
    }
}
