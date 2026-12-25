package zaglotus

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedTargetTest {
    @Test fun desktopDropMatchesGreenStage() {
        val window = Rect(0f, 0f, 1120f, 800f)
        val stage = Rect(48f, 90f, 482f, 458f)
        val target = feedTarget(window, stage, Offset(800f, 250f), 1f)
        assertFalse(target.pinned)
        assertTrue(target.bounds.contains(Offset(55f, 230f)))
        assertTrue(target.bounds.contains(Offset(265f, 112f)))
        assertTrue(target.bounds.bottomRight == stage.bottomRight)
        assertFalse(target.contains(target.bounds.topLeft))
        assertTrue(target.contains(Offset(55f, 230f)))
        assertTrue(target.bounds.contains(Offset(265f, 340f)))
        assertFalse(target.bounds.contains(Offset(265f, 100f)))
        assertFalse(target.bounds.contains(Offset(800f, 250f)))
    }

    @Test fun scrolledListPinsTargetInsideViewportAwayFromPressedTicket() {
        for (scale in listOf(1f, 2.625f, 3f)) {
            val view = Rect(0f, 24f * scale, 360f * scale, 756f * scale)
            val clipped = Rect(20f * scale, -170f * scale, 340f * scale, 64f * scale)
            for (sprite in listOf(null, clipped)) {
                for (y in listOf(70f, 370f, 710f)) {
                    val press = Offset(180f, y) * scale
                    val target = feedTarget(view, sprite, press, scale)
                    assertTrue(target.pinned)
                    assertFalse(target.bounds.contains(press))
                    assertTrue(view.contains(target.bounds.topLeft))
                    assertTrue(view.contains(target.bounds.bottomRight))
                }
            }
        }
    }

    @Test fun binStaysAwayFromPetAndInitialTouch() {
        for ((width, height) in listOf(1120f to 800f, 360f to 680f, 740f to 320f)) {
            for (scale in listOf(1f, 2.625f, 3f)) {
                val view = Rect(0f, 24f * scale, width * scale, height * scale)
                for (y in listOf(70f, height / 2f, height - 32f)) {
                    val press = Offset(width / 2f, y) * scale
                    val target = feedTarget(view, null, press, scale)
                    val bin = trashTarget(view, target.bounds, press, scale)
                    assertTrue(view.contains(bin.topLeft))
                    assertTrue(view.contains(bin.bottomRight))
                    assertFalse(bin.contains(press))
                    assertFalse(bin.overlaps(target.bounds))
                }
            }
        }
    }
}
