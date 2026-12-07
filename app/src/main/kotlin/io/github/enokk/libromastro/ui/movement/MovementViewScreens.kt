package io.github.enokk.libromastro.ui.movement

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.format.formatAmount
import io.github.enokk.libromastro.format.formatShortDate
import io.github.enokk.libromastro.format.formatShortDateWithYear
import io.github.enokk.libromastro.movement.AmountSign
import io.github.enokk.libromastro.movement.MonthSection
import io.github.enokk.libromastro.movement.MovementItem
import io.github.enokk.libromastro.ui.common.Avatar
import io.github.enokk.libromastro.ui.common.BalanceText
import io.github.enokk.libromastro.ui.common.BalanceWithEye
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.wallet.Wallet
import java.time.LocalDate

/** Come una riga indica il portafoglio (DF §5.3, "Portafoglio nella vista Totale"). */
enum class RowStyle {
    /** Vista Portafoglio e SCH-WAL-06: il portafoglio è quello della vista, la riga non lo indica. */
    WALLET,

    /** Vista Totale: un cerchietto con il portafoglio sull'icona della categoria. */
    TOTAL_BADGE,
}

/** SCH-TRX-01 — Vista Portafoglio. */
@Composable
fun WalletViewScreen(
    state: WalletViewState?,
    onSelectWallet: (Long) -> Unit,
    onNewMovement: (walletId: Long) -> Unit,
    onOpenMovement: (Long) -> Unit,
    onCreateWallet: () -> Unit,
    onOpenWallets: () -> Unit,
    onToggleMonth: (LocalDate) -> Unit,
    /** Il movimento appena salvato, da rendere visibile (SCH-TRX-03, "Salva"). */
    showMovementId: Long? = null,
    onMovementShown: () -> Unit = {},
    /** La lente: apre la ricerca (SCH-RIC-01). */
    onSearch: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val wallet = state?.wallet

    Scaffold(
        topBar = {
            when {
                wallet != null -> WalletHeader(wallet, onClick = { pickerOpen = true }, onSearch = onSearch)
                // Con tutti i portafogli archiviati resta la lente: i loro movimenti si possono cercare.
                state?.status == WalletViewStatus.ALL_ARCHIVED -> SearchOnlyHeader(onSearch)
            }
        },
        bottomBar = bottomBar,
        floatingActionButton = { if (wallet != null) NewMovementButton(onClick = { onNewMovement(wallet.id) }) },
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
            WalletViewStatus.READY -> MonthList(
                months = state.months,
                padding = padding,
                style = RowStyle.WALLET,
                canAdd = true,
                // Cambiando portafoglio l'elenco riparte dall'intestazione del mese corrente.
                listKey = wallet?.id ?: 0L,
                onToggleMonth = onToggleMonth,
                onOpenMovement = onOpenMovement,
                showMovementId = showMovementId,
                onMovementShown = onMovementShown,
            )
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

/** SCH-TRX-05 — Vista Totale. */
@Composable
fun TotalViewScreen(
    state: TotalViewState?,
    onNewMovement: () -> Unit,
    onOpenMovement: (Long) -> Unit,
    onCreateWallet: () -> Unit,
    onOpenWallets: () -> Unit,
    onToggleMonth: (LocalDate) -> Unit,
    showMovementId: Long? = null,
    onMovementShown: () -> Unit = {},
    /** La lente: apre la ricerca (SCH-RIC-01). */
    onSearch: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
    val ready = state?.status == TotalViewStatus.READY
    Scaffold(
        topBar = {
            // Senza portafogli non c'è nemmeno la scritta "Totale".
            if (state != null && state.status != TotalViewStatus.NO_WALLETS) TotalHeader(state.total, onSearch)
        },
        bottomBar = bottomBar,
        floatingActionButton = { if (ready && state?.allArchived == false) NewMovementButton(onNewMovement) },
    ) { padding ->
        when (state?.status) {
            null -> Unit
            TotalViewStatus.NO_WALLETS -> Invitation(
                padding, stringResource(R.string.vista_crea_primo_portafoglio),
                stringResource(R.string.portafogli_nuovo), onCreateWallet,
            )
            TotalViewStatus.NONE_COUNTS -> Invitation(
                padding, stringResource(R.string.vista_nessuno_conta),
                stringResource(R.string.vista_vai_ai_portafogli), onOpenWallets,
            )
            TotalViewStatus.READY -> MonthList(
                months = state.months,
                padding = padding,
                style = RowStyle.TOTAL_BADGE,
                canAdd = !state.allArchived,
                listKey = 0L,
                onToggleMonth = onToggleMonth,
                onOpenMovement = onOpenMovement,
                showMovementId = showMovementId,
                onMovementShown = onMovementShown,
                banner = if (state.allArchived) {
                    { AllArchivedBanner(onOpenWallets) }
                } else {
                    null
                },
            )
        }
    }
}

/** SCH-WAL-06 — Movimenti di un portafoglio archiviato: sola consultazione. */
@Composable
fun ArchivedWalletScreen(
    state: ArchivedWalletState?,
    onBack: () -> Unit,
    onOpenMovement: (Long) -> Unit,
    onToggleMonth: (LocalDate) -> Unit,
) {
    Scaffold(
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.indietro))
                        }
                        if (state != null) {
                            Avatar(state.wallet.name, state.wallet.icon, state.wallet.colorId)
                            Text(
                                state.wallet.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Text(
                                stringResource(R.string.portafoglio_archiviato),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (state != null) {
                        BalanceWithEye(
                            state.wallet.balance,
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (state != null) {
            MonthList(
                months = state.months,
                padding = padding,
                style = RowStyle.WALLET,
                canAdd = false,
                listKey = state.wallet.id,
                onToggleMonth = onToggleMonth,
                onOpenMovement = onOpenMovement,
                showMovementId = null,
                onMovementShown = {},
                bottomSpace = 16.dp,
            )
        }
    }
}

@Composable
private fun NewMovementButton(onClick: () -> Unit) {
    FloatingActionButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_add), stringResource(R.string.transazione_nuova))
    }
}

/** In alto: il portafoglio selezionato con il saldo in evidenza; toccandolo si cambia portafoglio. */
@Composable
private fun WalletHeader(wallet: Wallet, onClick: () -> Unit, onSearch: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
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
                }
                SearchButton(onSearch)
            }
            BalanceWithEye(wallet.balance, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

/** In alto nella vista Totale: la scritta "Totale" con l'importo in evidenza (RB-WAL-02). */
@Composable
private fun TotalHeader(total: Long, onSearch: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.vista_totale), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                SearchButton(onSearch)
            }
            BalanceWithEye(total, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

/** La lente che apre la ricerca (SCH-RIC-01), in alto a destra nelle due viste. */
@Composable
private fun SearchButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_search), stringResource(R.string.ricerca_apri))
    }
}

