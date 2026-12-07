package io.github.enokk.libromastro.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.enokk.libromastro.category.CategoryDraft
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.movement.MovementDraft
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.ui.category.CategoryFormScreen
import io.github.enokk.libromastro.ui.category.CategoryFormViewModel
import io.github.enokk.libromastro.ui.movement.MovementFormScreen
import io.github.enokk.libromastro.ui.movement.MovementFormViewModel
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.ui.wallet.WalletFormScreen
import io.github.enokk.libromastro.ui.wallet.WalletFormViewModel
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

/** RB-GEN-04: la "X" che svuota i cinque campi di testo libero. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-port-notnight-420dpi")
class ClearTextTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 26)
    private val now = LocalDateTime.of(2026, 11, 26, 10, 0)
    private lateinit var db: LibroMastroDatabase
    private lateinit var wallets: WalletRepository
    private lateinit var categories: CategoryRepository
    private lateinit var movements: MovementRepository

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wallets = WalletRepository(db)
        categories = CategoryRepository(db)
        movements = MovementRepository(db)
    }

    @After
    fun tearDown() {
        repeat(5) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        db.close()
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun shot(name: String) = captureScreenRoboImage("build/schermate/$name.png")

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { LibroMastroTheme { content() } }
        compose.waitForIdle()
    }

    private fun await(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun hasClear(field: String) =
        compose.onAllNodes(hasContentDescription("Svuota $field")).fetchSemanticsNodes().isNotEmpty()

    private fun clear(field: String) {
        compose.onNodeWithContentDescription("Svuota $field").performClick()
        compose.waitForIdle()
    }

    private fun wallet(name: String, note: String = ""): Long = runBlocking {
        wallets.save(null, WalletDraft(name, null, 0, 0, true, note))
        wallets.wallets(today).first().first { it.name == name }.id
    }

    private fun category(name: String): Long = runBlocking {
        val draft = CategoryDraft(name, CategoryType.EXPENSE, null, null, 0)
        categories.save(null, draft)
        categories.idOf(draft)!!
    }

    private fun movement(walletId: Long, categoryId: Long, description: String, note: String): Long = runBlocking {
        movements.save(
            null, MovementDraft(MovementType.EXPENSE, 10_00, description, categoryId, walletId, null, today, note), now = 1,
        ).id!!
    }

    // Portafoglio: la X c'è solo sui campi pieni, svuota Nome e Nota, non c'è sul Saldo iniziale.
    @Test
    fun wallet_nameAndNote_areClearedByTheX() {
        val viewModel = WalletFormViewModel(wallets, wallet("Conto BPM", note = "Conto di casa"))
        show { WalletFormScreen(viewModel, onClose = {}) }
        await { viewModel.loaded }
        compose.waitForIdle()
        assertTrue(hasClear("Nome"))
        assertTrue(hasClear("Nota"))
        assertFalse(hasClear("Saldo iniziale"))
        shot("svuota-portafoglio-chiaro")

        clear("Nota")
        assertEquals("", viewModel.note)
        assertFalse(hasClear("Nota"))
        clear("Nome")
        assertEquals("", viewModel.name)
        assertFalse(hasClear("Nome"))

        // Il campo svuotato è una modifica non salvata, e il nome vuoto dà il solito errore.
        compose.onNodeWithText("Salva").performClick()
        await { compose.onAllNodes(androidx.compose.ui.test.hasText("Inserisci un nome")).fetchSemanticsNodes().isNotEmpty() }
    }

    // Portafoglio nuovo: campi vuoti, nessuna X; compare appena si scrive.
    @Test
    fun wallet_emptyFields_haveNoX() {
        val viewModel = WalletFormViewModel(wallets, null)
        show { WalletFormScreen(viewModel, onClose = {}) }
        await { viewModel.loaded }
        assertFalse(hasClear("Nome"))
        assertFalse(hasClear("Nota"))
        compose.onNodeWithText("Nome").performTextInput("Contanti")
        compose.waitForIdle()
        assertTrue(hasClear("Nome"))
    }

    @Test
    fun category_name_isClearedByTheX() {
        val viewModel = CategoryFormViewModel(categories, category("Spesa"), CategoryType.EXPENSE)
        show { CategoryFormScreen(viewModel, onClose = {}) }
        await { viewModel.loaded }
        compose.waitForIdle()
        clear("Nome")
        assertEquals("", viewModel.name)
        assertFalse(hasClear("Nome"))
    }

    // Movimento: X su Descrizione e Nota, non sull'Importo; svuotare la descrizione chiude i suggerimenti.
    @Test
    fun movement_descriptionAndNote_areClearedByTheX() {
        val conto = wallet("Conto BPM")
        val spesa = category("Spesa")
        movement(conto, spesa, "Esselunga", "")
        val id = movement(conto, spesa, "Esselunga via Roma", "Con i buoni")
        val viewModel = MovementFormViewModel(movements, wallets, categories, id, null, now)
        show { MovementFormScreen(viewModel, onClose = {}) }
        await { viewModel.loaded }
        compose.waitForIdle()
        assertTrue(hasClear("Descrizione"))
        assertTrue(hasClear("Nota"))
        assertFalse(hasClear("Importo"))
        shot("svuota-movimento-chiaro")

        compose.runOnUiThread { viewModel.onDescriptionChange("Esse") }
        await { viewModel.suggestions.isNotEmpty() }
        clear("Descrizione")
        assertEquals("", viewModel.description)
        await { viewModel.suggestions.isEmpty() }
        assertFalse(hasClear("Descrizione"))
        clear("Nota")
        assertEquals("", viewModel.note)
    }

    // Movimento di un portafoglio archiviato: sola lettura, nessuna X (RB-WAL-05).
    @Test
    fun movement_ofAnArchivedWallet_hasNoX() {
        val conto = wallet("Vecchio conto")
        val id = movement(conto, category("Spesa"), "Esselunga", "Con i buoni")
        runBlocking { assertTrue(wallets.archive(conto)) }
        val viewModel = MovementFormViewModel(movements, wallets, categories, id, null, now)
        show { MovementFormScreen(viewModel, onClose = {}) }
        await { viewModel.loaded }
        compose.waitForIdle()
        assertEquals("Esselunga", viewModel.description)
        assertFalse(hasClear("Descrizione"))
        assertFalse(hasClear("Nota"))
        // SCH-TRX-03: in sola lettura nessun campo si seleziona, nemmeno toccandolo.
        compose.onNodeWithText("Esselunga").assertIsNotEnabled()
        compose.onNodeWithText("Esselunga").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Con i buoni").assertIsNotEnabled()
        shot("movimento-archiviato-chiaro")
        // Toccando un campo l'avviso si illumina per un momento.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Con i buoni").performClick()
        compose.mainClock.advanceTimeBy(150)
        shot("movimento-archiviato-richiamo-chiaro")
        compose.mainClock.autoAdvance = true
    }
}
