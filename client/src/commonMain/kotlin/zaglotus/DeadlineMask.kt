package zaglotus

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal enum class DeadlineMask(private val separator: Char, private val lengths: List<Int>) {
    DATE('.', listOf(2, 2, 4)),
    TIME(':', listOf(2, 2));

    private val capacity = lengths.sum()

    fun edit(previous: TextFieldValue, input: TextFieldValue): TextFieldValue {
        if (input.composition != null) return input
        if (input.text == previous.text && previous.composition == null) return input

        val text = input.text
        val digits = text.filter { it in '0'..'9' }
        if (digits.length > capacity) return previous

        // A complete pasted value can have a one-digit day, month or hour.
        val parts = text.trim().split(separator)
        val complete = parts.size == lengths.size && parts.indices.all { index ->
            val part = parts[index]
            val width = lengths[index]
            (part.length == width || index < lengths.lastIndex && width == 2 && part.length == 1) && part.all { it in '0'..'9' }
        }
        if (complete && input.selection.collapsed && input.selection.end == text.length) {
            val formatted = parts.mapIndexed { index, part -> part.padStart(lengths[index], '0') }
                .joinToString(separator.toString())
            return TextFieldValue(formatted, TextRange(formatted.length))
        }

        val cursor = input.selection.end
        val removedSeparator = previous.selection.collapsed && input.selection.collapsed &&
            previous.text.length == text.length + 1 && previous.text.getOrNull(cursor) == separator &&
            previous.text.removeRange(cursor, cursor + 1) == text
        fun digitOffset(offset: Int) = text.take(offset).count { it in '0'..'9' }
        val before = digitOffset(cursor)
        if (removedSeparator && previous.selection.end == cursor + 1 && before > 0) {
            return format(digits.removeRange(before - 1, before), TextRange(before - 1))
        }
        if (removedSeparator && previous.selection.end == cursor && before < digits.length) {
            return format(digits.removeRange(before, before + 1), TextRange(before))
        }

        return format(digits, TextRange(digitOffset(input.selection.start), before))
    }

    private fun format(digits: String, selection: TextRange): TextFieldValue {
        val formatted = buildString {
            var start = 0
            for (width in lengths) {
                val end = minOf(start + width, digits.length)
                append(digits, start, end)
                if (end - start == width && end < capacity) append(separator)
                if (end == digits.length) break
                start = end
            }
        }
        fun offset(count: Int): Int {
            var remaining = count
            for (index in formatted.indices) {
                if (formatted[index] == separator) continue
                if (remaining == 0) return index
                remaining--
            }
            return formatted.length
        }
        return TextFieldValue(formatted, TextRange(offset(selection.start), offset(selection.end)))
    }
}
