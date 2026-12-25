package zaglotus

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

internal enum class Palette(val bg: Color, val surface: Color, val text: Color, val action: Color,
                            val progress: Color, val accent: Color, val secondary: Color) {
    MANDARIN(Color(0xFFFFF5DF), Color(0xFFFFFCF5), Color(0xFF30233F), Color(0xFFFF9B53), Color(0xFF6D61DB), Color(0xFF8DDDC0), Color(0xFF5E5367)),
    NIGHT(Color(0xFF24203B), Color(0xFF352E52), Color(0xFFFFF5E7), Color(0xFFFF9E6B), Color(0xFFBAAAFF), Color(0xFF73DAB5), Color(0xFFD3CBE4))
}

internal var palette by mutableStateOf(Palette.MANDARIN)
internal var english by mutableStateOf(false)
internal fun tr(ru: String, en: String) = if (english) en else ru
internal var saveOptions: (String, Boolean) -> Unit = { _, _ -> }
internal fun initOptions(theme: String?, en: Boolean, save: (String, Boolean) -> Unit) {
    palette = Palette.entries.firstOrNull { it.name == theme } ?: Palette.MANDARIN
    english = en
    saveOptions = save
}
val Cream get() = palette.bg
val Paper get() = palette.surface
val Ink get() = palette.text
val Orange get() = palette.action
val Purple get() = palette.progress
val Mint get() = palette.accent
val Muted get() = palette.secondary
val Danger get() = if (palette == Palette.NIGHT) Color(0xFFFFA9AB) else Color(0xFFA72D35)
val OnAccent get() = Color(0xFF30233F)
