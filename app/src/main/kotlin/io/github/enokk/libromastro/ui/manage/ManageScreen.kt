package io.github.enokk.libromastro.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.movement.MONTH_START_DAY_DEFAULT
import io.github.enokk.libromastro.movement.MONTH_START_DAY_MAX

/** SCH-NAV-01 — Gestione. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageScreen(
    versionName: String,
    /** RB-TRX-06; null finché la preferenza non è stata letta. */
    monthStartDay: Int?,
    onOpenWallets: () -> Unit,
    onOpenCategories: () -> Unit,
    onMonthStartDayChange: (Int) -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    var dayDialogOpen by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.gestione_titolo)) }) },
        bottomBar = bottomBar,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.portafogli_titolo)) },
                modifier = Modifier.clickable(onClick = onOpenWallets),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.categorie_titolo)) },
                modifier = Modifier.clickable(onClick = onOpenCategories),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.gestione_giorno_inizio)) },
                trailingContent = {
                    if (monthStartDay != null) Text(monthStartDay.toString(), style = MaterialTheme.typography.bodyLarge)
                },
                modifier = Modifier.clickable(enabled = monthStartDay != null) { dayDialogOpen = true },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.gestione_versione)) },
                supportingContent = { Text(versionName) },
            )
        }
    }

    if (dayDialogOpen && monthStartDay != null) {
        MonthStartDayDialog(
            current = monthStartDay,
            onConfirm = { day ->
                dayDialogOpen = false
                onMonthStartDayChange(day)
            },
            onDismiss = { dayDialogOpen = false },
        )
    }
}

private const val DAYS_PER_ROW = 7

/**
 * SCH-NAV-02 — Giorno d'inizio del mese: i giorni da 1 a 28. "Conferma" salva; "Annulla",
 * indietro e il tocco fuori chiudono senza cambiare (RB-NAV-04).
 */
@Composable
private fun MonthStartDayDialog(current: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gestione_giorno_inizio)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.giorno_inizio_spiegazione), style = MaterialTheme.typography.bodyMedium)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    (MONTH_START_DAY_DEFAULT..MONTH_START_DAY_MAX).chunked(DAYS_PER_ROW).forEach { week ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            week.forEach { day ->
                                val chosen = day == selected
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(CircleShape)
                                        .background(if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0f))
                                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { selected = day }),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        day.toString(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text(stringResource(R.string.conferma)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    )
}
