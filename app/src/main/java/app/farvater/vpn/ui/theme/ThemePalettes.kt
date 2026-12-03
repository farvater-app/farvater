package app.farvater.vpn.ui.theme

import androidx.compose.ui.graphics.Color
import app.farvater.vpn.data.Palette

object PaletteTokens {
    object Ocean {
        val DarkTint = Color(0xFF62B0FF)
        val LightTint = Color(0xFF005B91)
        val DarkGreen = Color(0xFF4FD1C5)
        val LightGreen = Color(0xFF0B6E63)
    }
    object Forest {
        val DarkTint = Color(0xFF7FD8A4)
        val LightTint = Color(0xFF1E7145)
        val DarkGreen = Color(0xFFA4E86B)
        val LightGreen = Color(0xFF2E7D32)
    }
    object Berry {
        val DarkTint = Color(0xFFFF9EC4)
        val LightTint = Color(0xFF963057)
        val DarkGreen = Color(0xFF9BE15D)
        val LightGreen = Color(0xFF2E7D32)
    }
    object Midnight {
        val DarkTint = Color(0xFFB48CFF)
        val LightTint = Color(0xFF5B3FA8)
        val DarkGreen = Color(0xFF9BE15D)
        val LightGreen = Color(0xFF2E7D32)
    }

    val AmoledBlack = Color(0xFF000000)
    val AmoledSurface = Color(0xFF0A0A0A)
    val AmoledRaised = Color(0xFF141414)
    val AmoledFill = Color(0xFF1E1E1E)
    val AmoledHighlight = Color(0xFF242424)
    val AmoledSeparator = Color(0xFF2A2A2A)
    val AmoledBar = Color(0xF7000000)
}

fun paletteTint(palette: Palette, dark: Boolean): Color? = when (palette) {
    Palette.THEME -> null
    Palette.OCEAN -> if (dark) PaletteTokens.Ocean.DarkTint else PaletteTokens.Ocean.LightTint
    Palette.FOREST -> if (dark) PaletteTokens.Forest.DarkTint else PaletteTokens.Forest.LightTint
    Palette.BERRY -> if (dark) PaletteTokens.Berry.DarkTint else PaletteTokens.Berry.LightTint
    Palette.MIDNIGHT -> if (dark) PaletteTokens.Midnight.DarkTint else PaletteTokens.Midnight.LightTint
}

fun paletteGreen(palette: Palette, dark: Boolean): Color? = when (palette) {
    Palette.THEME -> null
    Palette.OCEAN -> if (dark) PaletteTokens.Ocean.DarkGreen else PaletteTokens.Ocean.LightGreen
    Palette.FOREST -> if (dark) PaletteTokens.Forest.DarkGreen else PaletteTokens.Forest.LightGreen
    Palette.BERRY -> if (dark) PaletteTokens.Berry.DarkGreen else PaletteTokens.Berry.LightGreen
    Palette.MIDNIGHT -> if (dark) PaletteTokens.Midnight.DarkGreen else PaletteTokens.Midnight.LightGreen
}

fun IosColors.amoled(): IosColors = copy(
    background = PaletteTokens.AmoledBlack,
    cell = PaletteTokens.AmoledSurface,
    cellRaised = PaletteTokens.AmoledRaised,
    fill = PaletteTokens.AmoledFill,
    highlight = PaletteTokens.AmoledHighlight,
    separator = PaletteTokens.AmoledSeparator,
    bar = PaletteTokens.AmoledBar,
    barBorder = PaletteTokens.AmoledSeparator,
)
