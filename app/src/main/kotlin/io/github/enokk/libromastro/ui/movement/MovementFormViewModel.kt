package io.github.enokk.libromastro.ui.movement

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.enokk.libromastro.category.Category
import io.github.enokk.libromastro.category.CategoryNode
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.category.categoryTree
import io.github.enokk.libromastro.category.fullName
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.format.amountToInput
import io.github.enokk.libromastro.format.parseAmountInput
import io.github.enokk.libromastro.format.sanitizeAmountInput
import io.github.enokk.libromastro.movement.DescriptionUse
import io.github.enokk.libromastro.movement.MOVEMENT_DESCRIPTION_MAX
import io.github.enokk.libromastro.movement.MOVEMENT_NOTE_MAX
import io.github.enokk.libromastro.movement.MovementDraft
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.movement.SaveMovementResult
import io.github.enokk.libromastro.movement.Suggestion
import io.github.enokk.libromastro.movement.TransferSuggestion
import io.github.enokk.libromastro.movement.TransferUse
import io.github.enokk.libromastro.movement.cleanDescription
import io.github.enokk.libromastro.movement.isValidAmount
import io.github.enokk.libromastro.movement.proposedDate
import io.github.enokk.libromastro.movement.suggestions
import io.github.enokk.libromastro.movement.transferSuggestions
import io.github.enokk.libromastro.wallet.Wallet
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Stato del modulo SCH-TRX-03 per uscite, entrate, rimborsi e trasferimenti. [movementId] null = nuovo
 * movimento, con [initialWalletId] già impostato se si arriva dalla vista Portafoglio
 * (RB-TRX-03, RB-TRF-07).
 */
