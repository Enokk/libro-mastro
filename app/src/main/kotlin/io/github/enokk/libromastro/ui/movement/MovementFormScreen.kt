package io.github.enokk.libromastro.ui.movement

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.category.Category
import io.github.enokk.libromastro.category.CategoryNode
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.format.formatDate
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.ui.common.Avatar
import io.github.enokk.libromastro.ui.common.clearTextButton
import io.github.enokk.libromastro.ui.common.rememberAfterKeyboard
import java.time.LocalDate

private enum class MovementDialog { DISCARD, DELETE, WALLET, FROM, TO, DATE, ACCRUAL }

private const val DAY_MILLIS = 86_400_000L

/** SCH-TRX-03 — Nuova / modifica transazione (uscite ed entrate). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovementFormScreen(
    viewModel: MovementFormViewModel,
    onClose: () -> Unit,
    /** La transazione salvata, prima di chiudere: la vista la rende visibile. */
    onSaved: (Long) -> Unit = {},
    /** "Nuova categoria" in SCH-CAT-05, con il tipo del movimento in corso. */
    onNewCategory: (CategoryType) -> Unit = {},
    /** Aspetto dei suggerimenti: in prova su una tavola, finché QB non sceglie. */
    suggestionStyle: SuggestionStyle = SuggestionStyle.PLAIN,
) {
    LaunchedEffect(viewModel.closed) {
        if (viewModel.closed) {
            viewModel.savedId?.let(onSaved)
            onClose()
        }
    }

    var dialog by rememberSaveable { mutableStateOf<MovementDialog?>(null) }
    var categorySheetOpen by rememberSaveable { mutableStateOf(false) }

    // RB-NAV-04: indietro con modifiche non salvate chiede conferma; senza, chiude subito.
    val afterKeyboard = rememberAfterKeyboard()
    val goBack = { if (viewModel.isDirty) afterKeyboard { dialog = MovementDialog.DISCARD } else onClose() }
    BackHandler(enabled = viewModel.isDirty) { dialog = MovementDialog.DISCARD }

    val readOnly = viewModel.readOnly

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(titleRes(viewModel)))
                },
                navigationIcon = {
                    IconButton(onClick = goBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.indietro))
                    }
                },
                actions = {
                    if (!readOnly) {
                        TextButton(onClick = viewModel::save, enabled = viewModel.loaded) {
                            Text(stringResource(R.string.salva))
                        }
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
            if (readOnly) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        stringResource(R.string.transazione_sola_lettura),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }

            TypeChoice(viewModel)

            // Importo (RB-TRX-01): numero grande; in una nuova transazione la tastiera è già aperta.
            val amountFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (viewModel.isNew && viewModel.amountText.isEmpty()) amountFocus.requestFocus() }
            OutlinedTextField(
                value = viewModel.amountText,
                onValueChange = viewModel::onAmountChange,
                label = { Text(stringResource(R.string.campo_importo)) },
                placeholder = { Text("0,00", style = MaterialTheme.typography.headlineMedium) },
                suffix = { Text("€", style = MaterialTheme.typography.headlineMedium) },
                textStyle = MaterialTheme.typography.headlineMedium,
                isError = viewModel.amountError,
                supportingText = if (viewModel.amountError) {
                    { Text(stringResource(R.string.errore_importo)) }
                } else {
                    null
                },
                singleLine = true,
                readOnly = readOnly,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().focusRequester(amountFocus),
            )

            // Descrizione, con i suggerimenti sotto il campo (RB-TRX-09).
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = viewModel.description,
                    onValueChange = viewModel::onDescriptionChange,
                    label = { Text(stringResource(R.string.campo_descrizione)) },
                    trailingIcon = clearTextButton(R.string.campo_descrizione, viewModel.description.isNotEmpty() && !readOnly) {
                        viewModel.onDescriptionChange("")
                    },
                    singleLine = true,
                    readOnly = readOnly,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (viewModel.suggestions.isNotEmpty()) {
                    Suggestions(
                        rows = viewModel.suggestions.map { suggestion ->
                            val category = viewModel.categoryOf(suggestion.categoryId)
                            SuggestionRow(suggestion.description, suggestion.categoryLabel) { size ->
                                if (category != null) Avatar(category.name, category.icon, category.colorId, size = size)
                            }
                        },
                        style = suggestionStyle,
                        onChoose = { index -> viewModel.onSuggestionChosen(viewModel.suggestions[index]) },
                    )
                }
                if (viewModel.transferSuggestions.isNotEmpty()) {
                    Suggestions(
                        rows = viewModel.transferSuggestions.map { suggestion ->
                            SuggestionRow(suggestion.description, suggestion.walletsLabel) { size -> TransferAvatar(size) }
                        },
                        style = suggestionStyle,
                        onChoose = { index -> viewModel.onTransferSuggestionChosen(viewModel.transferSuggestions[index]) },
                    )
                }
            }

            if (viewModel.isTransfer) {
                PickerField(
                    label = stringResource(R.string.campo_da),
                    value = viewModel.fromWallet?.name.orEmpty(),
                    error = if (viewModel.fromError) stringResource(R.string.errore_origine) else null,
                    enabled = !readOnly,
                    onClick = { afterKeyboard { dialog = MovementDialog.FROM } },
                )
                PickerField(
                    label = stringResource(R.string.campo_a),
                    value = viewModel.toWallet?.name.orEmpty(),
                    error = if (viewModel.toError) stringResource(R.string.errore_destinazione) else null,
                    enabled = !readOnly,
                    onClick = { afterKeyboard { dialog = MovementDialog.TO } },
                )
            } else {
                PickerField(
                    label = stringResource(R.string.campo_categoria),
                    value = viewModel.categoryName.orEmpty(),
                    error = if (viewModel.categoryError) stringResource(R.string.errore_categoria) else null,
                    enabled = !readOnly,
                    onClick = { afterKeyboard { categorySheetOpen = true } },
                )
                PickerField(
                    label = stringResource(R.string.campo_portafoglio),
                    value = viewModel.wallet?.name.orEmpty(),
                    error = if (viewModel.walletError) stringResource(R.string.errore_portafoglio) else null,
                    enabled = !readOnly,
                    onClick = { afterKeyboard { dialog = MovementDialog.WALLET } },
                )
            }

            PickerField(
                label = stringResource(R.string.campo_data),
                value = formatDate(viewModel.date),
                hint = if (viewModel.isFuture) stringResource(R.string.data_futura) else null,
                enabled = !readOnly,
                onClick = { afterKeyboard { dialog = MovementDialog.DATE } },
            )

            // Competenza, solo per un rimborso (DF 7.3, RB-RMB-03).
            viewModel.accrualDate?.let { accrual ->
                PickerField(
                    label = stringResource(R.string.campo_competenza),
                    value = formatDate(accrual),
                    hint = stringResource(R.string.competenza_spiegazione),
                    enabled = !readOnly,
                    onClick = { afterKeyboard { dialog = MovementDialog.ACCRUAL } },
                )
            }

            OutlinedTextField(
                value = viewModel.note,
                onValueChange = viewModel::onNoteChange,
                label = { Text(stringResource(R.string.campo_nota)) },
                trailingIcon = clearTextButton(R.string.campo_nota, viewModel.note.isNotEmpty() && !readOnly) { viewModel.onNoteChange("") },
                minLines = 2,
                readOnly = readOnly,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            if (!viewModel.isNew && !readOnly) {
                OutlinedButton(
                    onClick = { afterKeyboard { dialog = MovementDialog.DELETE } },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.cancella)) }
            }
        }
    }

    if (categorySheetOpen) {
        CategoryPickerSheet(
            type = viewModel.categoryType,
            tree = viewModel.categoryTree,
            onChoose = { id ->
                categorySheetOpen = false
                viewModel.onCategoryChosen(id)
            },
            onNewCategory = {
                categorySheetOpen = false
                onNewCategory(viewModel.categoryType)
            },
            onDismiss = { categorySheetOpen = false },
        )
    }

    val close = { dialog = null }
    when (dialog) {
        MovementDialog.DISCARD -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.scartare_titolo)) },
            confirmButton = { TextButton(onClick = { close(); onClose() }) { Text(stringResource(R.string.scarta)) } },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.annulla)) } },
        )
        MovementDialog.DELETE -> AlertDialog(
            onDismissRequest = close,
            title = {
                Text(
                    stringResource(
                        when {
                            viewModel.isTransfer -> R.string.trasferimento_cancella_titolo
                            viewModel.isRefund -> R.string.rimborso_cancella_titolo
                            else -> R.string.transazione_cancella_titolo
                        },
                    ),
                )
            },
            text = { Text(stringResource(R.string.cancellazione_definitiva)) },
            confirmButton = {
                TextButton(onClick = { close(); viewModel.delete() }) { Text(stringResource(R.string.cancella)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.annulla)) } },
        )
        MovementDialog.WALLET -> WalletPickerDialog(
            wallets = viewModel.selectableWallets,
            selectedId = viewModel.walletId,
            showBalances = false,
            onChoose = { id -> close(); viewModel.onWalletChosen(id) },
            onDismiss = close,
        )
        MovementDialog.FROM -> WalletPickerDialog(
            wallets = viewModel.selectableWallets,
            selectedId = viewModel.fromWalletId,
            showBalances = false,
            onChoose = { id -> close(); viewModel.onFromWalletChosen(id) },
            onDismiss = close,
        )
        MovementDialog.TO -> WalletPickerDialog(
            wallets = viewModel.selectableWallets,
            selectedId = viewModel.toWalletId,
            showBalances = false,
            onChoose = { id -> close(); viewModel.onToWalletChosen(id) },
            onDismiss = close,
        )
        MovementDialog.DATE -> DayPickerDialog(viewModel.date, onChoose = viewModel::onDateChange, onDismiss = close)
        MovementDialog.ACCRUAL -> DayPickerDialog(
            initial = viewModel.accrualDate ?: viewModel.date,
            onChoose = viewModel::onAccrualDateChange,
            onDismiss = close,
        )
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPickerDialog(initial: LocalDate, onChoose: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.toEpochDay() * DAY_MILLIS)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let { onChoose(LocalDate.ofEpochDay(it / DAY_MILLIS)) }
                    onDismiss()
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    ) { DatePicker(state = pickerState) }
}

