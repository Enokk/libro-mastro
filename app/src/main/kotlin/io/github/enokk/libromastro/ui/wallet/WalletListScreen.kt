package io.github.enokk.libromastro.ui.wallet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.ui.common.Avatar
import io.github.enokk.libromastro.ui.common.BalanceText
import io.github.enokk.libromastro.ui.common.BalanceWithEye
import io.github.enokk.libromastro.wallet.Wallet

/** SCH-WAL-01 — Gestione portafogli. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletListScreen(
    state: WalletListState?,
    onNewWallet: () -> Unit,
    onOpenWallet: (Long) -> Unit,
    onReorder: (List<Long>) -> Unit,
    /** Torna a Gestione (RB-NAV-04); null = nessuna freccia. */
    onBack: (() -> Unit)? = null,
) {
    val isEmpty = state != null && state.active.isEmpty() && state.archived.isEmpty()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.portafogli_titolo)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.indietro))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (state != null && !isEmpty) {
                FloatingActionButton(onClick = onNewWallet) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.portafogli_nuovo))
                }
            }
        },
    ) { padding ->
        when {
            state == null -> Unit // lettura in corso: dura un istante, niente da mostrare
            isEmpty -> EmptyWallets(onNewWallet, Modifier.padding(padding))
            else -> WalletList(state, onOpenWallet, onReorder, padding)
        }
    }
}

@Composable
private fun EmptyWallets(onNewWallet: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.portafogli_vuoto), style = MaterialTheme.typography.titleMedium)
        Button(onClick = onNewWallet) { Text(stringResource(R.string.portafogli_crea_primo)) }
    }
}

@Composable
private fun WalletList(
    state: WalletListState,
    onOpenWallet: (Long) -> Unit,
    onReorder: (List<Long>) -> Unit,
    padding: PaddingValues,
) {
    // Copia locale dell'ordine: durante il trascinamento cambia subito, senza aspettare il salvataggio.
    val order = remember(state.active) { state.active.toMutableStateList() }
    val listState = rememberLazyListState()
    var draggedId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    fun move(from: Int, to: Int) {
        if (to in order.indices) order.add(to, order.removeAt(from))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // In fondo resta lo spazio per il pulsante "+".
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 88.dp,
        ),
    ) {
        item(key = "total") { TotalHeader(state.total) }

        items(order, key = { it.id }) { wallet ->
            val dragged = wallet.id == draggedId
            val index = order.indexOf(wallet)
            WalletRow(
                wallet = wallet,
                onClick = { onOpenWallet(wallet.id) },
                modifier = Modifier
                    .zIndex(if (dragged) 1f else 0f)
                    .then(if (dragged) Modifier.graphicsLayer { translationY = dragOffset } else Modifier.animateItem()),
                elevated = dragged,
                handle = {
                    DragHandle(
                        wallet = wallet,
                        canMoveUp = index > 0,
                        canMoveDown = index < order.lastIndex,
                        onMoveBy = { step ->
                            move(index, index + step)
                            onReorder(order.map { it.id })
                        },
                        onDragStart = {
                            draggedId = wallet.id
                            dragOffset = 0f
                        },
                        onDrag = { delta ->
                            dragOffset += delta
                            // Oltre metà della riga vicina, le due righe si scambiano di posto.
                            val current = order.indexOfFirst { it.id == wallet.id }
                            val next = order.getOrNull(current + 1)?.let { listState.heightOf(it.id) }
                            val previous = order.getOrNull(current - 1)?.let { listState.heightOf(it.id) }
                            if (next != null && dragOffset > next / 2f) {
                                move(current, current + 1)
                                dragOffset -= next
                            } else if (previous != null && dragOffset < -previous / 2f) {
                                move(current, current - 1)
                                dragOffset += previous
                            }
                        },
                        onDragEnd = {
                            draggedId = null
                            dragOffset = 0f
                            // RB-WAL-04: il nuovo ordine è salvato subito.
                            onReorder(order.map { it.id })
                        },
                    )
                },
            )
        }

        if (state.archived.isNotEmpty()) {
            item(key = "archived-title") {
                Text(
                    text = stringResource(R.string.portafogli_archiviati),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
                )
            }
            items(state.archived, key = { it.id }) { wallet ->
                WalletRow(
                    wallet = wallet,
                    onClick = { onOpenWallet(wallet.id) },
                    modifier = Modifier.alpha(0.6f).animateItem(),
                    handle = { Spacer(Modifier.width(16.dp)) },
                )
            }
        }
    }
}

private fun LazyListState.heightOf(walletId: Long): Int? =
    layoutInfo.visibleItemsInfo.firstOrNull { it.key == walletId }?.size

@Composable
private fun TotalHeader(total: Long) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
        Text(
            text = stringResource(R.string.totale),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // RB-NAS-04: un solo occhio, accanto al totale; vale anche per i saldi delle righe.
        BalanceWithEye(total, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun WalletRow(
    wallet: Wallet,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    handle: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        tonalElevation = if (elevated) 6.dp else 0.dp,
        shadowElevation = if (elevated) 6.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.clickable(onClick = onClick).heightIn(min = 64.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(wallet.name, wallet.icon, wallet.colorId)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    text = wallet.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!wallet.countsInTotal) {
                    Text(
                        text = stringResource(R.string.portafoglio_non_conta),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            BalanceText(wallet.balance, style = MaterialTheme.typography.bodyLarge, hideable = true)
            handle()
        }
    }
}

/** La maniglia: si trascina; per chi usa un lettore di schermo offre "Sposta su" e "Sposta giù". */
@Composable
private fun DragHandle(
    wallet: Wallet,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveBy: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val description = stringResource(R.string.portafoglio_sposta, wallet.name)
    val moveUp = stringResource(R.string.portafoglio_sposta_su)
    val moveDown = stringResource(R.string.portafoglio_sposta_giu)
    // Il gesto resta lo stesso mentre le righe si scambiano: deve sempre chiamare le funzioni più recenti.
    val currentOnMoveBy by rememberUpdatedState(onMoveBy)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = Modifier
            .size(56.dp)
            .pointerInput(wallet.id) {
                detectDragGestures(
                    onDragStart = { currentOnDragStart() },
                    onDrag = { change, amount ->
                        change.consume()
                        currentOnDrag(amount.y)
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() },
                )
            }
            .semantics {
                contentDescription = description
                customActions = buildList {
                    if (canMoveUp) add(CustomAccessibilityAction(moveUp) { currentOnMoveBy(-1); true })
                    if (canMoveDown) add(CustomAccessibilityAction(moveDown) { currentOnMoveBy(1); true })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_drag_indicator),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
