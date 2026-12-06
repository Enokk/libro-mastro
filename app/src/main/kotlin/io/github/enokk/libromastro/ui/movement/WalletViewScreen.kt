package io.github.enokk.libromastro.ui.movement

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.format.formatAmount
import io.github.enokk.libromastro.format.formatShortDate
import io.github.enokk.libromastro.movement.MovementItem
import io.github.enokk.libromastro.ui.common.Avatar
import io.github.enokk.libromastro.ui.common.BalanceText
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.wallet.Wallet

/**
 * SCH-TRX-01 — Vista Portafoglio. In questa tappa l'elenco è continuo: le intestazioni dei mesi
 * con il netto arrivano alla tappa B7.
 */
@Composable
fun WalletViewScreen(
    state: WalletViewState?,
    onSelectWallet: (Long) -> Unit,
    onNewMovement: (walletId: Long) -> Unit,
    onOpenMovement: (Long) -> Unit,
    onCreateWallet: () -> Unit,
    onOpenWallets: () -> Unit,
    onLoadMore: () -> Unit,
    /** La transazione appena salvata, da rendere visibile (SCH-TRX-03, "Salva"). */
    showMovementId: Long? = null,
    onMovementShown: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val wallet = state?.wallet

    Scaffold(
        topBar = {
            if (wallet != null) WalletHeader(wallet, onClick = { pickerOpen = true })
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            if (wallet != null) {
                FloatingActionButton(onClick = { onNewMovement(wallet.id) }) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.transazione_nuova))
                }
            }
        },
    ) { padding ->
        when (state?.status) {
            null -> Unit
            WalletViewStatus.NO_WALLETS -> Invitation(
                padding, stringResource(R.string.vista_crea_primo_portafoglio),
                stringResource(R.string.portafogli_nuovo), onCreateWallet,
            )
            WalletViewStatus.ALL_ARCHIVED -> Invitation(
                padding, stringResource(R.string.vista_tutti_archiviati),
                stringResource(R.string.vista_vai_ai_portafogli), onOpenWallets,
            )
            WalletViewStatus.READY ->
                if (state.movements.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.vista_nessun_movimento),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    MovementList(state, padding, onOpenMovement, onLoadMore, showMovementId, onMovementShown)
                }
        }
    }

    if (pickerOpen && state != null) {
        WalletPickerDialog(
            wallets = state.active,
            selectedId = wallet?.id,
            showBalances = true,
            onChoose = { id ->
                pickerOpen = false
                onSelectWallet(id)
            },
            onDismiss = { pickerOpen = false },
        )
    }
}

/** In alto: il portafoglio selezionato con il saldo in evidenza; toccandolo si cambia portafoglio. */
@Composable
private fun WalletHeader(wallet: Wallet, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.vista_cambia_portafoglio), onClick = onClick)
                    .heightIn(min = 48.dp)
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(wallet.name, wallet.icon, wallet.colorId)
                Text(
                    wallet.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(painterResource(R.drawable.ic_keyboard_arrow_down), contentDescription = null)
            }
            BalanceText(wallet.balance, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun Invitation(padding: PaddingValues, text: String, button: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Button(onClick = onClick) { Text(button) }
    }
}

@Composable
private fun MovementList(
    state: WalletViewState,
    padding: PaddingValues,
    onOpenMovement: (Long) -> Unit,
    onLoadMore: () -> Unit,
    showMovementId: Long?,
    onMovementShown: () -> Unit,
) {
    val listState = rememberLazyListState()

    // RQ-05: si leggono altri movimenti quando lo scorrimento si avvicina alla fine di quelli letti.
    val nearEnd by remember(state.movements.size) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= state.movements.size - 30
        }
    }
    LaunchedEffect(nearEnd, state.movements.size) { if (nearEnd && state.hasMore) onLoadMore() }

    // Al ritorno dal modulo la riga salvata deve essere visibile.
    LaunchedEffect(showMovementId, state.movements) {
        if (showMovementId == null) return@LaunchedEffect
        val index = state.movements.indexOfFirst { it.id == showMovementId }
        if (index >= 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val fullyVisible = visible.any {
                it.index == index && it.offset >= 0 && it.offset + it.size <= listState.layoutInfo.viewportEndOffset
            }
            if (!fullyVisible) listState.scrollToItem(index)
            onMovementShown()
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 88.dp,
        ),
    ) {
        items(state.movements, key = { it.id }, contentType = { "movimento" }) { movement ->
            MovementRowItem(movement, onClick = { onOpenMovement(movement.id) })
            HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** DF §5.3, "Riga della transazione" e "Movimento futuro". */
@Composable
private fun MovementRowItem(movement: MovementItem, onClick: () -> Unit) {
    val colors = LibroMastroTheme.movementColors
    val amountColor = when {
        movement.future -> colors.future
        movement.isTransfer -> colors.transfer
        movement.incoming -> colors.income
        else -> colors.expense
    }
    // RB-TRF-06: nella vista Portafoglio dell'origine "A <destinazione>", in quella della destinazione "Da <origine>".
    val title = when {
        !movement.isTransfer -> movement.categoryName
        movement.incoming -> stringResource(R.string.trasferimento_da, movement.otherWalletName.orEmpty())
        else -> stringResource(R.string.trasferimento_a, movement.otherWalletName.orEmpty())
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .alpha(if (movement.future) 0.7f else 1f)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (movement.isTransfer) {
            TransferAvatar()
        } else {
            Avatar(movement.categoryName, movement.categoryIcon, movement.categoryColorId)
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (movement.description.isNotEmpty()) {
                Text(
                    movement.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                (if (movement.incoming) "+" else "−") + formatAmount(movement.amount),
                style = MaterialTheme.typography.bodyLarge,
                color = amountColor,
                maxLines = 1,
            )
            if (movement.future) {
                // RB-RMB-05: per un rimborso futuro "Rimborso · previsto il …", con la stessa etichetta degli altri.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (movement.isRefund) {
                        Text(
                            stringResource(R.string.rimborso_prefisso),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Text(
                        stringResource(R.string.movimento_previsto_il, formatShortDate(movement.date)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            } else {
                Text(
                    // RB-RMB-05: la riga di un rimborso riporta sempre il giorno in cui i soldi sono arrivati.
                    if (movement.isRefund) {
                        stringResource(R.string.rimborso_ricevuto_il, formatShortDate(movement.date))
                    } else {
                        formatShortDate(movement.date)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** RB-TRF-06: l'icona fissa del trasferimento, nel colore dedicato (D-TRF-04). */
@Composable
private fun TransferAvatar() {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(LibroMastroTheme.movementColors.transfer, CircleShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_swap_horiz),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * Scelta di un portafoglio tra gli attivi, nel loro ordine: il tocco sceglie e chiude;
 * "Annulla", indietro o il tocco fuori non cambiano nulla (RB-NAV-04).
 */
@Composable
fun WalletPickerDialog(
    wallets: List<Wallet>,
    selectedId: Long?,
    showBalances: Boolean,
    onChoose: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scegli_portafoglio_titolo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                wallets.forEach { wallet ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .selectable(
                                selected = wallet.id == selectedId,
                                role = Role.RadioButton,
                                onClick = { onChoose(wallet.id) },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = wallet.id == selectedId, onClick = null)
                        Avatar(wallet.name, wallet.icon, wallet.colorId, size = 32.dp)
                        Column(Modifier.weight(1f)) {
                            Text(
                                wallet.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (showBalances) BalanceText(wallet.balance, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    )
}
