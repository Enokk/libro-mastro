package io.github.enokk.libromastro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

/** SCH-CAT-03; [categoryId] null = nuova categoria, di uscita se [expense], altrimenti di entrata. */
@Serializable
data class CategoryFormKey(val categoryId: Long? = null, val expense: Boolean = true) : NavKey

/*
 * Fino alla tappa B7 l'app si apre su Gestione, da cui si raggiungono portafogli e categorie.
 * La barra in basso con Portafoglio, Totale e Gestione (DF §8) arriva alla tappa B7.
 */
@Composable
private fun AppNavigation(container: AppContainer, versionName: String) {
    val backStack = rememberNavBackStack(ManageKey)
    val goBack: () -> Unit = { backStack.removeLastOrNull() }

    NavDisplay(
        backStack = backStack,
        onBack = goBack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<ManageKey> {
                ManageScreen(
                    versionName = versionName,
                    onOpenWallets = { backStack.add(WalletListKey) },
                    onOpenCategories = { backStack.add(CategoryListKey) },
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
                            )
                        }
                    },
                )
                CategoryFormScreen(viewModel = viewModel, onClose = goBack)
            }
        },
    )
}
