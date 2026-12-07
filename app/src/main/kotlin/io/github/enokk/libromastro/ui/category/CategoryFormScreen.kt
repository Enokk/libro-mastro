package io.github.enokk.libromastro.ui.category

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import io.github.enokk.libromastro.category.Category
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.category.SaveCategoryResult
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.ui.common.Avatar
import io.github.enokk.libromastro.ui.common.clearTextButton
import io.github.enokk.libromastro.ui.common.rememberAfterKeyboard
import io.github.enokk.libromastro.ui.wallet.IconColorSheet

private enum class CategoryDialog { DISCARD, DELETE, MOVE_AND_DELETE, PARENT }

/** SCH-CAT-03 — Nuova / modifica categoria. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryFormScreen(viewModel: CategoryFormViewModel, onClose: () -> Unit, onSaved: (Long) -> Unit = {}) {
    LaunchedEffect(viewModel.closed) {
        if (viewModel.closed) {
            viewModel.savedId?.let(onSaved)
            onClose()
        }
    }

    var dialog by rememberSaveable { mutableStateOf<CategoryDialog?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    // RB-NAV-04: indietro con modifiche non salvate chiede conferma; senza, chiude subito.
    val afterKeyboard = rememberAfterKeyboard()
    val goBack = { if (viewModel.isDirty) afterKeyboard { dialog = CategoryDialog.DISCARD } else onClose() }
    BackHandler(enabled = viewModel.isDirty) { dialog = CategoryDialog.DISCARD }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (viewModel.isNew) R.string.categoria_nuova else R.string.categoria_modifica))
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
                isError = viewModel.nameError.isNameError(),
                supportingText = viewModel.nameError.takeIf { it.isNameError() }?.let { error ->
                    {
                        Text(
                            stringResource(
                                if (error == SaveCategoryResult.NAME_EMPTY) R.string.errore_nome_vuoto
                                else R.string.errore_categoria_doppia,
                            ),
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            // Tipo (RB-CAT-03).
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.campo_tipo),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = viewModel.type == CategoryType.EXPENSE,
                        onClick = { viewModel.onTypeChange(CategoryType.EXPENSE) },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        enabled = !viewModel.typeLocked && !viewModel.typeFixed,
                        label = { Text(stringResource(R.string.tipo_uscita)) },
                    )
                    SegmentedButton(
                        selected = viewModel.type == CategoryType.INCOME,
                        onClick = { viewModel.onTypeChange(CategoryType.INCOME) },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        enabled = !viewModel.typeLocked && !viewModel.typeFixed,
                        label = { Text(stringResource(R.string.tipo_entrata)) },
                    )
                }
                if (viewModel.typeLocked) Explanation(stringResource(R.string.tipo_bloccato))
            }

            // Categoria madre (RB-CAT-02): il campo apre l'elenco delle principali dello stesso tipo.
            // Quando si può toccare, a parlare con i lettori di schermo è lo strato sopra il campo.
            val parentValue = viewModel.parentName ?: stringResource(R.string.madre_nessuna)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box {
                    OutlinedTextField(
                        value = parentValue,
                        onValueChange = {},
                        readOnly = true,
                        enabled = !viewModel.parentLocked,
                        label = { Text(stringResource(R.string.campo_madre)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (viewModel.parentLocked) Modifier else Modifier.clearAndSetSemantics {}),
                    )
                    if (!viewModel.parentLocked) {
                        val parentDescription = stringResource(R.string.campo_madre) + ": " + parentValue
                        Box(
                            Modifier
                                .matchParentSize()
                                .clickable(role = Role.Button) { afterKeyboard { dialog = CategoryDialog.PARENT } }
                                .semantics { contentDescription = parentDescription },
                        )
                    }
                }
                if (viewModel.parentLocked) Explanation(stringResource(R.string.madre_bloccata))
            }

            // Cancella (RB-CAT-05): non disponibile finché ci sono sottocategorie.
            if (!viewModel.isNew) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = {
                            afterKeyboard {
                                dialog = if (viewModel.movementCount > 0) CategoryDialog.MOVE_AND_DELETE else CategoryDialog.DELETE
                            }
                        },
                        enabled = viewModel.childCount == 0,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.cancella)) }
                    if (viewModel.childCount > 0) {
                        Explanation(
                            pluralStringResource(
                                R.plurals.categoria_ha_sottocategorie, viewModel.childCount, viewModel.childCount,
                            ),
                        )
                    }
                }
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
        CategoryDialog.DISCARD -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.scartare_titolo)) },
            confirmButton = { TextButton(onClick = { close(); onClose() }) { Text(stringResource(R.string.scarta)) } },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.annulla)) } },
        )
        CategoryDialog.DELETE -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.categoria_cancella_titolo)) },
            text = { Text(stringResource(R.string.cancellazione_definitiva)) },
            confirmButton = {
                TextButton(onClick = { close(); viewModel.delete() }) { Text(stringResource(R.string.cancella)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.annulla)) } },
        )
        CategoryDialog.MOVE_AND_DELETE -> MoveAndDeleteDialog(
            movementCount = viewModel.movementCount,
            type = viewModel.type,
            targets = viewModel.moveTargets,
            onConfirm = { target -> close(); viewModel.delete(target) },
            onDismiss = close,
        )
        CategoryDialog.PARENT -> ParentPickerSheet(
            parents = viewModel.possibleParents,
            selected = viewModel.parentId,
            onChoose = { id -> close(); viewModel.onParentChange(id) },
            onDismiss = close,
        )
        null -> Unit
    }
}

private fun SaveCategoryResult?.isNameError(): Boolean =
    this == SaveCategoryResult.NAME_EMPTY || this == SaveCategoryResult.NAME_DUPLICATE

@Composable
private fun Explanation(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Scelta della categoria madre (SCH-CAT-03): pannello dal basso con "Nessuna" e le categorie principali
 * dello stesso tipo, con icona e colore come nella scelta della categoria di un movimento. Il tocco sceglie
 * e chiude; indietro o il tocco fuori non cambiano nulla (RB-NAV-04).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ParentPickerSheet(
    parents: List<Category>,
    selected: Long?,
    onChoose: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                Text(
                    stringResource(R.string.campo_madre),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item(key = "nessuna") {
                PickRow(stringResource(R.string.madre_nessuna), selected = selected == null, onClick = { onChoose(null) }) {
                    // Nessuna icona: un cerchio vuoto tiene allineati i nomi.
                    Box(Modifier.size(40.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                }
            }
            items(parents, key = { it.id }) { parent ->
                PickRow(parent.name, selected = parent.id == selected, onClick = { onChoose(parent.id) }) {
                    Avatar(parent.name, parent.icon, parent.colorId)
                }
            }
        }
    }
}

/**
 * Una riga a scelta singola con icona e nome, per il pannello della madre e per la finestra di RB-CAT-05.
 * [start] e [end] sono i margini interni; [rounded] arrotonda l'evidenziazione, dentro una finestra.
 */
