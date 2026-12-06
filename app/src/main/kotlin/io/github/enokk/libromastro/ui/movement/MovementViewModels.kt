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
import io.github.enokk.libromastro.movement.MovementItem
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.movement.SaveMovementResult
import io.github.enokk.libromastro.movement.Suggestion
import io.github.enokk.libromastro.movement.cleanDescription
import io.github.enokk.libromastro.movement.isValidAmount
import io.github.enokk.libromastro.movement.proposedDate
import io.github.enokk.libromastro.movement.suggestions
import io.github.enokk.libromastro.settings.Settings
import io.github.enokk.libromastro.wallet.Wallet
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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

/**
 * Stato del modulo SCH-TRX-03 per uscite ed entrate. [movementId] null = nuova transazione,
 * con [initialWalletId] già impostato se si arriva dalla vista Portafoglio (RB-TRX-03).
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

    /** La transazione appena salvata: la vista la rende visibile al ritorno. */
    var savedId by mutableStateOf<Long?>(null)
        private set

    val isNew: Boolean get() = movementId == null

    /** RB-WAL-05: transazione di un portafoglio archiviato. */
    var readOnly by mutableStateOf(false)
        private set

    var type by mutableStateOf(CategoryType.EXPENSE)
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
    var walletId by mutableStateOf<Long?>(null)
        private set
    var walletError by mutableStateOf(false)
        private set
    var date by mutableStateOf(today)
        private set
    var note by mutableStateOf("")
        private set

    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set

    private var categories by mutableStateOf<List<Category>>(emptyList())
    private var wallets by mutableStateOf<List<Wallet>>(emptyList())
    private var recentIds by mutableStateOf<List<Long>>(emptyList())

    /** RB-TRX-09: la categoria scelta dal campo Categoria da quando il modulo è aperto. */
    private var manualCategoryId: Long? = null
    private val usesByType = mutableMapOf<CategoryType, List<DescriptionUse>>()
    private var initial: MovementDraft? = null

    val category: Category? get() = categoryId?.let { id -> categories.find { it.id == id } }
    val categoryName: String? get() = category?.let { fullName(it, categories) }
    val wallet: Wallet? get() = walletId?.let { id -> wallets.find { it.id == id } }

    /** RB-TRX-03: si scelgono solo portafogli attivi, nel loro ordine. */
    val selectableWallets: List<Wallet> get() = activeWallets(wallets)

    /** SCH-CAT-05: "Tutte", solo del tipo scelto come verso (RB-TRX-02). */
    val categoryTree: List<CategoryNode> get() = categoryTree(categories, type)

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
                type = if (movement.type == MovementType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                amountText = amountToInput(movement.amount)
                description = movement.description
                categoryId = movement.categoryId
                walletId = movement.walletId
                date = movement.date
                note = movement.note
            }
            recentIds = movementRepository.recentCategoryIds(type)
            initial = draft()
            loaded = true
            // Una categoria creata dal modulo ("Nuova categoria") deve comparire subito.
            launch { categoryRepository.categories().collect { categories = it } }
        }
    }

    /** True se nel modulo c'è qualcosa di diverso da ciò che è salvato. */
    val isDirty: Boolean get() = loaded && !readOnly && draft() != initial

    /** RB-TRX-02: cambiare verso azzera la categoria, che non conta più come scelta a mano. */
    fun onTypeChange(value: CategoryType) {
        if (readOnly || value == type) return
        type = value
        categoryId = null
        manualCategoryId = null
        suggestions = emptyList()
        viewModelScope.launch { recentIds = movementRepository.recentCategoryIds(value) }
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
        categoryId = id
        manualCategoryId = id
        categoryError = false
        suggestions = emptyList()
    }

    /** RB-TRX-09: si riempiono descrizione e categoria; la scelta a mano resta quella che era. */
    fun onSuggestionChosen(suggestion: Suggestion) {
        description = suggestion.description
        categoryId = suggestion.categoryId
        categoryError = false
        suggestions = emptyList()
    }

    fun onWalletChosen(id: Long) {
        walletId = id
        walletError = false
    }

    fun onDateChange(value: LocalDate) {
        date = value
    }

    fun onNoteChange(value: String) {
        note = value.take(MOVEMENT_NOTE_MAX)
    }

    private fun refreshSuggestions() {
        if (readOnly) return
        val forType = type
        val typed = description
        viewModelScope.launch {
            val uses = usesByType.getOrPut(forType) { movementRepository.descriptionUses(forType, movementId) }
            if (type == forType && description == typed) {
                suggestions = suggestions(typed, uses, categories, manualCategoryId)
            }
        }
    }

    fun save() {
        if (!loaded || readOnly) return
        viewModelScope.launch {
            val draft = draft()
            amountError = !isValidAmount(draft.amount)
            categoryError = draft.categoryId == null
            walletError = draft.walletId == null
            if (amountError || categoryError || walletError) return@launch
            val saved = movementRepository.save(movementId, draft)
            when (saved.result) {
                SaveMovementResult.SAVED -> {
                    savedId = saved.id
                    closed = true
                }
                SaveMovementResult.AMOUNT_INVALID -> amountError = true
                SaveMovementResult.CATEGORY_INVALID -> categoryError = true
                SaveMovementResult.WALLET_INVALID -> walletError = true
                SaveMovementResult.READ_ONLY -> readOnly = true
            }
        }
    }

    fun delete() {
        val id = movementId ?: return
        viewModelScope.launch { if (movementRepository.delete(id)) closed = true }
    }

    private fun draft() = MovementDraft(
        type = if (type == CategoryType.INCOME) MovementType.INCOME else MovementType.EXPENSE,
        amount = parseAmountInput(amountText),
        description = description,
        categoryId = categoryId,
        walletId = walletId,
        date = date,
        note = note,
    )
}
