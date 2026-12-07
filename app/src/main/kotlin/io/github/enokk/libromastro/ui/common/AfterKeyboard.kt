package io.github.enokk.libromastro.ui.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Oltre questo tempo l'azione parte comunque, anche se la tastiera non ha finito di chiudersi. */
private const val KEYBOARD_WAIT_MILLIS = 600L

/**
 * Per aprire un pannello o una finestra da un modulo: se la tastiera è aperta la chiude, e solo
 * quando è scesa esegue l'azione. Senza, il pannello nasce sopra la tastiera e si sposta più volte
 * mentre questa si chiude. Con la tastiera già chiusa l'azione parte subito.
 */
@Composable
fun rememberAfterKeyboard(): (action: () -> Unit) -> Unit {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val keyboardOpen = rememberUpdatedState(WindowInsets.ime.getBottom(LocalDensity.current) > 0)
    return remember(focusManager, keyboard, scope) {
        { action ->
            if (!keyboardOpen.value) {
                action()
            } else {
                // Tolto il fuoco dal campo, la tastiera non torna su quando il pannello si chiude.
                focusManager.clearFocus()
                keyboard?.hide()
                scope.launch {
                    withTimeoutOrNull(KEYBOARD_WAIT_MILLIS) { snapshotFlow { keyboardOpen.value }.first { !it } }
                    action()
                }
            }
        }
    }
}
