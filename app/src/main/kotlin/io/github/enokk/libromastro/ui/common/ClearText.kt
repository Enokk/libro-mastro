package io.github.enokk.libromastro.ui.common

import androidx.annotation.StringRes
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.enokk.libromastro.R

/**
 * RB-GEN-04: la "X" a destra di un campo di testo libero, che lo svuota con un tocco.
 * Da passare come icona finale del campo; non c'è (null) quando il campo è vuoto o non si può modificare.
 */
fun clearTextButton(@StringRes label: Int, visible: Boolean, onClear: () -> Unit): (@Composable () -> Unit)? =
    if (!visible) {
        null
    } else {
        {
            IconButton(onClick = onClear) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.svuota_campo, stringResource(label)),
                )
            }
        }
    }
