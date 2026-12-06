package io.github.enokk.libromastro.ui.movement

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.enokk.libromastro.movement.MonthSection
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.movement.MovementView
import io.github.enokk.libromastro.movement.OpenMonths
import io.github.enokk.libromastro.movement.monthSections
import io.github.enokk.libromastro.movement.monthStart
import io.github.enokk.libromastro.settings.Settings
import io.github.enokk.libromastro.wallet.Wallet
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import io.github.enokk.libromastro.wallet.total
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Oggi e il giorno d'inizio del mese: da loro dipendono mesi, netti e movimenti futuri. */
data class Calendar(val today: LocalDate, val startDay: Int) {
    val currentMonth: LocalDate get() = monthStart(today, startDay)
}

/**
 * L'elenco per mesi di una vista (DF §5.3): i mesi con il netto si leggono sempre, le righe solo
 * per i mesi aperti (RQ-05).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun monthList(
    repository: MovementRepository,
    view: MovementView,
    calendar: Calendar,
    openMonths: Flow<Set<LocalDate>>,
): Flow<List<MonthSection>> {
    val summaries = repository.monthSummaries(view, calendar.today, calendar.startDay)
    // Si leggono le righe dei soli mesi aperti che esistono nella vista.
    val wanted = combine(summaries, openMonths) { months, open ->
        open intersect (months.map { it.start }.toSet() + calendar.currentMonth)
    }.distinctUntilChanged()
    val rows = wanted.flatMapLatest { months ->
        if (months.isEmpty()) flowOf(emptyList())
        else repository.monthMovements(view, calendar.today, calendar.startDay, months)
    }
    return combine(summaries, openMonths, rows) { months, open, movements ->
        monthSections(months, movements, open, calendar.today, calendar.startDay)
    }
}

enum class WalletViewStatus {
    /** Nessun portafoglio: "Crea il tuo primo portafoglio". */
    NO_WALLETS,
    /** "Tutti i portafogli sono archiviati". */
    ALL_ARCHIVED,
    READY,
}

/** Ciò che mostra SCH-TRX-01. */
data class WalletViewState(
    val status: WalletViewStatus,
    /** Il portafoglio selezionato, con il saldo (RB-TRX-10). */
    val wallet: Wallet? = null,
    /** Gli attivi nel loro ordine, per cambiare portafoglio. */
    val active: List<Wallet> = emptyList(),
    val months: List<MonthSection> = emptyList(),
)

/** Parte comune alle viste con l'elenco per mesi: aprire e chiudere i mesi, mostrare il movimento salvato. */
abstract class MonthListViewModel(
    protected val movementRepository: MovementRepository,
    private val settings: Settings,
    private val today: StateFlow<LocalDate>,
    private val openMonths: OpenMonths,
    private val viewName: String,
) : ViewModel() {

    /** Oggi e giorno d'inizio; a ogni cambio del mese corrente si riparte dal solo mese corrente aperto. */
    protected val calendar: Flow<Calendar> =
        combine(today, settings.monthStartDay) { day, startDay -> Calendar(day, startDay) }
            .distinctUntilChanged()
            .map { it.also { calendar -> openMonths.sync(calendar.currentMonth) } }

    protected val open: StateFlow<Set<LocalDate>> get() = openMonths.open(viewName)

    /** Tocco sull'intestazione di un mese: lo apre o lo chiude. */
    fun toggleMonth(month: LocalDate) = openMonths.toggle(viewName, month)

    /** SCH-TRX-03, "Salva": al ritorno il mese del movimento salvato è aperto. */
    fun reveal(movementId: Long) {
        viewModelScope.launch {
            val startDay = settings.monthStartDay.first()
            movementRepository.monthOf(movementId, today.value, startDay)?.let { openMonths.ensureOpen(viewName, it) }
        }
    }
}

