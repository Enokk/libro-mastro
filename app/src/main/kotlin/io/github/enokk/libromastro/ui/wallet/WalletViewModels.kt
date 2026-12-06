package io.github.enokk.libromastro.ui.wallet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.enokk.libromastro.format.amountToInput
import io.github.enokk.libromastro.format.parseAmountInput
import io.github.enokk.libromastro.format.sanitizeAmountInput
import io.github.enokk.libromastro.wallet.SaveWalletResult
import io.github.enokk.libromastro.wallet.WALLET_NAME_MAX
import io.github.enokk.libromastro.wallet.WALLET_NOTE_MAX
import io.github.enokk.libromastro.wallet.Wallet
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import io.github.enokk.libromastro.wallet.archivedWallets
import io.github.enokk.libromastro.wallet.total
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Ciò che mostra SCH-WAL-01. */
data class WalletListState(
    val active: List<Wallet>,
    val archived: List<Wallet>,
    val total: Long,
)

@OptIn(ExperimentalCoroutinesApi::class)
class WalletListViewModel(
    private val repository: WalletRepository,
    /** RB-NAV-03: i saldi seguono il cambio di giorno. */
    today: StateFlow<LocalDate>,
) : ViewModel() {
    /** null finché i dati non sono stati letti. */
    val state: StateFlow<WalletListState?> = today.flatMapLatest { day -> repository.wallets(day) }
        .map { WalletListState(activeWallets(it), archivedWallets(it), total(it)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun reorder(activeIdsInOrder: List<Long>) {
        viewModelScope.launch { repository.reorder(activeIdsInOrder) }
    }
}

/** Stato del modulo SCH-WAL-03. [walletId] null = nuovo portafoglio. */
class WalletFormViewModel(
    private val repository: WalletRepository,
    private val walletId: Long?,
) : ViewModel() {

    var loaded by mutableStateOf(false)
        private set
    var closed by mutableStateOf(false)
        private set

    val isNew: Boolean get() = walletId == null
    val id: Long? get() = walletId
    var archived by mutableStateOf(false)
        private set
    var hasMovements by mutableStateOf(false)
        private set

    var name by mutableStateOf("")
        private set
    var nameError by mutableStateOf<SaveWalletResult?>(null)
        private set
    var icon by mutableStateOf<String?>(null)
        private set
    var colorId by mutableStateOf(0)
        private set
    var amountText by mutableStateOf("")
        private set
    var negative by mutableStateOf(false)
        private set
    var countsInTotal by mutableStateOf(true)
        private set
    var note by mutableStateOf("")
        private set

    private var initial: WalletDraft? = null

    init {
        viewModelScope.launch {
            val wallet = walletId?.let { id -> repository.wallets(LocalDate.now()).first().find { it.id == id } }
            if (wallet == null) {
                colorId = repository.proposedColor()
            } else {
                archived = wallet.archived
                hasMovements = wallet.hasMovements
                name = wallet.name
                icon = wallet.icon
                colorId = wallet.colorId
                amountText = amountToInput(wallet.initialBalance)
                negative = wallet.initialBalance < 0
                countsInTotal = wallet.countsInTotal
                note = wallet.note
            }
            initial = draft()
            loaded = true
        }
    }

    /** True se nel modulo c'è qualcosa di diverso da ciò che è salvato. */
    val isDirty: Boolean get() = loaded && draft() != initial

    /** SCH-WAL-03, "Vedi movimenti" con modifiche non salvate: il modulo torna a ciò che è salvato. */
    fun discardChanges() {
        val saved = initial ?: return
        name = saved.name
        nameError = null
        icon = saved.icon
        colorId = saved.colorId
        amountText = amountToInput(saved.initialBalance)
        negative = saved.initialBalance < 0
        countsInTotal = saved.countsInTotal
        note = saved.note
        initial = draft()
    }

    fun onNameChange(value: String) {
        name = value.take(WALLET_NAME_MAX)
        nameError = null
    }

    fun onAmountChange(value: String) {
        amountText = sanitizeAmountInput(value)
    }

    fun onNegativeChange(value: Boolean) {
        negative = value
    }

    fun onCountsInTotalChange(value: Boolean) {
        countsInTotal = value
    }

    fun onNoteChange(value: String) {
        note = value.take(WALLET_NOTE_MAX)
    }

    fun onIconAndColorChosen(newIcon: String?, newColorId: Int) {
        icon = newIcon
        colorId = newColorId
    }

    fun save() = act { trySave() }

    fun delete() = act {
        walletId?.let { repository.delete(it) }
        true
    }

    /** [saveFirst]: "Salva e archivia" invece di "Archivia senza salvare". */
    fun archive(saveFirst: Boolean) = act {
        if (saveFirst && !trySave()) return@act false
        walletId?.let { repository.archive(it) }
        true
    }

    fun reactivate(saveFirst: Boolean) = act {
        if (saveFirst && !trySave()) return@act false
        walletId?.let { repository.reactivate(it) }
        true
    }

    /** Esegue [action] e chiude il modulo se riesce; con un errore si resta nel modulo. */
    private fun act(action: suspend () -> Boolean) {
        viewModelScope.launch { if (action()) closed = true }
    }

    private suspend fun trySave(): Boolean {
        val result = repository.save(walletId, draft())
        nameError = result.takeIf { it != SaveWalletResult.SAVED }
        return result == SaveWalletResult.SAVED
    }

    private fun draft(): WalletDraft {
        val cents = parseAmountInput(amountText) ?: 0L
        return WalletDraft(
            name = name,
            icon = icon,
            colorId = colorId,
            initialBalance = if (negative) -cents else cents,
            countsInTotal = countsInTotal,
            note = note,
        )
    }
}
