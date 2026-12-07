package io.github.enokk.libromastro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.ui.category.CategoryFormScreen
import io.github.enokk.libromastro.ui.category.CategoryFormViewModel
import io.github.enokk.libromastro.ui.category.CategoryListScreen
import io.github.enokk.libromastro.ui.category.CategoryListViewModel
import io.github.enokk.libromastro.ui.common.AmountsVisibility
import io.github.enokk.libromastro.ui.common.LocalAmountsVisibility
import io.github.enokk.libromastro.ui.manage.ManageScreen
import io.github.enokk.libromastro.ui.movement.MovementFormScreen
import io.github.enokk.libromastro.movement.OpenMonths
import io.github.enokk.libromastro.settings.MainView
import io.github.enokk.libromastro.ui.movement.ArchivedWalletScreen
import io.github.enokk.libromastro.ui.movement.ArchivedWalletViewModel
import io.github.enokk.libromastro.ui.movement.MovementFormViewModel
import io.github.enokk.libromastro.ui.movement.SearchScreen
import io.github.enokk.libromastro.ui.movement.SearchViewModel
import io.github.enokk.libromastro.ui.movement.TotalViewScreen
import io.github.enokk.libromastro.ui.movement.TotalViewViewModel
import io.github.enokk.libromastro.ui.movement.WalletViewScreen
import io.github.enokk.libromastro.ui.movement.WalletViewViewModel
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.ui.wallet.WalletFormScreen
import io.github.enokk.libromastro.ui.wallet.WalletFormViewModel
import io.github.enokk.libromastro.ui.wallet.WalletListScreen
import io.github.enokk.libromastro.ui.wallet.WalletListViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LibroMastroApp).container
        val versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

        // RB-NAV-03: la data si rilegge ogni volta che l'app torna in primo piano e allo scoccare della mezzanotte.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    container.today.refresh()
                    delay(container.today.millisToNextDay())
                }
            }
        }

        setContent {
            LibroMastroTheme {
                // RB-NAV-01: si apre sull'ultima vista usata; finché non è stata letta non si mostra nulla.
                val start by produceState<MainView?>(null) { value = container.settings.lastView.first() }
                // RB-NAS-02: anche la scelta sugli importi nascosti va letta prima di mostrare un saldo.
                val amountsHidden by produceState<Boolean?>(null) { container.settings.amountsHidden.collect { value = it } }
                val scope = rememberCoroutineScope()
                Surface(Modifier.fillMaxSize()) {
                    val view = start
                    val hidden = amountsHidden
                    if (view != null && hidden != null) {
                        val visibility = AmountsVisibility(hidden) { scope.launch { container.settings.setAmountsHidden(!hidden) } }
                        CompositionLocalProvider(LocalAmountsVisibility provides visibility) {
                            AppNavigation(container, versionName, view)
                        }
                    }
                }
            }
        }
    }
}

/** SCH-TRX-01. */
@Serializable
data object WalletViewKey : NavKey

/** SCH-TRX-05. */
@Serializable
data object TotalViewKey : NavKey

/** SCH-NAV-01. */
@Serializable
data object ManageKey : NavKey

/** SCH-WAL-06. */
@Serializable
data class ArchivedWalletKey(val walletId: Long) : NavKey

/** SCH-WAL-01. */
@Serializable
data object WalletListKey : NavKey

/** SCH-WAL-03; [walletId] null = nuovo portafoglio. */
@Serializable
data class WalletFormKey(val walletId: Long? = null) : NavKey

/** SCH-CAT-01. */
@Serializable
data object CategoryListKey : NavKey

/**
 * SCH-CAT-03; [categoryId] null = nuova categoria, di uscita se [expense], altrimenti di entrata.
 * [fromMovement]: aperta da "Nuova categoria" nel modulo di una transazione (SCH-CAT-05).
 */
