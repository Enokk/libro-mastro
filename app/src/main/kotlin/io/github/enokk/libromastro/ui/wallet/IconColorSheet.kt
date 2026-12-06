package io.github.enokk.libromastro.ui.wallet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.ui.catalog.ColorCatalog
import io.github.enokk.libromastro.ui.catalog.IconCatalog
import io.github.enokk.libromastro.ui.common.Avatar
import io.github.enokk.libromastro.wallet.initials

/**
 * SCH-WAL-05 — Scelta di icona e colore. Ogni tocco aggiorna l'anteprima; "Fatto" riporta la
 * scelta nel modulo; chiudere in altro modo equivale ad "Annulla" (RB-NAV-04).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IconColorSheet(
    name: String,
    initialIcon: String?,
    initialColorId: Int,
    onDone: (icon: String?, colorId: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var icon by rememberSaveable { mutableStateOf(initialIcon) }
    var colorId by rememberSaveable { mutableIntStateOf(initialColorId) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Box(Modifier.fillMaxWidth()) {
                Avatar(name, icon, colorId, Modifier.align(Alignment.Center), size = 72.dp)
                Button(onClick = { onDone(icon, colorId) }, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Text(stringResource(R.string.fatto))
                }
            }

            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionTitle(stringResource(R.string.scelta_colore))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ColorCatalog.colors.forEach { option ->
                        Choice(selected = option.id == colorId, label = option.name, onClick = { colorId = option.id }) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(option.color))
                        }
                    }
                }

                SectionTitle(stringResource(R.string.scelta_icona))
                val noIcon = stringResource(R.string.nessuna_icona)
                IconCatalog.groups.forEachIndexed { groupIndex, group ->
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // La prima voce della griglia è "Nessuna icona", che mostra le iniziali.
                        if (groupIndex == 0) {
                            Choice(selected = icon == null, label = noIcon, onClick = { icon = null }) {
                                IconCircle(colorId) {
                                    Text(initials(name), color = Color.White, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        group.icons.forEach { option ->
                            Choice(selected = option.key == icon, label = option.label, onClick = { icon = option.key }) {
                                IconCircle(colorId) {
                                    Icon(painterResource(option.drawable), null, Modifier.size(22.dp), tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun IconCircle(colorId: Int, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(36.dp).clip(CircleShape).background(ColorCatalog.find(colorId).color),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Una voce da 48dp che si può scegliere; quella scelta ha un anello intorno. */
@Composable
private fun Choice(selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(
                if (selected) Modifier.border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), CircleShape)
                else Modifier,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}
