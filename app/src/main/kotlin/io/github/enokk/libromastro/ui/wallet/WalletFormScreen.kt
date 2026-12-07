package io.github.enokk.libromastro.ui.wallet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.ui.common.Avatar
import io.github.enokk.libromastro.ui.common.clearTextButton
import io.github.enokk.libromastro.ui.common.rememberAfterKeyboard
import io.github.enokk.libromastro.wallet.SaveWalletResult

private enum class FormDialog { DISCARD, DISCARD_FOR_MOVEMENTS, DELETE, ARCHIVE, ARCHIVE_DIRTY, REACTIVATE_DIRTY }

/** SCH-WAL-03 — Nuovo / modifica portafoglio. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletFormScreen(
    viewModel: WalletFormViewModel,
    onClose: () -> Unit,
    /** "Vedi movimenti" di un portafoglio archiviato (SCH-WAL-06). */
    onOpenMovements: (Long) -> Unit = {},
) {
    LaunchedEffect(viewModel.closed) { if (viewModel.closed) onClose() }

    var dialog by rememberSaveable { mutableStateOf<FormDialog?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    // RB-NAV-04: indietro con modifiche non salvate chiede conferma; senza, chiude subito.
    val afterKeyboard = rememberAfterKeyboard()
    val goBack = { if (viewModel.isDirty) afterKeyboard { dialog = FormDialog.DISCARD } else onClose() }
    BackHandler(enabled = viewModel.isDirty) { dialog = FormDialog.DISCARD }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (viewModel.isNew) R.string.portafogli_nuovo else R.string.portafoglio_modifica))
                },
                navigationIcon = {
                    IconButton(onClick = goBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.indietro))
                    }
                },
                actions = {
                    TextButton(onClick = viewModel::save, enabled = viewModel.loaded) {
                        Text(stringResource(R.string.salva))
                    }
                },
            )
        },
    ) { padding ->
        if (!viewModel.loaded) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val pickerLabel = stringResource(R.string.portafoglio_icona_colore)
            Avatar(
                name = viewModel.name,
                iconKey = viewModel.icon,
                colorId = viewModel.colorId,
                size = 72.dp,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = pickerLabel) { afterKeyboard { pickerOpen = true } }
                    .semantics { contentDescription = pickerLabel },
            )

            OutlinedTextField(
                value = viewModel.name,
                onValueChange = viewModel::onNameChange,
                label = { Text(stringResource(R.string.campo_nome)) },
                trailingIcon = clearTextButton(R.string.campo_nome, viewModel.name.isNotEmpty()) { viewModel.onNameChange("") },
                isError = viewModel.nameError != null,
                supportingText = viewModel.nameError?.let { error ->
                    {
                        Text(
                            stringResource(
                                if (error == SaveWalletResult.NAME_EMPTY) R.string.errore_nome_vuoto
                                else R.string.errore_portafoglio_doppio,
                            ),
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Scelta del segno (RB-WAL-07). Per un archiviato il saldo iniziale non si modifica.
                val positiveLabel = stringResource(R.string.segno_positivo)
                val negativeLabel = stringResource(R.string.segno_negativo)
                // Il campo accanto ha 8dp in alto per la sua etichetta: così restano allineati.
                SingleChoiceSegmentedButtonRow(Modifier.padding(top = 8.dp)) {
                    SegmentedButton(
                        selected = !viewModel.negative,
                        onClick = { viewModel.onNegativeChange(false) },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        enabled = !viewModel.archived,
                        icon = {},
                        label = { Text("+", Modifier.semantics { contentDescription = positiveLabel }) },
                    )
                    SegmentedButton(
                        selected = viewModel.negative,
                        onClick = { viewModel.onNegativeChange(true) },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        enabled = !viewModel.archived,
                        icon = {},
                        label = { Text("−", Modifier.semantics { contentDescription = negativeLabel }) },
                    )
                }
                OutlinedTextField(
                    value = viewModel.amountText,
                    onValueChange = viewModel::onAmountChange,
                    label = { Text(stringResource(R.string.campo_saldo_iniziale)) },
                    placeholder = { Text("0,00") },
                    suffix = { Text("€") },
                    enabled = !viewModel.archived,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(
                        value = viewModel.countsInTotal,
                        role = Role.Switch,
                        onValueChange = viewModel::onCountsInTotalChange,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.campo_conta_nel_totale), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = viewModel.countsInTotal, onCheckedChange = null)
            }

            OutlinedTextField(
                value = viewModel.note,
                onValueChange = viewModel::onNoteChange,
                label = { Text(stringResource(R.string.campo_nota)) },
                trailingIcon = clearTextButton(R.string.campo_nota, viewModel.note.isNotEmpty()) { viewModel.onNoteChange("") },
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            // RB-WAL-06: Archivia e Cancella non compaiono mai insieme.
            when {
                viewModel.isNew -> Unit
                viewModel.archived -> {
                    OutlinedButton(
                        onClick = { if (viewModel.isDirty) afterKeyboard { dialog = FormDialog.REACTIVATE_DIRTY } else viewModel.reactivate(false) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.riattiva)) }
                    // Con modifiche non salvate chiede di scartarle, come Indietro.
                    OutlinedButton(
                        onClick = {
                            if (viewModel.isDirty) afterKeyboard { dialog = FormDialog.DISCARD_FOR_MOVEMENTS }
                            else viewModel.id?.let(onOpenMovements)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.vedi_movimenti)) }
                }
                viewModel.hasMovements -> OutlinedButton(
                    onClick = { afterKeyboard { dialog = if (viewModel.isDirty) FormDialog.ARCHIVE_DIRTY else FormDialog.ARCHIVE } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.archivia)) }
                else -> OutlinedButton(
                    onClick = { afterKeyboard { dialog = FormDialog.DELETE } },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.cancella)) }
            }
        }
    }

    if (pickerOpen) {
        IconColorSheet(
            name = viewModel.name,
            initialIcon = viewModel.icon,
            initialColorId = viewModel.colorId,
            onDone = { icon, colorId ->
                viewModel.onIconAndColorChosen(icon, colorId)
                pickerOpen = false
            },
            onDismiss = { pickerOpen = false },
        )
    }

    val close = { dialog = null }
    when (dialog) {
        FormDialog.DISCARD -> ConfirmDialog(
            title = stringResource(R.string.scartare_titolo),
            confirm = stringResource(R.string.scarta),
            onConfirm = { close(); onClose() },
            onDismiss = close,
        )
        FormDialog.DISCARD_FOR_MOVEMENTS -> ConfirmDialog(
            title = stringResource(R.string.scartare_titolo),
            confirm = stringResource(R.string.scarta),
            onConfirm = {
                close()
                viewModel.discardChanges()
                viewModel.id?.let(onOpenMovements)
            },
            onDismiss = close,
        )
        FormDialog.DELETE -> ConfirmDialog(
            title = stringResource(R.string.portafoglio_cancella_titolo),
            text = stringResource(R.string.cancellazione_definitiva),
            confirm = stringResource(R.string.cancella),
            onConfirm = { close(); viewModel.delete() },
            onDismiss = close,
        )
        FormDialog.ARCHIVE -> ConfirmDialog(
            title = stringResource(R.string.portafoglio_archivia_titolo),
            text = stringResource(R.string.portafoglio_archivia_effetti),
            confirm = stringResource(R.string.archivia),
            onConfirm = { close(); viewModel.archive(false) },
            onDismiss = close,
        )
        FormDialog.ARCHIVE_DIRTY -> ThreeChoiceDialog(
            text = stringResource(R.string.portafoglio_archivia_effetti),
            saveAndDo = stringResource(R.string.salva_e_archivia),
            doWithoutSaving = stringResource(R.string.archivia_senza_salvare),
            onSaveAndDo = { close(); viewModel.archive(true) },
            onDoWithoutSaving = { close(); viewModel.archive(false) },
            onDismiss = close,
        )
        FormDialog.REACTIVATE_DIRTY -> ThreeChoiceDialog(
            text = null,
            saveAndDo = stringResource(R.string.salva_e_riattiva),
            doWithoutSaving = stringResource(R.string.riattiva_senza_salvare),
            onSaveAndDo = { close(); viewModel.reactivate(true) },
            onDoWithoutSaving = { close(); viewModel.reactivate(false) },
            onDismiss = close,
        )
        null -> Unit
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    text: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    )
}

/** Archivia o Riattiva con modifiche non salvate: tre scelte (SCH-WAL-03). */
@Composable
private fun ThreeChoiceDialog(
    text: String?,
    saveAndDo: String,
    doWithoutSaving: String,
    onSaveAndDo: () -> Unit,
    onDoWithoutSaving: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.modifiche_non_salvate)) },
        text = text?.let { { Text(it) } },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onSaveAndDo) { Text(saveAndDo) }
                TextButton(onClick = onDoWithoutSaving) { Text(doWithoutSaving) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) }
            }
        },
    )
}
