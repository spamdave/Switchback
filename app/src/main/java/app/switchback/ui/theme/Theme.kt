package app.switchback.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.switchback.R
import java.util.Calendar

/** The prototype's CSS custom properties, light and dark. */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val ink2: Color,
    val line: Color,
    val accent: Color,
    val accentInk: Color,
    val lume: Color,
    val good: Color,
    val warn: Color,
    val past: Color,
    val mapBg: Color,
    /** Light outline behind lines and labels on the map. */
    val halo: Color,
) {
    /** Difficulty colors: no data, Easy, Moderate, Hard, Very hard (`diffColor`). */
    fun difficulty(k: Int): Color = when (k) {
        1 -> Color(0xFF2E9E4F)
        2 -> Color(0xFF2C7DB5)
        3 -> if (dark) Color(0xFFEDEDED) else Color(0xFF1B1B1B)
        4 -> Color(0xFFD32F2F)
        else -> ink2
    }

    companion object {
        /** Unexplored side trails. */
        val Unexplored = Color(0xFFE0A100)
    }
}

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFE4EAE0), surface = Color(0xFFF7F9F4), surface2 = Color(0xFFD9E1D3),
    ink = Color(0xFF15211A), ink2 = Color(0xFF4A5A4F), line = Color(0xFFB7C3B2),
    accent = Color(0xFFD9540A), accentInk = Color(0xFFFFFFFF), lume = Color(0xFF2E8B3A),
    good = Color(0xFF2E8B3A), warn = Color(0xFFE3A33A), past = Color(0xFF8A5A2B), mapBg = Color(0xFFEEF1E6),
    halo = Color(0xE6F7F9F4),
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF0E1511), surface = Color(0xFF17211B), surface2 = Color(0xFF213027),
    ink = Color(0xFFE3EAE2), ink2 = Color(0xFF98A89C), line = Color(0xFF31413A),
    accent = Color(0xFFFF7631), accentInk = Color(0xFF1A0E05), lume = Color(0xFFA8F28C),
    good = Color(0xFF8BE07A), warn = Color(0xFFF0B54A), past = Color(0xFFE0AA6E), mapBg = Color(0xFF18211B),
    halo = Color(0xE00E1511),
)

val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

/** Auto follows daylight like the prototype: light from 6:00 to 19:00, dark otherwise. */
enum class ThemeMode(val key: String) {
    Auto("auto"), Light("light"), Dark("dark");

    fun next(): ThemeMode = when (this) { Auto -> Light; Light -> Dark; Dark -> Auto }

    fun isDark(now: Calendar = Calendar.getInstance()): Boolean = when (this) {
        Light -> false
        Dark -> true
        Auto -> now.get(Calendar.HOUR_OF_DAY).let { it < 6 || it >= 19 }
    }

    companion object {
        fun from(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: Auto
    }
}

val LocalPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun SwitchbackTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides if (dark) DarkPalette else LightPalette, content = content)
}