/** SCH-TRX-01 — Vista Portafoglio. */
@OptIn(ExperimentalCoroutinesApi::class)
class WalletViewViewModel(
    walletRepository: WalletRepository,
    movementRepository: MovementRepository,
    private val settings: Settings,
    today: StateFlow<LocalDate>,
    openMonths: OpenMonths,
) : MonthListViewModel(movementRepository, settings, today, openMonths, OpenMonths.WALLET_VIEW) {

    /** null finché i dati non sono stati letti. */
    val state: StateFlow<WalletViewState?> = calendar.flatMapLatest { calendar ->
        combine(walletRepository.wallets(calendar.today), settings.selectedWalletId) { wallets, rememberedId ->
            val active = activeWallets(wallets)
            // RB-TRX-10: l'ultimo selezionato; se non è più attivo, o nessuno è stato scelto, il primo attivo.
            val selected = active.find { it.id == rememberedId } ?: active.firstOrNull()
            when {
                wallets.isEmpty() -> WalletViewState(WalletViewStatus.NO_WALLETS)
                selected == null -> WalletViewState(WalletViewStatus.ALL_ARCHIVED)
                else -> WalletViewState(WalletViewStatus.READY, wallet = selected, active = active)
            }
        }.flatMapLatest { header ->
            val wallet = header.wallet ?: return@flatMapLatest flowOf(header)
            monthList(movementRepository, MovementView.OfWallet(wallet.id), calendar, open)
                .map { months -> header.copy(months = months) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun selectWallet(id: Long) {
        viewModelScope.launch { settings.setSelectedWalletId(id) }
    }
}

enum class TotalViewStatus {
    /** Nessun portafoglio: "Crea il tuo primo portafoglio". */
    NO_WALLETS,
    /** "Nessun portafoglio conta nel totale". */
    NONE_COUNTS,
    READY,
}

/** Ciò che mostra SCH-TRX-05. */
data class TotalViewState(
    val status: TotalViewStatus,
    /** RB-WAL-02. */
    val total: Long = 0,
    /** Nessun portafoglio attivo: l'elenco resta consultabile, ma senza "+". */
    val allArchived: Boolean = false,
    val months: List<MonthSection> = emptyList(),
)

/** SCH-TRX-05 — Vista Totale. */
@OptIn(ExperimentalCoroutinesApi::class)
class TotalViewViewModel(
    walletRepository: WalletRepository,
    movementRepository: MovementRepository,
    settings: Settings,
    today: StateFlow<LocalDate>,
    openMonths: OpenMonths,
) : MonthListViewModel(movementRepository, settings, today, openMonths, OpenMonths.TOTAL_VIEW) {

    /** null finché i dati non sono stati letti. */
    val state: StateFlow<TotalViewState?> = calendar.flatMapLatest { calendar ->
        walletRepository.wallets(calendar.today).map { wallets ->
            when {
                wallets.isEmpty() -> TotalViewState(TotalViewStatus.NO_WALLETS)
                wallets.none { it.countsInTotal } -> TotalViewState(TotalViewStatus.NONE_COUNTS)
                else -> TotalViewState(
                    TotalViewStatus.READY,
                    total = total(wallets),
                    allArchived = activeWallets(wallets).isEmpty(),
                )
            }
        }.distinctUntilChanged().flatMapLatest { header ->
            if (header.status != TotalViewStatus.READY) return@flatMapLatest flowOf(header)
            monthList(movementRepository, MovementView.Total, calendar, open)
                .map { months -> header.copy(months = months) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Ciò che mostra SCH-WAL-06. */
data class ArchivedWalletState(val wallet: Wallet, val months: List<MonthSection>)

/**
 * SCH-WAL-06 — Movimenti di un portafoglio archiviato. I mesi aperti sono solo di questa
 * schermata: entrando è aperto il solo mese corrente, e restano come sono tornando da un movimento.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArchivedWalletViewModel(
    walletRepository: WalletRepository,
    movementRepository: MovementRepository,
    settings: Settings,
    today: StateFlow<LocalDate>,
    walletId: Long,
) : MonthListViewModel(movementRepository, settings, today, OpenMonths(), OpenMonths.ARCHIVED_VIEW) {

    /** null finché i dati non sono stati letti, o se il portafoglio non esiste più. */
    val state: StateFlow<ArchivedWalletState?> = calendar.flatMapLatest { calendar ->
        combine(
            walletRepository.wallets(calendar.today).map { wallets -> wallets.find { it.id == walletId } },
            monthList(movementRepository, MovementView.OfWallet(walletId), calendar, open),
        ) { wallet, months -> wallet?.let { ArchivedWalletState(it, months) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
