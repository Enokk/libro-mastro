package io.github.enokk.libromastro.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/*
 * D-GEN-05: chiaro o scuro come il telefono, con una palette propria uguale per tutti
 * (mai i colori dinamici presi dallo sfondo).
 * PROVVISORIO: i colori sono quelli di base di Material 3, in attesa della palette
 * scelta da QB sulla tavola visiva (tappa B1.2).
 */
private val LightColors = lightColorScheme()
private val DarkColors = darkColorScheme()

@Composable
fun LibroMastroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