@Serializable
data class CategoryFormKey(
    val categoryId: Long? = null,
    val expense: Boolean = true,
    val fromMovement: Boolean = false,
) : NavKey

/**
 * SCH-TRX-03; [movementId] null = nuova transazione, con [walletId] già impostato (RB-TRX-03).
 * [fromSearch]: aperta dai risultati della ricerca, a cui si torna senza toccare le viste (RB-RIC-07).
 */
@Serializable
data class MovementFormKey(val movementId: Long? = null, val walletId: Long? = null, val fromSearch: Boolean = false) : NavKey

/** SCH-RIC-01. */
@Serializable
data object SearchKey : NavKey

/**
 * Tocco su una voce della barra in basso, da una delle tre schermate principali (RB-NAV-04).
 * In fondo alla pila c'è sempre Portafoglio o Totale; Gestione, quando è aperta, sta sopra.
 */
internal fun selectMainScreen(backStack: MutableList<NavKey>, key: NavKey) {
    if (key == ManageKey) {
        if (backStack.last() != ManageKey) backStack.add(ManageKey)
    } else {
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (backStack[0] != key) backStack[0] = key
    }
}

/** Barra in basso a tre voci (DF §8.2); l'app si apre sull'ultima vista usata (RB-NAV-01). */
@Composable
private fun AppNavigation(container: AppContainer, versionName: String, start: MainView) {
    val backStack = rememberNavBackStack(if (start == MainView.TOTAL) TotalViewKey else WalletViewKey)
    val goBack: () -> Unit = { backStack.removeLastOrNull() }
    val scope = rememberCoroutineScope()
    // DF §5.3: i mesi aperti di ogni vista valgono finché l'app resta aperta.
    val openMonths = remember { OpenMonths() }

    // La transazione appena salvata, che la vista deve rendere visibile al ritorno dal modulo.
    var savedMovementId by remember { mutableStateOf<Long?>(null) }
    // La categoria appena creata da "Nuova categoria", che il modulo della transazione deve scegliere.
    var newCategoryId by remember { mutableStateOf<Long?>(null) }

    // RB-NAV-04: Portafoglio e Totale stanno da sole in fondo alla pila, e da lì indietro esce dall'app;
    // Gestione si apre sopra la vista da cui si arriva, e indietro torna a quella.
    val mainBar: @Composable (NavKey) -> Unit = { current ->
        MainBar(
            current,
            onSelect = { key ->
                selectMainScreen(backStack, key)
                // RB-NAV-01: si ricorda l'ultima tra Portafoglio e Totale; Gestione no.
                when (key) {
                    WalletViewKey -> scope.launch { container.settings.setLastView(MainView.WALLET) }
                    TotalViewKey -> scope.launch { container.settings.setLastView(MainView.TOTAL) }
                    else -> Unit
                }
            },
        )
    }

    NavDisplay(
        backStack = backStack,
        onBack = goBack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<WalletViewKey> {
                val viewModel = viewModel<WalletViewViewModel>(
                    factory = viewModelFactory {
                        initializer {
                            WalletViewViewModel(
                                container.walletRepository, container.movementRepository, container.settings,
                                container.today.date, openMonths,
                            )
                        }
                    },
                )
                val state by viewModel.state.collectAsStateWithLifecycle()
                // SCH-TRX-03, "Salva": al ritorno il mese del movimento salvato è aperto e la riga visibile.
                LaunchedEffect(savedMovementId) { savedMovementId?.let(viewModel::reveal) }
                WalletViewScreen(
                    state = state,
                    onSelectWallet = viewModel::selectWallet,
                    onNewMovement = { walletId ->
                        savedMovementId = null
                        backStack.add(MovementFormKey(walletId = walletId))
                    },
                    onOpenMovement = { id ->
                        savedMovementId = null
                        backStack.add(MovementFormKey(movementId = id))
                    },
                    onCreateWallet = { backStack.add(WalletFormKey()) },
                    onOpenWallets = { backStack.add(WalletListKey) },
                    onToggleMonth = viewModel::toggleMonth,
                    showMovementId = savedMovementId,
                    onMovementShown = { savedMovementId = null },
                    onSearch = { backStack.add(SearchKey) },
                    bottomBar = { mainBar(WalletViewKey) },
                )
            }
            entry<TotalViewKey> {
                val viewModel = viewModel<TotalViewViewModel>(
                    factory = viewModelFactory {
                        initializer {
                            TotalViewViewModel(
                                container.walletRepository, container.movementRepository, container.settings,
                                container.today.date, openMonths,
                            )
                        }
                    },
                )
                val state by viewModel.state.collectAsStateWithLifecycle()
                LaunchedEffect(savedMovementId) { savedMovementId?.let(viewModel::reveal) }
                TotalViewScreen(
                    state = state,
                    // RB-TRX-03: dalla vista Totale il portafoglio è da scegliere.
                    onNewMovement = {
                        savedMovementId = null
                        backStack.add(MovementFormKey())
                    },
                    onOpenMovement = { id ->
                        savedMovementId = null
                        backStack.add(MovementFormKey(movementId = id))
                    },
                    onCreateWallet = { backStack.add(WalletFormKey()) },
                    onOpenWallets = { backStack.add(WalletListKey) },
                    onToggleMonth = viewModel::toggleMonth,
                    showMovementId = savedMovementId,
                    onMovementShown = { savedMovementId = null },
                    onSearch = { backStack.add(SearchKey) },
                    bottomBar = { mainBar(TotalViewKey) },
                )
            }
            entry<SearchKey> {
                val viewModel = viewModel<SearchViewModel>(
                    factory = viewModelFactory {
                        initializer { SearchViewModel(container.movementRepository, container.settings, container.today.date) }
                    },
                )
                val query by viewModel.query.collectAsStateWithLifecycle()
                val state by viewModel.state.collectAsStateWithLifecycle()
                SearchScreen(
                    query = query,
                    state = state,
                    onQueryChange = viewModel::onQueryChange,
                    onOpenMovement = { id -> backStack.add(MovementFormKey(movementId = id, fromSearch = true)) },
                    onBack = goBack,
                )
            }
            entry<ManageKey> {
                val monthStartDay by remember { container.settings.monthStartDay.map<Int, Int?> { it } }
                    .collectAsStateWithLifecycle(null)
                ManageScreen(
                    versionName = versionName,
                    monthStartDay = monthStartDay,
                    onOpenWallets = { backStack.add(WalletListKey) },
                    onOpenCategories = { backStack.add(CategoryListKey) },
                    onMonthStartDayChange = { day -> scope.launch { container.settings.setMonthStartDay(day) } },
                    bottomBar = { mainBar(ManageKey) },
                )
            }
            entry<ArchivedWalletKey> { key ->
                val viewModel = viewModel<ArchivedWalletViewModel>(
                    factory = viewModelFactory {
                        initializer {
                            ArchivedWalletViewModel(
                                container.walletRepository, container.movementRepository, container.settings,
                                container.today.date, key.walletId,
                            )
                        }
                    },
                )
                val state by viewModel.state.collectAsStateWithLifecycle()
                ArchivedWalletScreen(
                    state = state,
                    onBack = goBack,
                    // RB-WAL-05: il movimento si apre in sola lettura.
                    onOpenMovement = { id -> backStack.add(MovementFormKey(movementId = id)) },
                    onToggleMonth = viewModel::toggleMonth,
                )
            }
            entry<WalletListKey> {
                val viewModel = viewModel<WalletListViewModel>(
                    factory = viewModelFactory { initializer { WalletListViewModel(container.walletRepository, container.today.date) } },
                )
                val state by viewModel.state.collectAsStateWithLifecycle()
                WalletListScreen(
                    state = state,
                    onNewWallet = { backStack.add(WalletFormKey()) },
                    onOpenWallet = { id -> backStack.add(WalletFormKey(id)) },
                    onReorder = viewModel::reorder,
                    onBack = goBack,
                )
            }
            entry<WalletFormKey> { key ->
                val viewModel = viewModel<WalletFormViewModel>(
                    factory = viewModelFactory {
                        initializer { WalletFormViewModel(container.walletRepository, key.walletId) }
                    },
                )
                WalletFormScreen(
                    viewModel = viewModel,
                    onClose = goBack,
                    onOpenMovements = { id -> backStack.add(ArchivedWalletKey(id)) },
                )
            }
            entry<CategoryListKey> {
                val viewModel = viewModel<CategoryListViewModel>(
                    factory = viewModelFactory { initializer { CategoryListViewModel(container.categoryRepository) } },
                )
                val state by viewModel.state.collectAsStateWithLifecycle()
                CategoryListScreen(
                    state = state,
                    onBack = goBack,
                    onNewCategory = { type -> backStack.add(CategoryFormKey(expense = type == CategoryType.EXPENSE)) },
                    onOpenCategory = { id -> backStack.add(CategoryFormKey(id)) },
                )
            }
            entry<CategoryFormKey> { key ->
                val viewModel = viewModel<CategoryFormViewModel>(
                    factory = viewModelFactory {
                        initializer {
                            CategoryFormViewModel(
                                repository = container.categoryRepository,
                                categoryId = key.categoryId,
                                initialType = if (key.expense) CategoryType.EXPENSE else CategoryType.INCOME,
                                typeFixed = key.fromMovement,
                            )
                        }
                    },
                )
                CategoryFormScreen(
                    viewModel = viewModel,
                    onClose = goBack,
                    onSaved = { id -> if (key.fromMovement) newCategoryId = id },
                )
            }
            entry<MovementFormKey> { key ->
                val viewModel = viewModel<MovementFormViewModel>(
                    factory = viewModelFactory {
                        initializer {
                            MovementFormViewModel(
                                movementRepository = container.movementRepository,
                                walletRepository = container.walletRepository,
                                categoryRepository = container.categoryRepository,
                                movementId = key.movementId,
                                initialWalletId = key.walletId,
                            )
                        }
                    },
                )
                // RB-NAV-02: la categoria appena creata risulta subito scelta nella transazione in corso.
                LaunchedEffect(newCategoryId) {
                    newCategoryId?.let { id ->
                        viewModel.onCategoryChosen(id)
                        newCategoryId = null
                    }
                }
                MovementFormScreen(
                    viewModel = viewModel,
                    onClose = goBack,
                    // RB-RIC-07: dalla ricerca si torna alla ricerca, e la vista sotto resta com'era.
                    onSaved = { id -> if (!key.fromSearch) savedMovementId = id },
                    onNewCategory = { type ->
                        backStack.add(CategoryFormKey(expense = type == CategoryType.EXPENSE, fromMovement = true))
                    },
                )
            }
        },
    )
}

/** Barra in basso (DF §8.2): Portafoglio, Totale, Gestione. */
@Composable
private fun MainBar(current: NavKey, onSelect: (NavKey) -> Unit) {
    NavigationBar {
        NavigationBarItem(
            selected = current == WalletViewKey,
            onClick = { onSelect(WalletViewKey) },
            icon = { Icon(painterResource(R.drawable.sym_wallet), contentDescription = null) },
            label = { Text(stringResource(R.string.barra_portafoglio)) },
        )
        NavigationBarItem(
            selected = current == TotalViewKey,
            onClick = { onSelect(TotalViewKey) },
            icon = { Icon(painterResource(R.drawable.sym_euro), contentDescription = null) },
            label = { Text(stringResource(R.string.barra_totale)) },
        )
        NavigationBarItem(
            selected = current == ManageKey,
            onClick = { onSelect(ManageKey) },
            icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
            label = { Text(stringResource(R.string.gestione_titolo)) },
        )
    }
}