/** Vista Portafoglio con tutti i portafogli archiviati: in alto resta solo la lente. */
@Composable
private fun SearchOnlyHeader(onSearch: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        SearchButton(onSearch)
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

/** SCH-TRX-05, stato 3: tutti i portafogli sono archiviati, ma l'elenco resta consultabile. */
@Composable
private fun AllArchivedBanner(onOpenWallets: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.vista_tutti_archiviati), style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(onClick = onOpenWallets) { Text(stringResource(R.string.vista_vai_ai_portafogli)) }
    }
}

/** Posizione di ogni elemento dell'elenco: prima l'eventuale avviso, poi per ogni mese l'intestazione e le sue righe. */
private fun headerIndex(months: List<MonthSection>, target: Int, hasBanner: Boolean): Int {
    var index = if (hasBanner) 1 else 0
    for (i in 0 until target) index += 1 + bodySize(months[i])
    return index
}

/**
 * Un mese aperto mostra le sue righe oppure, se è vuoto, una riga di testo. Appena aperto, finché le
 * righe non sono state lette, non mostra nulla: non è vuoto, e la scritta comparirebbe per un attimo.
 */
private fun bodySize(month: MonthSection): Int = when {
    !month.open -> 0
    month.empty -> 1
    else -> month.movements.size
}

private val STICKY_HEADER_HEIGHT = 56.dp

