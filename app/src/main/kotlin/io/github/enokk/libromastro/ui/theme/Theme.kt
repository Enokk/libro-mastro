package io.github.enokk.libromastro.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Palette "Inchiostro", scelta da QB sulla tavola visiva della tappa B1 (2026-12-06).
 * D-GEN-05: chiaro o scuro come il telefono, colori propri e uguali per tutti
 * (mai i colori dinamici presi dallo sfondo).
 */

private val LightColors = lightColorScheme(
    primary = Color(0xFF2F4A8A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCD6F0),
    onPrimaryContainer = Color(0xFF12264F),
    inversePrimary = Color(0xFFA9BEF5),
    secondary = Color(0xFF4A5878),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCD6F0),
    onSecondaryContainer = Color(0xFF12264F),
    tertiary = Color(0xFF1668A8),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCFE5F7),
    onTertiaryContainer = Color(0xFF062F4F),
    background = Color(0xFFF7F8FB),
    onBackground = Color(0xFF171A22),
    surface = Color(0xFFF7F8FB),
    onSurface = Color(0xFF171A22),
    surfaceVariant = Color(0xFFE7EAF3),
    onSurfaceVariant = Color(0xFF5A6070),
    surfaceTint = Color(0xFF2F4A8A),
    inverseSurface = Color(0xFF2B2F3A),
    inverseOnSurface = Color(0xFFEFF1F7),
    outline = Color(0xFF777D8C),
    outlineVariant = Color(0xFFC6CBD8),
    surfaceBright = Color(0xFFF7F8FB),
    surfaceDim = Color(0xFFD6DAE5),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F3F8),
    surfaceContainer = Color(0xFFE7EAF3),
    surfaceContainerHigh = Color(0xFFE1E5EF),
    surfaceContainerHighest = Color(0xFFDADFEA),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9BEF5),
    onPrimary = Color(0xFF10224F),
    primaryContainer = Color(0xFF33466F),
    onPrimaryContainer = Color(0xFFDCE5FF),
    inversePrimary = Color(0xFF2F4A8A),
    secondary = Color(0xFFB7C3E0),
    onSecondary = Color(0xFF1F2B47),
    secondaryContainer = Color(0xFF33466F),
    onSecondaryContainer = Color(0xFFDCE5FF),
    tertiary = Color(0xFF8CC6F2),
    onTertiary = Color(0xFF05304F),
    tertiaryContainer = Color(0xFF1B4A6E),
    onTertiaryContainer = Color(0xFFCFE5F7),
    background = Color(0xFF10131B),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF10131B),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF1B202C),
    onSurfaceVariant = Color(0xFF9399A8),
    surfaceTint = Color(0xFFA9BEF5),
    inverseSurface = Color(0xFFE6E8EF),
    inverseOnSurface = Color(0xFF2B2F3A),
    outline = Color(0xFF8A90A0),
    outlineVariant = Color(0xFF3A4050),
    surfaceBright = Color(0xFF353B4A),
    surfaceDim = Color(0xFF10131B),
    surfaceContainerLowest = Color(0xFF0B0E14),
    surfaceContainerLow = Color(0xFF161A24),
    surfaceContainer = Color(0xFF1B202C),
    surfaceContainerHigh = Color(0xFF232937),
    surfaceContainerHighest = Color(0xFF2C3342),
)

/** Colori dei movimenti, che Material 3 non prevede. */
@Immutable
data class MovementColors(
    /** Entrate, rimborsi e netti positivi: verde. */
    val income: Color,
    /** Uscite, saldi e netti negativi: rosso (RB-WAL-10). */
    val expense: Color,
    /** Trasferimenti: il terzo colore dedicato (D-TRF-04), azzurro. */
    val transfer: Color,
    /** Importo dei movimenti futuri: grigio (§5.3). */
    val future: Color,
)

private val LightMovementColors = MovementColors(
    income = Color(0xFF1B7F3B),
    expense = Color(0xFFC62828),
    transfer = Color(0xFF1668A8),
    future = Color(0xFF5A6070),
)

private val DarkMovementColors = MovementColors(
    income = Color(0xFF6DD58C),
    expense = Color(0xFFFF8A80),
    transfer = Color(0xFF8CC6F2),
    future = Color(0xFF9399A8),
)

private val LocalMovementColors = staticCompositionLocalOf { LightMovementColors }

object LibroMastroTheme {
    val movementColors: MovementColors
        @Composable @ReadOnlyComposable get() = LocalMovementColors.current
}

@Composable
fun LibroMastroTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(
        LocalMovementColors provides if (dark) DarkMovementColors else LightMovementColors,
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            content = content,
        )
    }
}