/**
 * Un campo che non si scrive ma apre una scelta. A parlare con i lettori di schermo è lo strato
 * sopra il campo, che dice etichetta e valore.
 */
@Composable
private fun PickerField(
    label: String,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    error: String? = null,
    hint: String? = null,
) {
    val message = error ?: hint
    Box {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            isError = error != null,
            supportingText = message?.let { { Text(it) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().then(if (enabled) Modifier.clearAndSetSemantics {} else Modifier),
        )
        if (enabled) {
            val description = listOfNotNull("$label: ${value.ifEmpty { "—" }}", message).joinToString(". ")
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(role = Role.Button, onClick = onClick)
                    .semantics { contentDescription = description },
            )
        }
    }
}

/** Come si presenta un suggerimento. Le varianti oltre [PLAIN] sono in prova: quelle scartate vanno tolte. */
enum class SuggestionStyle {
    /** Com'è nella 0.7.1: "descrizione · categoria" su una riga. */
    PLAIN,

    /** Cerchio della categoria, descrizione sopra e categoria sotto. */
    TWO_LINES,

    /** Una riga: descrizione a sinistra, categoria in grigio a destra. */
    DETAIL_RIGHT,

    /** Una riga: cerchio piccolo della categoria e descrizione; il nome della categoria non è scritto. */
    AVATAR_ONLY,
}

