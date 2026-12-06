package io.github.enokk.libromastro.ui.movement

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.enokk.libromastro.movement.MovementItem
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.settings.Settings
import io.github.enokk.libromastro.wallet.Wallet
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    val movements: List<MovementItem> = emptyList(),
    /** Ci sono altri movimenti più vecchi da leggere. */
    val hasMore: Boolean = false,
)

/** Quanti movimenti si leggono per volta (RQ-05). */
const val MOVEMENTS_PAGE = 100

@OptIn(ExperimentalCoroutinesApi::class)
class WalletViewViewModel(
    walletRepository: WalletRepository,
    movementRepository: MovementRepository,
    private val settings: Settings,
    today: LocalDate = LocalDate.now(),
) : ViewModel() {

    private val limit = MutableStateFlow(MOVEMENTS_PAGE)

    /** null finché i dati non sono stati letti. */
    val state: StateFlow<WalletViewState?> =
        combine(walletRepository.wallets(today), settings.selectedWalletId) { wallets, rememberedId ->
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
            limit.flatMapLatest { count ->
                movementRepository.walletMovements(wallet.id, today, count)
                    .map { rows -> header.copy(movements = rows, hasMore = rows.size >= count) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun selectWallet(id: Long) {
        limit.value = MOVEMENTS_PAGE
        viewModelScope.launch { settings.setSelectedWalletId(id) }
    }

    /** Chiamata quando lo scorrimento si avvicina alla fine di ciò che è stato letto. */
    fun loadMore() {
        val current = state.value ?: return
        if (current.hasMore && current.movements.size >= limit.value) limit.value += MOVEMENTS_PAGE
    }
}

