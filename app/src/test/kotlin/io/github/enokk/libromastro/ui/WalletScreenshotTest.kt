package io.github.enokk.libromastro.ui

import android.os.Looper
import org.robolectric.Shadows.shadowOf
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementEntity
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.ui.wallet.WalletFormScreen
import io.github.enokk.libromastro.ui.wallet.WalletFormViewModel
import io.github.enokk.libromastro.ui.wallet.WalletListScreen
import io.github.enokk.libromastro.ui.wallet.WalletListState
import io.github.enokk.libromastro.wallet.Wallet
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import io.github.enokk.libromastro.wallet.archivedWallets
import io.github.enokk.libromastro.wallet.total
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LIGHT = "w412dp-h915dp-port-notnight-420dpi"
private const val DARK = "w412dp-h915dp-port-night-420dpi"

/** Schermate di controllo dei portafogli (tappa B2), in tema chiaro e scuro. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WalletScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: LibroMastroDatabase
    private lateinit var repository: WalletRepository

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        repository = WalletRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun shot(name: String) = captureScreenRoboImage("build/schermate/$name.png")

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { LibroMastroTheme { content() } }
        compose.waitForIdle()
    }

    /** Crea i portafogli d'esempio e ne restituisce l'elenco con i saldi. */
    private fun sampleWallets(): List<Wallet> = runBlocking {
        fun draft(name: String, icon: String?, color: Int, balance: Long, counts: Boolean = true) =
            WalletDraft(name, icon, color, balance, counts, "")
        repository.save(null, draft("Conto corrente", "account_balance", 6, 245_031))
        repository.save(null, draft("Contanti", null, 3, 8_500))
        repository.save(null, draft("Carta di credito", "credit_card", 0, -32_040))
        repository.save(null, draft("Salvadanaio della casa al mare", "savings", 4, 500_000, counts = false))
        repository.save(null, draft("Vecchio conto", null, 11, 2_000))
        val today = LocalDate.now()
        val old = repository.wallets(today).first().first { it.name == "Vecchio conto" }
        db.movementDao().insert(
            MovementEntity(
                type = MovementType.INCOME, amount = 100, description = "", note = "", date = today.toEpochDay(),
                accrualDate = null, walletId = old.id, toWalletId = null, categoryId = null, createdAt = 0,
            ),
        )
        repository.archive(old.id)
        repository.wallets(today).first()
    }

    private fun showList(wallets: List<Wallet>) = show {
        WalletListScreen(
            state = WalletListState(activeWallets(wallets), archivedWallets(wallets), total(wallets)),
            onNewWallet = {}, onOpenWallet = {}, onReorder = {},
        )
    }

    private fun showForm(walletId: Long?): WalletFormViewModel {
        val viewModel = WalletFormViewModel(repository, walletId)
        show { WalletFormScreen(viewModel, onClose = {}) }
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); viewModel.loaded }
        compose.waitForIdle()
        return viewModel
    }

    @Test @Config(qualifiers = LIGHT)
    fun list_empty_light() { showList(emptyList()); shot("elenco-vuoto-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun list_empty_dark() { showList(emptyList()); shot("elenco-vuoto-scuro") }

    @Test @Config(qualifiers = LIGHT)
    fun list_light() { showList(sampleWallets()); shot("elenco-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun list_dark() { showList(sampleWallets()); shot("elenco-scuro") }

    @Test @Config(qualifiers = LIGHT)
    fun form_new_light() { showForm(null); shot("modulo-nuovo-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun form_new_dark() { showForm(null); shot("modulo-nuovo-scuro") }

    private fun formWithDuplicateName() {
        sampleWallets()
        showForm(null)
        compose.onNodeWithText("Nome").performTextInput("contanti")
        compose.onNodeWithText("Salva").performClick()
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(androidx.compose.ui.test.hasText("Esiste già un portafoglio con questo nome"))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test @Config(qualifiers = LIGHT)
    fun form_duplicateName_light() { formWithDuplicateName(); shot("modulo-nome-doppio-chiaro") }

    private fun editForm(name: String) {
        val wallet = sampleWallets().first { it.name == name }
        showForm(wallet.id)
    }

    @Test @Config(qualifiers = LIGHT)
    fun form_edit_light() { editForm("Carta di credito"); shot("modulo-modifica-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun form_edit_dark() { editForm("Carta di credito"); shot("modulo-modifica-scuro") }

    @Test @Config(qualifiers = LIGHT)
    fun form_archived_light() { editForm("Vecchio conto"); shot("modulo-archiviato-chiaro") }

    @Test @Config(qualifiers = LIGHT)
    fun form_deleteDialog_light() {
        editForm("Contanti")
        compose.onNodeWithText("Cancella").performScrollTo().performClick()
        compose.waitForIdle()
        shot("modulo-conferma-cancella-chiaro")
    }

    private fun picker() {
        editForm("Conto corrente")
        compose.onNodeWithContentDescription("Scegli icona e colore").performClick()
        compose.waitForIdle()
    }

    @Test @Config(qualifiers = LIGHT)
    fun picker_light() { picker(); shot("scelta-icona-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun picker_dark() { picker(); shot("scelta-icona-scuro") }
}
