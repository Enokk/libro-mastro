package io.github.enokk.libromastro.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R

/**
 * DF §13, RB-NAS-02: l'unico interruttore degli importi nascosti, uguale per tutta l'app.
 * [hidden] dice se saldi e totale vanno sostituiti dai pallini; [toggle] è il tocco sull'occhio.
 */
class AmountsVisibility(val hidden: Boolean, val toggle: () -> Unit)

val LocalAmountsVisibility = staticCompositionLocalOf { AmountsVisibility(hidden = false, toggle = {}) }

/** RB-NAS-03: ciò che si legge al posto di un saldo nascosto; i pallini sono sempre cinque. */
const val HIDDEN_AMOUNT = "••••• €"

/** DF §13.2: l'occhio accanto all'importo in evidenza. Aperto con gli importi visibili, barrato con gli importi nascosti. */
@Composable
fun EyeButton(modifier: Modifier = Modifier) {
    val visibility = LocalAmountsVisibility.current
    IconButton(onClick = visibility.toggle, modifier = modifier) {
        Icon(
            painterResource(if (visibility.hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
            contentDescription = stringResource(if (visibility.hidden) R.string.importi_mostra else R.string.importi_nascondi),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** L'importo in evidenza di una schermata, con l'occhio subito a destra (RB-NAS-04). */
@Composable
fun BalanceWithEye(cents: Long, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BalanceText(cents, style = style, hideable = true)
        EyeButton()
    }
}