class MovementFormViewModel(
    private val movementRepository: MovementRepository,
    private val walletRepository: WalletRepository,
    private val categoryRepository: CategoryRepository,
    private val movementId: Long?,
    initialWalletId: Long?,
    now: LocalDateTime = LocalDateTime.now(),
) : ViewModel() {

    private val today: LocalDate = now.toLocalDate()

    var loaded by mutableStateOf(false)
        private set
    var closed by mutableStateOf(false)
        private set

    /** Il movimento appena salvato: la vista lo rende visibile al ritorno. */
    var savedId by mutableStateOf<Long?>(null)
        private set

    val isNew: Boolean get() = movementId == null

    /** RB-WAL-05, RB-TRF-10: movimento che tocca un portafoglio archiviato. */
    var readOnly by mutableStateOf(false)
        private set

    /** Uscita, Entrata, Rimborso o Trasferimento. */
    var type by mutableStateOf(MovementType.EXPENSE)
        private set
    var amountText by mutableStateOf("")
        private set
    var amountError by mutableStateOf(false)
        private set
    var description by mutableStateOf("")
        private set
    var categoryId by mutableStateOf<Long?>(null)
        private set
    var categoryError by mutableStateOf(false)
        private set

    /** Il portafoglio di un'uscita o di un'entrata. */
    var walletId by mutableStateOf<Long?>(null)
        private set
    var walletError by mutableStateOf(false)
        private set

    /** "Da" e "A" di un trasferimento. */
    var fromWalletId by mutableStateOf<Long?>(null)
        private set
    var fromError by mutableStateOf(false)
        private set
    var toWalletId by mutableStateOf<Long?>(null)
        private set
    var toError by mutableStateOf(false)
        private set

    var date by mutableStateOf(today)
        private set

    /** Competenza: esiste solo finché il tipo è Rimborso (RB-RMB-03, RB-RMB-04). */
    var accrualDate by mutableStateOf<LocalDate?>(null)
        private set
    var note by mutableStateOf("")
        private set

    /** Suggerimenti di una transazione (RB-TRX-09). */
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set

    /** Suggerimenti di un trasferimento (RB-TRF-11). */
    var transferSuggestions by mutableStateOf<List<TransferSuggestion>>(emptyList())
        private set

    private var categories by mutableStateOf<List<Category>>(emptyList())
    private var wallets by mutableStateOf<List<Wallet>>(emptyList())
    private var recentIds by mutableStateOf<List<Long>>(emptyList())

    /** RB-TRX-09: la categoria scelta dal campo Categoria da quando il modulo è aperto. */
    private var manualCategoryId: Long? = null

    /** RB-TRF-11: un campo riempito da un suggerimento non conta come "già impostato". */
    private var fromFilledBySuggestion = false
    private var toFilledBySuggestion = false

    private val usesByType = mutableMapOf<MovementType, List<DescriptionUse>>()
    private var transferUses: List<TransferUse>? = null
    private var initial: MovementDraft? = null

    val isTransfer: Boolean get() = type == MovementType.TRANSFER
    val isRefund: Boolean get() = type == MovementType.REFUND

    /** Il tipo delle categorie che si possono scegliere (RB-TRX-02); per un rimborso, di uscita (RB-RMB-02). */
    val categoryType: CategoryType get() = if (type == MovementType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE

    val category: Category? get() = categoryId?.let { id -> categories.find { it.id == id } }
    val categoryName: String? get() = category?.let { fullName(it, categories) }
    val wallet: Wallet? get() = wallet(walletId)
    val fromWallet: Wallet? get() = wallet(fromWalletId)
    val toWallet: Wallet? get() = wallet(toWalletId)

    private fun wallet(id: Long?): Wallet? = id?.let { wanted -> wallets.find { it.id == wanted } }

    /** RB-TRX-03, RB-TRF-12: si scelgono solo portafogli attivi, nel loro ordine. */
    val selectableWallets: List<Wallet> get() = activeWallets(wallets)

    /** §6.3: con un solo portafoglio attivo la voce Trasferimento non è selezionabile. */
    val transferAvailable: Boolean get() = isTransfer || selectableWallets.size >= 2

    /** SCH-CAT-05: "Tutte", solo del tipo scelto come verso (RB-TRX-02). */
    val categoryTree: List<CategoryNode> get() = categoryTree(categories, categoryType)

    /** SCH-CAT-05: "Usate di recente" (RB-CAT-08), con il nome completo. */
    val recentCategories: List<Pair<Category, String>>
        get() = recentIds.mapNotNull { id -> categories.find { it.id == id } }.map { it to fullName(it, categories) }

    /** RB-TRX-04. */
    val isFuture: Boolean get() = date.isAfter(today)

    init {
        viewModelScope.launch {
            categories = categoryRepository.categories().first()
            wallets = walletRepository.wallets(today).first()
            val movement = movementId?.let { movementRepository.get(it) }
            if (movement == null) {
                walletId = initialWalletId?.takeIf { id -> selectableWallets.any { it.id == id } }
                date = proposedDate(now)
            } else {
                readOnly = movement.readOnly
                type = movement.type
                amountText = amountToInput(movement.amount)
                description = movement.description
                if (movement.type == MovementType.TRANSFER) {
                    fromWalletId = movement.walletId
                    toWalletId = movement.toWalletId
                } else {
                    categoryId = movement.categoryId
                    walletId = movement.walletId
                }
                date = movement.date
                accrualDate = movement.accrualDate.takeIf { movement.type == MovementType.REFUND }
                note = movement.note
            }
            recentIds = movementRepository.recentCategoryIds(categoryType)
            initial = draft()
            loaded = true
            // Una categoria creata dal modulo ("Nuova categoria") deve comparire subito.
            launch { categoryRepository.categories().collect { categories = it } }
        }
    }

    /** True se nel modulo c'è qualcosa di diverso da ciò che è salvato. */
    val isDirty: Boolean get() = loaded && !readOnly && draft() != initial

    /**
     * Cambio di tipo (RB-TRX-02, RB-TRF-09): importo, data, descrizione e nota restano; la categoria
     * si azzera e non conta più come scelta a mano; i portafogli passano da un tipo all'altro.
     * Non fa comparire suggerimenti.
     */
    fun onTypeChange(value: MovementType) {
        if (readOnly || value == type) return
        if (value == MovementType.TRANSFER && !transferAvailable) return
        val previous = type
        when {
            // Il portafoglio di un'uscita diventa l'origine, quello di un'entrata o di un rimborso la destinazione.
            value == MovementType.TRANSFER -> {
                fromWalletId = walletId.takeIf { previous == MovementType.EXPENSE }
                toWalletId = walletId.takeIf { previous != MovementType.EXPENSE }
            }
            // L'origine diventa il portafoglio di un'uscita, la destinazione quello di un'entrata o di un rimborso.
            previous == MovementType.TRANSFER ->
                walletId = if (value == MovementType.EXPENSE) fromWalletId else toWalletId
        }
        type = value
        // RB-RMB-04: la competenza nasce uguale alla data arrivando a Rimborso e si perde lasciandolo.
        accrualDate = if (value == MovementType.REFUND) date else null
        // RB-RMB-04: tra Uscita e Rimborso la categoria resta, e resta scelta a mano se lo era.
        val sameCategories = setOf(previous, value) == setOf(MovementType.EXPENSE, MovementType.REFUND)
        if (!sameCategories) {
            categoryId = null
            manualCategoryId = null
        }
        fromFilledBySuggestion = false
        toFilledBySuggestion = false
        categoryError = false
        walletError = false
        fromError = false
        toError = false
        clearSuggestions()
        if (value != MovementType.TRANSFER && !sameCategories) {
            val forType = categoryType
            viewModelScope.launch { recentIds = movementRepository.recentCategoryIds(forType) }
        }
    }

    fun onAmountChange(value: String) {
        amountText = sanitizeAmountInput(value)
        amountError = false
    }

    fun onDescriptionChange(value: String) {
        // RB-TRX-13: i 100 caratteri si contano dopo la pulizia degli spazi.
        if (cleanDescription(value).length > MOVEMENT_DESCRIPTION_MAX || value.length > 2 * MOVEMENT_DESCRIPTION_MAX) return
        description = value
        refreshSuggestions()
    }

    /** Scelta dal campo Categoria, anche di una categoria appena creata: vale come scelta a mano. */
    fun onCategoryChosen(id: Long) {
        if (isTransfer) return
        categoryId = id
        manualCategoryId = id
        categoryError = false
        clearSuggestions()
    }

    /** RB-TRX-09: si riempiono descrizione e categoria; la scelta a mano resta quella che era. */
    fun onSuggestionChosen(suggestion: Suggestion) {
        description = suggestion.description
        categoryId = suggestion.categoryId
        categoryError = false
        clearSuggestions()
    }

    /**
     * RB-TRF-11: si riempiono la descrizione e i campi "Da" e "A" non ancora impostati; un
     * portafoglio già impostato non viene mai cambiato.
     */
    fun onTransferSuggestionChosen(suggestion: TransferSuggestion) {
        description = suggestion.description
        if (fromSetId == null) {
            fromWalletId = suggestion.fromWalletId
            fromFilledBySuggestion = true
            fromError = false
        }
        if (toSetId == null) {
            toWalletId = suggestion.toWalletId
            toFilledBySuggestion = true
            toError = false
        }
        clearSuggestions()
    }

    fun onWalletChosen(id: Long) {
        walletId = id
        walletError = false
    }

    /**
     * RB-TRF-12: scegliendo in "Da" il portafoglio che sta in "A" i due campi si scambiano.
     * Dopo la scelta (o lo scambio) contano come impostati i campi che contengono un portafoglio.
     */
    fun onFromWalletChosen(id: Long) {
        val previous = fromWalletId
        fromWalletId = id
        if (toWalletId == id) toWalletId = previous
        afterWalletChoice()
    }

    fun onToWalletChosen(id: Long) {
        val previous = toWalletId
        toWalletId = id
        if (fromWalletId == id) fromWalletId = previous
        afterWalletChoice()
    }

    private fun afterWalletChoice() {
        fromFilledBySuggestion = false
        toFilledBySuggestion = false
        if (fromWalletId != null) fromError = false
        if (toWalletId != null) toError = false
        clearSuggestions()
    }

    /** RB-RMB-03: finché la competenza è uguale alla data, la segue; se è diversa resta dov'è. */
    fun onDateChange(value: LocalDate) {
        if (isRefund && accrualDate == date) accrualDate = value
        date = value
    }

    fun onAccrualDateChange(value: LocalDate) {
        if (isRefund) accrualDate = value
    }

    fun onNoteChange(value: String) {
        note = value.take(MOVEMENT_NOTE_MAX)
    }

    private val fromSetId: Long? get() = fromWalletId.takeIf { !fromFilledBySuggestion }
    private val toSetId: Long? get() = toWalletId.takeIf { !toFilledBySuggestion }

    private fun clearSuggestions() {
        suggestions = emptyList()
        transferSuggestions = emptyList()
    }

    /** I suggerimenti compaiono solo quando cambia il testo della descrizione, e pescano dal tipo selezionato. */
    private fun refreshSuggestions() {
        if (readOnly) return
        val forType = type
        val typed = description
        viewModelScope.launch {
            if (forType == MovementType.TRANSFER) {
                val uses = transferUses ?: movementRepository.transferUses(movementId).also { transferUses = it }
                if (type == forType && description == typed) {
                    val names = wallets.associate { it.id to it.name }
                    transferSuggestions = transferSuggestions(typed, uses, names, fromSetId, toSetId)
                }
            } else {
                // RB-RMB-06: un rimborso pesca dalle uscite e dagli altri rimborsi.
                val uses = usesByType.getOrPut(forType) {
                    when (forType) {
                        MovementType.REFUND -> movementRepository.refundDescriptionUses(movementId)
                        MovementType.INCOME -> movementRepository.descriptionUses(CategoryType.INCOME, movementId)
                        else -> movementRepository.descriptionUses(CategoryType.EXPENSE, movementId)
                    }
                }
                if (type == forType && description == typed) {
                    suggestions = suggestions(typed, uses, categories, manualCategoryId)
                }
            }
        }
    }

    fun save() {
        if (!loaded || readOnly) return
        viewModelScope.launch {
            val draft = draft()
            amountError = !isValidAmount(draft.amount)
            if (isTransfer) {
                fromError = draft.walletId == null
                toError = draft.toWalletId == null
            } else {
                categoryError = draft.categoryId == null
                walletError = draft.walletId == null
            }
            if (amountError || categoryError || walletError || fromError || toError) return@launch
            val saved = movementRepository.save(movementId, draft)
            when (saved.result) {
                SaveMovementResult.SAVED -> {
                    savedId = saved.id
                    closed = true
                }
                SaveMovementResult.AMOUNT_INVALID -> amountError = true
                SaveMovementResult.CATEGORY_INVALID -> categoryError = true
                SaveMovementResult.WALLET_INVALID -> if (isTransfer) fromError = true else walletError = true
                SaveMovementResult.TO_WALLET_INVALID -> toError = true
                SaveMovementResult.READ_ONLY -> readOnly = true
            }
        }
    }

    fun delete() {
        val id = movementId ?: return
        viewModelScope.launch { if (movementRepository.delete(id)) closed = true }
    }

    private fun draft() = MovementDraft(
        type = type,
        amount = parseAmountInput(amountText),
        description = description,
        categoryId = categoryId.takeIf { !isTransfer },
        walletId = if (isTransfer) fromWalletId else walletId,
        toWalletId = toWalletId.takeIf { isTransfer },
        date = date,
        note = note,
        accrualDate = accrualDate.takeIf { isRefund },
    )
}
