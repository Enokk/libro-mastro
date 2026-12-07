package io.github.enokk.libromastro.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.enokk.libromastro.ManageKey
import io.github.enokk.libromastro.TotalViewKey
import io.github.enokk.libromastro.WalletViewKey
import io.github.enokk.libromastro.selectMainScreen
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.ui.manage.ManageScreen
import io.github.enokk.libromastro.ui.movement.TotalViewScreen
import io.github.enokk.libromastro.ui.movement.TotalViewState
import io.github.enokk.libromastro.ui.movement.TotalViewStatus
import io.github.enokk.libromastro.ui.movement.WalletViewScreen
import io.github.enokk.libromastro.ui.movement.WalletViewState
import io.github.enokk.libromastro.ui.movement.WalletViewStatus
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.ui.wallet.WalletFormScreen
import io.github.enokk.libromastro.ui.wallet.WalletFormViewModel
import io.github.enokk.libromastro.wallet.WalletRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Le regole di navigazione che si provano toccando le schermate: RB-NAV-02 e RB-NAV-04. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-port-notnight-420dpi")
class NavigationRulesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: LibroMastroDatabase
    private lateinit var wallets: WalletRepository

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wallets = WalletRepository(db)
    }

    @After
    fun tearDown() {
        repeat(5) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        db.close()
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { LibroMastroTheme { content() } }
        compose.waitForIdle()
    }

    private fun await(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun systemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    // RB-NAV-02: nessun tutorial; senza portafogli le due viste invitano a creare il primo.
    @Test
    fun emptyViews_inviteToCreateTheFirstWallet() {
        var created = 0
        show {
            WalletViewScreen(
                state = WalletViewState(WalletViewStatus.NO_WALLETS), onSelectWallet = {}, onNewMovement = {},
                onOpenMovement = {}, onCreateWallet = { created++ }, onOpenWallets = {}, onToggleMonth = {},
            )
        }
        assertTrue(shown("Crea il tuo primo portafoglio"))
        compose.onNodeWithText("Nuovo portafoglio").performClick()
        compose.waitForIdle()
        assertEquals(1, created)
    }

    @Test
    fun emptyTotalView_invitesToCreateTheFirstWallet() {
        var created = 0
        show {
            TotalViewScreen(
                state = TotalViewState(TotalViewStatus.NO_WALLETS), onNewMovement = {}, onOpenMovement = {},
                onCreateWallet = { created++ }, onOpenWallets = {}, onToggleMonth = {},
            )
        }
        assertTrue(shown("Crea il tuo primo portafoglio"))
        compose.onNodeWithText("Nuovo portafoglio").performClick()
        compose.waitForIdle()
        assertEquals(1, created)
    }

    // RB-NAV-04: Gestione si apre sopra la vista da cui si arriva, così indietro torna a quella;
    // Portafoglio e Totale restano da sole, e da lì indietro esce dall'app.
    @Test
    fun manage_opensOverTheViewItCameFrom() {
        val stack = mutableListOf<NavKey>(WalletViewKey)
        selectMainScreen(stack, TotalViewKey)
        assertEquals(listOf<NavKey>(TotalViewKey), stack)

        selectMainScreen(stack, ManageKey)
        assertEquals(listOf(TotalViewKey, ManageKey), stack)
        // Toccare di nuovo Gestione non la apre due volte.
        selectMainScreen(stack, ManageKey)
        assertEquals(listOf(TotalViewKey, ManageKey), stack)
        // Indietro: si torna alla vista Totale.
        stack.removeAt(stack.lastIndex)
        assertEquals(listOf<NavKey>(TotalViewKey), stack)

        // Da Gestione si passa a un'altra vista dalla barra: Gestione non resta sotto.
        selectMainScreen(stack, ManageKey)
        selectMainScreen(stack, WalletViewKey)
        assertEquals(listOf<NavKey>(WalletViewKey), stack)
        selectMainScreen(stack, ManageKey)
        selectMainScreen(stack, WalletViewKey)
        assertEquals(listOf<NavKey>(WalletViewKey), stack)
    }

    // RB-NAV-04: in un modulo senza modifiche la freccia indietro chiude subito (il tasto del telefono lo gestisce la navigazione).
    @Test
    fun back_inAnUntouchedForm_closesAtOnce() {
        var closed = 0
        val viewModel = WalletFormViewModel(wallets, null)
        show { WalletFormScreen(viewModel, onClose = { closed++ }) }
        await { viewModel.loaded }
        compose.onNodeWithContentDescription("Indietro").performClick()
        compose.waitForIdle()
        assertEquals(1, closed)
        assertFalse(shown("Scartare le modifiche?"))
    }

    // RB-NAV-04: con modifiche non salvate, freccia e tasto indietro chiedono "Scartare le modifiche?".
    @Test
    fun back_inAChangedForm_asksBeforeDiscarding() {
        var closed = 0
        val viewModel = WalletFormViewModel(wallets, null)
        show { WalletFormScreen(viewModel, onClose = { closed++ }) }
        await { viewModel.loaded }
        compose.onNodeWithText("Nome").performTextInput("Conto")
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Indietro").performClick()
        compose.waitForIdle()
        assertTrue(shown("Scartare le modifiche?"))
        assertEquals(0, closed)
        // "Annulla" torna al modulo con le modifiche intatte.
        compose.onNodeWithText("Annulla").performClick()
        compose.waitForIdle()
        assertFalse(shown("Scartare le modifiche?"))
        assertEquals("Conto", viewModel.name)

        systemBack()
        assertTrue(shown("Scartare le modifiche?"))
        compose.onNodeWithText("Scarta").performClick()
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    // RB-NAV-04: in una finestra il tasto indietro equivale ad "Annulla": chiude senza applicare nulla.
    @Test
    fun back_inTheStartDayDialog_cancels() {
        var chosen: Int? = null
        show { ManageScreen("1.0.0", 1, {}, {}, { chosen = it }) }
        compose.onNodeWithText("Giorno d'inizio del mese").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("27").performClick()
        compose.waitForIdle()
        Espresso.pressBack()
        compose.waitForIdle()
        assertFalse(shown("Conferma"))
        assertEquals(null, chosen)
    }
}