/** Un suggerimento da mostrare: la descrizione, la categoria (o i portafogli di un trasferimento) e il suo cerchio. */
private class SuggestionRow(val description: String, val detail: String?, val avatar: @Composable (Dp) -> Unit)

/** RB-TRX-09, RB-TRF-11: fino a 5 suggerimenti sotto il campo Descrizione. */
@Composable
private fun Suggestions(rows: List<SuggestionRow>, style: SuggestionStyle, onChoose: (Int) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                // Chi usa la lettura dello schermo sente sempre "descrizione · categoria", qualunque sia l'aspetto.
                val spoken = listOfNotNull(row.description, row.detail).joinToString(" · ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onChoose(index) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = if (style == SuggestionStyle.TWO_LINES) 8.dp else 12.dp)
                        .clearAndSetSemantics { text = AnnotatedString(spoken) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (style) {
                        SuggestionStyle.PLAIN -> SuggestionText(spoken, Modifier.weight(1f))
                        SuggestionStyle.TWO_LINES -> {
                            row.avatar(36.dp)
                            Column(Modifier.weight(1f)) {
                                SuggestionText(row.description)
                                if (row.detail != null) SuggestionDetail(row.detail)
                            }
                        }
                        SuggestionStyle.DETAIL_RIGHT -> {
                            SuggestionText(row.description, Modifier.weight(1f))
                            if (row.detail != null) SuggestionDetail(row.detail, Modifier.widthIn(max = 160.dp))
                        }
                        SuggestionStyle.AVATAR_ONLY -> {
                            row.avatar(28.dp)
                            SuggestionText(row.description, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionText(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun SuggestionDetail(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** SCH-CAT-05 — Scelta della categoria per una transazione. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryPickerSheet(
    type: CategoryType,
    tree: List<CategoryNode>,
    onChoose: (Long) -> Unit,
    onNewCategory: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth()) {
            if (tree.isEmpty()) {
                item {
                    Text(
                        stringResource(
                            if (type == CategoryType.EXPENSE) R.string.categorie_vuoto_uscita else R.string.categorie_vuoto_entrata,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                }
            } else {
                tree.forEach { node ->
                    item(key = node.main.id) {
                        CategoryChoiceRow(node.main, indented = false, onClick = { onChoose(node.main.id) })
                    }
                    items(node.children, key = { it.id }) { child ->
                        CategoryChoiceRow(child, indented = true, onClick = { onChoose(child.id) })
                    }
                }
            }
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onNewCategory)
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.categoria_nuova),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryChoiceRow(category: Category, indented: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(start = if (indented) 44.dp else 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(category.name, category.icon, category.colorId, size = if (indented) 32.dp else 40.dp)
        Text(category.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun titleRes(viewModel: MovementFormViewModel): Int = when {
    viewModel.isTransfer -> if (viewModel.isNew) R.string.trasferimento_nuovo else R.string.trasferimento_modifica
    viewModel.isRefund -> if (viewModel.isNew) R.string.rimborso_nuovo else R.string.rimborso_modifica
    else -> if (viewModel.isNew) R.string.transazione_nuova else R.string.transazione_modifica
}

/**
 * Tipo, in cima al modulo (D-TRX-04, §6.3, §7.3): Uscita, Entrata, Rimborso, Trasferimento. Le voci
 * sono larghe in proporzione alla loro scritta, così stanno tutte e quattro su una riga.
 */
@Composable
private fun TypeChoice(viewModel: MovementFormViewModel) {
    val options = listOf(
        MovementType.EXPENSE to R.string.tipo_uscita,
        MovementType.INCOME to R.string.tipo_entrata,
        MovementType.REFUND to R.string.tipo_rimborso,
        MovementType.TRANSFER to R.string.tipo_trasferimento,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (type, label) ->
                val text = stringResource(label)
                SegmentedButton(
                    modifier = Modifier.weight(text.length + 3f),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    selected = viewModel.type == type,
                    onClick = { viewModel.onTypeChange(type) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    enabled = !viewModel.readOnly && (type != MovementType.TRANSFER || viewModel.transferAvailable),
                    icon = {},
                    label = { Text(text, maxLines = 1, softWrap = false) },
                )
            }
        }
        if (!viewModel.transferAvailable) {
            Text(
                stringResource(R.string.trasferimento_servono_due),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
