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
        setContent {
            LibroMastroTheme {
                AppNavigation(container)
            }
        }
    }
}

/** SCH-WAL-01. */
@Serializable
data object WalletListKey : NavKey

/** SCH-WAL-03; [walletId] null = nuovo portafoglio. */
@Serializable
data class WalletFormKey(val walletId: Long? = null) : NavKey

/*
 * Tappa B2: l'app si apre direttamente sulla gestione dei portafogli. La barra in basso con
 * Portafoglio, Totale e Gestione (DF §8) arriva alla tappa B7.
 */
@Composable
private fun AppNavigation(container: AppContainer) {
    val backStack = rememberNavBackStack(WalletListKey)
    val goBack: () -> Unit = { backStack.removeLastOrNull() }

    NavDisplay(
        backStack = backStack,
        onBack = goBack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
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
        },
    )
}
