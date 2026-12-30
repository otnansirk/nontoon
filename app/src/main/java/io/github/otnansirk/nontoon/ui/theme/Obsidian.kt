package io.github.otnansirk.nontoon.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Obsidian palette: dark matte surfaces, silver text, colour only for state. See AGENTS.md section 5. */
object Obsidian {
    val Background = Color(0xFF050507)
    val Panel = Color(0xFF0E1016)
    val SubPanel = Color(0xFF12151C)
    val Track = Color(0xFF1E2229)
    val Selected = Color(0xFFB8C0CC)
    val Text = Color(0xFFECEFF4)
    val TextMuted = Color(0xFF858D9D)
    val TextDim = Color(0xFF4C5260)
    val Hairline = Color(0xFF1A1E26)
    val Progress = Color(0xFF63B3ED)
    val Success = Color(0xFF68D391)
    val Warning = Color(0xFFE6A23C)
    val Error = Color(0xFFE53935)
}

private val ColorScheme = darkColorScheme(
    primary = Obsidian.Selected,
    onPrimary = Obsidian.Background,
    secondary = Obsidian.TextMuted,
    background = Obsidian.Background,
    onBackground = Obsidian.Text,
    surface = Obsidian.Panel,
    onSurface = Obsidian.Text,
    surfaceVariant = Obsidian.SubPanel,
    onSurfaceVariant = Obsidian.TextMuted,
    outline = Obsidian.Hairline,
    error = Obsidian.Error,
)

// Minimum 12 sp everywhere (HU readability)
private val AppTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text),
    bodyMedium = TextStyle(fontSize = 13.sp, color = Obsidian.Text),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text),
    bodySmall = TextStyle(fontSize = 12.sp, color = Obsidian.TextMuted),
)

@Composable
fun NontoonTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ColorScheme, typography = AppTypography, content = content)
}