/** Elenco per mesi, comune alle viste (DF §5.3). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonthList(
    months: List<MonthSection>,
    padding: PaddingValues,
    style: RowStyle,
    /** La vista ha il "+": decide il testo di una vista senza movimenti. */
    canAdd: Boolean,
    listKey: Long,
    onToggleMonth: (LocalDate) -> Unit,
    onOpenMovement: (Long) -> Unit,
    showMovementId: Long?,
    onMovementShown: () -> Unit,
    banner: (@Composable () -> Unit)? = null,
    bottomSpace: Dp = 88.dp,
) {
    if (months.isEmpty()) return
    val hasBanner = banner != null
    // All'apertura l'elenco è sull'intestazione del mese corrente; i mesi futuri stanno sopra.
    val listState = rememberSaveable(listKey, saver = LazyListState.Saver) {
        val current = months.indexOfFirst { it.current }.coerceAtLeast(0)
        LazyListState(firstVisibleItemIndex = if (current == 0) 0 else headerIndex(months, current, hasBanner))
    }

    // Al ritorno dal modulo la riga salvata deve essere visibile, sotto l'intestazione fissata del suo mese.
    val headerPx = with(LocalDensity.current) { STICKY_HEADER_HEIGHT.roundToPx() }
    LaunchedEffect(showMovementId, months) {
        if (showMovementId == null) return@LaunchedEffect
        val monthIndex = months.indexOfFirst { month -> month.movements.any { it.id == showMovementId } }
        if (monthIndex < 0) return@LaunchedEffect
        val row = months[monthIndex].movements.indexOfFirst { it.id == showMovementId }
        val index = headerIndex(months, monthIndex, hasBanner) + 1 + row
        val layout = listState.layoutInfo
        val visible = layout.visibleItemsInfo.any {
            it.index == index && it.offset >= headerPx && it.offset + it.size <= layout.viewportEndOffset - layout.afterContentPadding
        }
        if (!visible) listState.scrollToItem(index, -headerPx)
        onMovementShown()
    }

    val onlyMonth = months.size == 1
    LazyColumn(
        state = listState,
        // Lo spazio della parte alta sta fuori dall'elenco: così l'intestazione fissata resta sotto di essa, in vista.
        modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
        contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + bottomSpace),
    ) {
        if (banner != null) item(key = "avviso", contentType = "avviso") { banner() }
        months.forEach { month ->
            stickyHeader(key = "mese-${month.start}", contentType = "mese") {
                MonthHeader(month, onClick = { onToggleMonth(month.start) })
            }
            if (month.open && month.empty) {
                item(key = "vuoto-${month.start}", contentType = "vuoto") {
                    Text(
                        // Vista senza alcun movimento, oppure solo il mese corrente vuoto.
                        stringResource(
                            if (onlyMonth && canAdd) R.string.vista_nessun_movimento else R.string.mese_nessun_movimento,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                    )
                }
            }
            if (month.open) {
                items(month.movements, key = { it.id }, contentType = { "movimento" }) { movement ->
                    MovementRowItem(movement, style, onClick = { onOpenMovement(movement.id) })
                    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

/** Intestazione di un mese: nome a sinistra, netto a destra, freccia aperto/chiuso (RB-TRX-06, RB-TRX-07). */
@Composable
private fun MonthHeader(month: MonthSection, onClick: () -> Unit) {
    val colors = LibroMastroTheme.movementColors
    val state = stringResource(if (month.open) R.string.mese_aperto else R.string.mese_chiuso)
    val line = MaterialTheme.colorScheme.outlineVariant
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (month.open) R.string.mese_chiudi else R.string.mese_apri),
                    onClick = onClick,
                )
                .semantics { stateDescription = state }
                // Una riga sottile separa le intestazioni di più mesi chiusi di seguito.
                .drawBehind {
                    drawLine(line, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx())
                }
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                month.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                // RB-TRX-07: positivo in verde con "+", negativo in rosso con "−", zero nel colore normale.
                (if (month.net > 0) "+" else "") + formatAmount(month.net),
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    month.net > 0 -> colors.income
                    month.net < 0 -> colors.expense
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
            )
            Icon(
                painterResource(R.drawable.ic_keyboard_arrow_down),
                contentDescription = null,
                modifier = Modifier.rotate(if (month.open) 180f else 0f),
            )
        }
    }
}

