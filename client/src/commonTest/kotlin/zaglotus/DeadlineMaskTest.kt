package zaglotus

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

class DeadlineMaskTest {
    private fun field(text: String, cursor: Int = text.length) = TextFieldValue(text, TextRange(cursor))

    private fun type(mask: DeadlineMask, digits: String): TextFieldValue {
        var current = field("")
        for (digit in digits) {
            current = mask.edit(current, field(current.text + digit))
            assertEquals(TextRange(current.text.length), current.selection)
        }
        return current
    }

    @Test
    fun typingAddsSeparatorsAndKeepsCursorAtEnd() {
        assertEquals(field("24."), type(DeadlineMask.DATE, "24"))
        assertEquals(field("24.12.2026"), type(DeadlineMask.DATE, "24122026"))
        assertEquals(field("09:"), type(DeadlineMask.TIME, "09"))
        assertEquals(field("09:30"), type(DeadlineMask.TIME, "0930"))
    }

    @Test
    fun pasteAcceptsDigitsAndFormattedValues() {
        val date = field("24.12.2026")
        val time = field("09:30")
        assertEquals(date, DeadlineMask.DATE.edit(field(""), field("24122026")))
        assertEquals(date, DeadlineMask.DATE.edit(field(""), date))
        assertEquals(date, DeadlineMask.DATE.edit(field(""), field("24/12/2026")))
        assertEquals(time, DeadlineMask.TIME.edit(field(""), field("0930")))
        assertEquals(time, DeadlineMask.TIME.edit(field(""), field("9:30")))
        assertEquals(field("01.02.2026"), DeadlineMask.DATE.edit(field(""), field("1.2.2026")))
    }

    @Test
    fun replacingMonthKeepsYearAndPositionsCursorAfterSeparator() {
        val selected = TextFieldValue("24.12.2026", TextRange(3, 5))
        val result = DeadlineMask.DATE.edit(selected, field("24.03.2026", 5))
        assertEquals(field("24.03.2026", 6), result)
    }

    @Test
    fun backspaceAndDeleteAcrossSeparatorRemoveAdjacentDigit() {
        val input = field("0930", 2)
        assertEquals(field("03:0", 1), DeadlineMask.TIME.edit(field("09:30", 3), input))
        assertEquals(field("09:0", 3), DeadlineMask.TIME.edit(field("09:30", 2), input))
        assertEquals(field("0"), DeadlineMask.TIME.edit(field("09:"), field("09")))
    }

    @Test
    fun movingCursorAndSelectingTextPreserveSelection() {
        val date = field("24.12.2026")
        val selected = date.copy(selection = TextRange(6, 3))
        assertEquals(selected, DeadlineMask.DATE.edit(date, selected))
        assertEquals(field("", 0), DeadlineMask.DATE.edit(selected, field("")))
    }

    @Test
    fun excessDigitsCannotDisplaceExistingDigits() {
        val time = field("09:30", 1)
        assertEquals(time, DeadlineMask.TIME.edit(time, field("019:30", 2)))
    }
}
