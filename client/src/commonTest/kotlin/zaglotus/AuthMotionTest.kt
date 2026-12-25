package zaglotus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AuthMotionTest {
    @Test fun fallsInFrontOfCardThenEntersFromAboveAndSettles() {
        for (height in listOf(1.35f, 2.8f, 5f)) {
            fun y(t: Float) = fallOffset(t, height)
            assertEquals(0f, y(0f), .001f)
            assertTrue(y(.44f) > height)
            assertTrue(y(.46f) <= -height * .5f)
            assertTrue(y(.57f) < 0f)
            assertEquals(0f, y(.68f), .001f)
            assertTrue(y(.84f) < 0f)
            assertEquals(0f, y(1f), .001f)
        }
    }
}