@Composable
private fun PickRow(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    start: Dp = 16.dp,
    end: Dp = 16.dp,
    rounded: Boolean = false,
    avatar: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(if (rounded) MaterialTheme.shapes.medium else RectangleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            // La scelta attuale è evidenziata, e il segno di spunta non affida l'informazione al solo colore (RQ-09).
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .heightIn(min = 52.dp)
            .padding(start = start, end = end, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        avatar()
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null)
    }
}

/**
 * RB-CAT-05, punto 3: dice quante transazioni ci sono e fa scegliere dove spostarle. Le categorie hanno
 * icona e colore, con le sottocategorie rientrate sotto la madre, come nella scelta della categoria di un movimento.
 */
@Composable
private fun MoveAndDeleteDialog(
    movementCount: Int,
    type: CategoryType,
    targets: List<MoveTarget>,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    if (targets.isEmpty()) {
        val text = if (type == CategoryType.EXPENSE) R.plurals.categoria_sposta_manca_uscita else R.plurals.categoria_sposta_manca_entrata
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.categoria_sposta_titolo)) },
            text = { Text(pluralStringResource(text, movementCount, movementCount)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
        )
        return
    }
    var target by rememberSaveable { mutableStateOf<Long?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.categoria_sposta_titolo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    pluralStringResource(R.plurals.categoria_sposta_testo, movementCount, movementCount),
                    Modifier.padding(bottom = 8.dp),
                )
                targets.forEach { option ->
                    val category = option.category
                    PickRow(
                        category.name,
                        selected = category.id == target,
                        onClick = { target = category.id },
                        start = if (option.indented) 36.dp else 8.dp,
                        end = 8.dp,
                        rounded = true,
                    ) {
                        Avatar(category.name, category.icon, category.colorId, size = if (option.indented) 32.dp else 40.dp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { target?.let(onConfirm) }, enabled = target != null) {
                Text(stringResource(R.string.sposta_e_cancella))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    )
}