/** DF §5.3, "Riga della transazione" e "Movimento futuro"; RB-TRF-06 e RB-RMB-05. */
@Composable
internal fun MovementRowItem(
    movement: MovementItem,
    style: RowStyle,
    onClick: () -> Unit,
    /** RB-RIC-06: nella ricerca la data è completa di anno. */
    withYear: Boolean = false,
) {
    val date = if (withYear) formatShortDateWithYear(movement.date) else formatShortDate(movement.date)
    val colors = LibroMastroTheme.movementColors
    val amountColor = when {
        movement.future -> colors.future
        movement.isTransfer -> colors.transfer
        movement.incoming -> colors.income
        else -> colors.expense
    }
    val inTotal = style != RowStyle.WALLET
    val title = when {
        !movement.isTransfer -> AnnotatedString(movement.categoryName)
        // RB-TRF-06: nella vista Totale "origine → destinazione". La freccia è un'icona messa nel testo:
        // il carattere "→" del telefono è piccolo e sta sotto il centro della riga.
        inTotal -> buildAnnotatedString {
            append(movement.walletName)
            append(" ")
            appendInlineContent(ARROW, "→")
            append(" ")
            append(movement.toWalletName.orEmpty())
        }
        // Nella vista Portafoglio dell'origine "A <destinazione>", in quella della destinazione "Da <origine>".
        movement.incoming -> AnnotatedString(stringResource(R.string.trasferimento_da, movement.otherWalletName.orEmpty()))
        else -> AnnotatedString(stringResource(R.string.trasferimento_a, movement.otherWalletName.orEmpty()))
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
        when {
            movement.isTransfer -> TransferAvatar()
            style == RowStyle.TOTAL_BADGE -> AvatarWithWallet(movement)
            else -> Avatar(movement.categoryOwnName, movement.categoryIcon, movement.categoryColorId)
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                inlineContent = arrowInlineContent,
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // DF §5.3, "Movimento di un portafoglio archiviato": un lucchetto a sinistra dell'importo.
                if (movement.archived) {
                    Icon(
                        painterResource(R.drawable.ic_lock),
                        contentDescription = stringResource(R.string.portafoglio_archiviato),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(with(LocalDensity.current) { 16.sp.toDp() }),
                    )
                }
                Text(
                    when (movement.sign) {
                        AmountSign.PLUS -> "+"
                        AmountSign.MINUS -> "−"
                        AmountSign.NONE -> ""
                    } + formatAmount(movement.amount),
                    style = MaterialTheme.typography.bodyLarge,
                    color = amountColor,
                    maxLines = 1,
                )
            }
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
                        stringResource(R.string.movimento_previsto_il, date),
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
                        stringResource(R.string.rimborso_ricevuto_il, date)
                    } else {
                        date
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * DF §5.3, "Portafoglio nella vista Totale": un cerchietto con il colore e l'icona (o le iniziali)
 * del portafoglio, sull'angolo in basso a destra dell'icona della categoria. Cresce con la
 * dimensione del testo scelta nel telefono.
 */
@Composable
private fun AvatarWithWallet(movement: MovementItem) {
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    val badge = 20.dp * scale
    Box(Modifier.size(40.dp)) {
        Avatar(movement.categoryOwnName, movement.categoryIcon, movement.categoryColorId)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 6.dp, y = 6.dp)
                .size(badge + 4.dp)
                .background(MaterialTheme.colorScheme.surface, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Avatar(movement.walletName, movement.walletIcon, movement.walletColorId, size = badge)
        }
    }
}

/** RB-TRF-06: l'icona fissa del trasferimento, nel colore dedicato (D-TRF-04). */
@Composable
internal fun TransferAvatar(size: Dp = 40.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .background(LibroMastroTheme.movementColors.transfer, CircleShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_swap_horiz),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(size * 0.6f),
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
                            // RB-NAS-01: con gli importi nascosti lo sono anche questi saldi; l'elenco non ha un occhio proprio.
                            if (showBalances) BalanceText(wallet.balance, style = MaterialTheme.typography.bodyMedium, hideable = true)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    )
}

private const val ARROW = "freccia"

/** La freccia tra i due portafogli di un trasferimento (RB-TRF-06): alta quanto il testo e centrata sulla riga. */
private val arrowInlineContent = mapOf(
    ARROW to InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
        Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = null, modifier = Modifier.fillMaxSize())
    },
)
