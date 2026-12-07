package io.github.enokk.libromastro.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.format.formatAmount
import io.github.enokk.libromastro.ui.catalog.ColorCatalog
import io.github.enokk.libromastro.ui.catalog.IconCatalog
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.wallet.initials

/**
 * Il cerchio di un portafoglio o di una categoria: icona bianca sul colore scelto oppure,
 * senza icona, le iniziali del nome (RB-WAL-03). È decorativo: il nome è sempre scritto accanto.
 */
@Composable
fun Avatar(name: String, iconKey: String?, colorId: Int, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val icon = IconCatalog.find(iconKey)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(ColorCatalog.find(colorId).color)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon.drawable),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.58f),
            )
        } else {
            // Le iniziali seguono la grandezza del cerchio, non quella del testo del telefono:
            // devono restare dentro il cerchio. Anche l'altezza della riga e la spaziatura tra le lettere
            // seguono il cerchio: con quelle del testo normale, in un cerchio piccolo le iniziali finivano
            // in basso e a sinistra.
            val fontSize = with(LocalDensity.current) { (size * 0.38f).toSp() }
            Text(
                text = initials(name),
                color = Color.White,
                style = LocalTextStyle.current.merge(TextStyle(
                        fontSize = fontSize,
                        fontWeight = FontWeight.Medium,
                        lineHeight = fontSize,
                        letterSpacing = 0.sp,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                    )),
                maxLines = 1,
            )
        }
    }
}

/**
 * Un saldo: negativo con il segno meno e in rosso, altrimenti nel colore normale (RB-WAL-10).
 * Con [hideable] è uno dei saldi che l'occhio nasconde (RB-NAS-01): se gli importi sono nascosti,
 * al suo posto ci sono cinque pallini grigi, senza segno (RB-NAS-03).
 */
@Composable
fun BalanceText(
    cents: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    hideable: Boolean = false,
) {
    if (hideable && LocalAmountsVisibility.current.hidden) {
        val spoken = stringResource(R.string.importo_nascosto)
        Text(
            text = HIDDEN_AMOUNT,
            modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        return
    }
    Text(
        text = formatAmount(cents),
        modifier = modifier,
        style = style,
        color = if (cents < 0) LibroMastroTheme.movementColors.expense else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
    )
}
