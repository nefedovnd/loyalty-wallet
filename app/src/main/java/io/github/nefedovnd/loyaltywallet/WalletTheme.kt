package io.github.nefedovnd.loyaltywallet

import android.content.SharedPreferences
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

internal enum class ThemePalette(val label: String) {
    PURPLE("Фиолетовая"), BLUE("Синяя"),
}

internal const val WalletPreferencesFile = "wallet-settings"

internal fun SharedPreferences.readThemeMode(): ThemeMode =
    ThemeMode.entries.firstOrNull { it.name == getString("theme_mode", null) } ?: ThemeMode.SYSTEM

internal fun SharedPreferences.readThemePalette(): ThemePalette =
    ThemePalette.entries.firstOrNull { it.name == getString("theme_palette", null) } ?: ThemePalette.PURPLE

internal val LocalWalletPalette = staticCompositionLocalOf { ThemePalette.PURPLE }

private val PurpleLight = lightColorScheme(
    primary = Color(0xFF5C408E), onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF2C174D),
    secondary = Color(0xFF256653), secondaryContainer = Color(0xFFBCEED9), onSecondaryContainer = Color(0xFF15392F),
    tertiary = Color(0xFF875063), tertiaryContainer = Color(0xFFFFDBE6), onTertiaryContainer = Color(0xFF402031),
    background = Color(0xFFFAF8FF), onBackground = Color(0xFF211B2C),
    surface = Color(0xFFFAF8FF), onSurface = Color(0xFF211B2C),
    surfaceVariant = Color(0xFFE9E2EF), onSurfaceVariant = Color(0xFF4F4759),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F0FC),
    surfaceContainer = Color(0xFFF0EAF8), surfaceContainerHigh = Color(0xFFEAE3F3),
    outline = Color(0xFF82778D), outlineVariant = Color(0xFFD8CFE2),
)

private val PurpleDark = darkColorScheme(
    primary = Color(0xFFD6BEFF), onPrimary = Color(0xFF362352),
    primaryContainer = Color(0xFF513879), onPrimaryContainer = Color(0xFFF2E6FF),
    secondary = Color(0xFFACE6D0), secondaryContainer = Color(0xFF204D40), onSecondaryContainer = Color(0xFFBCEED9),
    tertiary = Color(0xFFECB8CA), tertiaryContainer = Color(0xFF603747), onTertiaryContainer = Color(0xFFFFDBE6),
    background = Color(0xFF15111D), surface = Color(0xFF15111D), onSurface = Color(0xFFEDE5F5),
    onBackground = Color(0xFFEDE5F5), surfaceVariant = Color(0xFF483F53), onSurfaceVariant = Color(0xFFD8CDE3),
    surfaceContainerLowest = Color(0xFF100D18), surfaceContainerLow = Color(0xFF201929),
    surfaceContainer = Color(0xFF241D2E), surfaceContainerHigh = Color(0xFF30263F),
    outline = Color(0xFFA194AF), outlineVariant = Color(0xFF4C4256),
)

private val BlueLight = lightColorScheme(
    primary = Color(0xFF0B57D0), onPrimary = Color.White,
    primaryContainer = Color(0xFFD7E3FF), onPrimaryContainer = Color(0xFF001B3F),
    inversePrimary = Color(0xFFA8C7FA), surfaceTint = Color(0xFF0B57D0),
    secondary = Color(0xFF24599B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E4FD), onSecondaryContainer = Color(0xFF0B3664),
    tertiary = Color(0xFF52617A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE4F5), onTertiaryContainer = Color(0xFF1E2B41),
    background = Color.White, onBackground = Color(0xFF171B23),
    surface = Color.White, onSurface = Color(0xFF171B23),
    surfaceVariant = Color(0xFFE1E7F1), onSurfaceVariant = Color(0xFF424754),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F6FC),
    surfaceContainer = Color(0xFFECF1FA), surfaceContainerHigh = Color(0xFFE5EAF3),
    surfaceContainerHighest = Color(0xFFDFE5EF), surfaceBright = Color.White, surfaceDim = Color(0xFFD8DDE7),
    inverseSurface = Color(0xFF2C313A), inverseOnSurface = Color(0xFFE2E5EE),
    outline = Color(0xFF777D8D), outlineVariant = Color(0xFFC1C8D7),
)

private val BlueDark = darkColorScheme(
    primary = Color(0xFFA8C7FA), onPrimary = Color(0xFF082F67),
    primaryContainer = Color(0xFF1F4175), onPrimaryContainer = Color(0xFFD7E3FF),
    inversePrimary = Color(0xFF0B57D0), surfaceTint = Color(0xFFA8C7FA),
    secondary = Color(0xFFACC9F5), onSecondary = Color(0xFF123353),
    secondaryContainer = Color(0xFF233F63), onSecondaryContainer = Color(0xFFD5E4FD),
    tertiary = Color(0xFFBBC8E2), onTertiary = Color(0xFF26334A),
    tertiaryContainer = Color(0xFF3B4860), onTertiaryContainer = Color(0xFFDCE4F5),
    background = Color(0xFF111318), onBackground = Color(0xFFE2E5EE),
    surface = Color(0xFF111318), onSurface = Color(0xFFE2E5EE),
    surfaceVariant = Color(0xFF414753), onSurfaceVariant = Color(0xFFC2C8D5),
    surfaceContainerLowest = Color(0xFF0D0F14), surfaceContainerLow = Color(0xFF1A1E27),
    surfaceContainer = Color(0xFF212633), surfaceContainerHigh = Color(0xFF2A3040),
    surfaceContainerHighest = Color(0xFF343A49), surfaceBright = Color(0xFF393F4A), surfaceDim = Color(0xFF111318),
    inverseSurface = Color(0xFFE2E5EE), inverseOnSurface = Color(0xFF2C313A),
    outline = Color(0xFF8A91A0), outlineVariant = Color(0xFF414753),
)

internal fun ThemePalette.colors(dark: Boolean) = when (this) {
    ThemePalette.PURPLE -> if (dark) PurpleDark else PurpleLight
    ThemePalette.BLUE -> if (dark) BlueDark else BlueLight
}

@Composable
internal fun WalletTheme(palette: ThemePalette, dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalWalletPalette provides palette) {
        MaterialTheme(colorScheme = palette.colors(dark), content = content)
    }
}
