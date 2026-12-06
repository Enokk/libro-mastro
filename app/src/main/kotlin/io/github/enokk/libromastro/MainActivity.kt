package io.github.enokk.libromastro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import io.github.enokk.libromastro.ui.manage.ManageScreen
import io.github.enokk.libromastro.ui.movement.MovementFormScreen
import io.github.enokk.libromastro.ui.movement.MovementFormViewModel
import io.github.enokk.libromastro.ui.movement.WalletViewScreen
import io.github.enokk.libromastro.ui.movement.WalletViewViewModel
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.ui.wallet.WalletFormScreen
import io.github.enokk.libromastro.ui.wallet.WalletFormViewModel
import io.github.enokk.libromastro.ui.wallet.WalletListScreen
import io.github.enokk.libromastro.ui.wallet.WalletListViewModel
import kotlinx.serialization.Serializable

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LibroMastroApp).container
        val versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            LibroMastroTheme {
                AppNavigation(container, versionName)
            }
        }
    }
}

/** SCH-TRX-01. */
@Serializable
data object WalletViewKey : NavKey

/** SCH-NAV-01. */
@Serializable
data object ManageKey : NavKey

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

/** SCH-TRX-03; [movementId] null = nuova transazione, con [walletId] già impostato (RB-TRX-03). */
@Serializable
data class MovementFormKey(val movementId: Long? = null, val walletId: Long? = null) : NavKey

/*
 * Fino alla tappa B7 la barra in basso ha due voci, Portafoglio e Gestione: la voce Totale
 * (DF §8) arriva con la vista Totale. L'app si apre sulla vista Portafoglio.
 */
@Composable
private fun AppNavigation(container: AppContainer, versionName: String) {
    val backStack = rememberNavBackStack(WalletViewKey)
    val goBack: () -> Unit = { backStack.removeLastOrNull() }

    // La transazione appena salvata, che la vista deve rendere visibile al ritorno dal modulo.
    var savedMovementId by remember { mutableStateOf<Long?>(null) }
    // La categoria appena creata da "Nuova categoria", che il modulo della transazione deve scegliere.
    var newCategoryId by remember { mutableStateOf<Long?>(null) }

    // Le schermate principali stanno sempre da sole in fondo alla pila: indietro esce dall'app (RB-NAV-04).
    val mainBar: @Composable (NavKey) -> Unit = { current ->
        MainBar(current, onSelect = { key -> if (current != key) backStack[0] = key })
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
                            WalletViewViewModel(container.walletRepository, container.movementRepository, container.settings)
                        }
                    },
                )
                val state by viewModel.state.collectAsStateWithLifecycle()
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
                    onLoadMore = viewModel::loadMore,
                    showMovementId = savedMovementId,
                    onMovementShown = { savedMovementId = null },
                    bottomBar = { mainBar(WalletViewKey) },
                )
            }
            entry<ManageKey> {
                ManageScreen(
                    versionName = versionName,
                    onOpenWallets = { backStack.add(WalletListKey) },
                    onOpenCategories = { backStack.add(CategoryListKey) },
                    bottomBar = { mainBar(ManageKey) },
                )
            }
            entry<WalletListKey> {
                val viewModel = viewModel<WalletListViewModel>(
                    factory = viewModelFactory { initializer { WalletListViewModel(container.walletRepository) } },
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
                WalletFormScreen(viewModel = viewModel, onClose = goBack)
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
                    onSaved = { id -> savedMovementId = id },
                    onNewCategory = { type ->
                        backStack.add(CategoryFormKey(expense = type == CategoryType.EXPENSE, fromMovement = true))
                    },
                )
            }
        },
    )
}

/** Barra in basso (DF §8.2), per ora senza la voce Totale. */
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
            selected = current == ManageKey,
            onClick = { onSelect(ManageKey) },
            icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
            label = { Text(stringResource(R.string.gestione_titolo)) },
        )
    }
}
