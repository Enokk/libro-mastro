package io.github.enokk.libromastro.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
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
import io.github.enokk.libromastro.data.db.CategoryType.EXPENSE
import io.github.enokk.libromastro.data.db.CategoryType.INCOME
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.movement.MovementDraft
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.settings.Settings
import io.github.enokk.libromastro.ui.movement.MovementFormScreen
import io.github.enokk.libromastro.ui.movement.MovementFormViewModel
import io.github.enokk.libromastro.ui.movement.WalletViewScreen
import io.github.enokk.libromastro.ui.movement.WalletViewState
import io.github.enokk.libromastro.ui.movement.WalletViewStatus
import io.github.enokk.libromastro.ui.movement.WalletViewViewModel
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LIGHT = "w412dp-h915dp-port-notnight-420dpi"
private const val DARK = "w412dp-h915dp-port-night-420dpi"

/** Le preferenze tenute in memoria, per i test. */
class MemorySettings(initial: Long? = null) : Settings {
    private val selected = MutableStateFlow(initial)
    override val selectedWalletId: Flow<Long?> = selected
    override suspend fun setSelectedWalletId(id: Long) {
        selected.value = id
    }
}

/** Schermate di controllo delle transazioni (tappa B4) e comportamento di vista e modulo. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = LIGHT)
class MovementScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 26)
    private val now = LocalDateTime.of(2026, 11, 26, 10, 0)

    private lateinit var db: LibroMastroDatabase
    private lateinit var wallets: WalletRepository
    private lateinit var categories: CategoryRepository
    private lateinit var movements: MovementRepository
    private var clock = 1_000L

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wallets = WalletRepository(db)
        categories = CategoryRepository(db)
        movements = MovementRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @OptIn(ExperimentalRoborazziApi::class)
    private fun shot(name: String) = captureScreenRoboImage("build/schermate/$name.png")

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { LibroMastroTheme { content() } }
        compose.waitForIdle()
    }

    /** Aspetta lasciando lavorare la coda principale, da cui passano le letture della base dati. */
    private fun await(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun wallet(name: String, icon: String?, color: Int, balance: Long = 0): Long = runBlocking {
        wallets.save(null, WalletDraft(name, icon, color, balance, true, ""))
        wallets.wallets(today).first().first { it.name == name }.id
    }

    private fun category(name: String, type: CategoryType, icon: String?, color: Int, parent: Long? = null): Long = runBlocking {
        val draft = CategoryDraft(name, type, parent, icon, color)
        categories.save(null, draft)
        categories.idOf(draft)!!
    }

    private fun add(
        amount: Long, categoryId: Long, walletId: Long, description: String = "",
        date: LocalDate = today, type: MovementType = MovementType.EXPENSE,
    ): Long = runBlocking {
        movements.save(null, MovementDraft(type, amount, description, categoryId, walletId, date, ""), now = clock++).id!!
    }

    private class Sample(
        val conto: Long, val contanti: Long, val casa: Long, val spesa: Long, val bar: Long, val stipendio: Long,
        val esselunga: Long,
    )

    private fun sample(): Sample {
        val conto = wallet("Conto BPM", "account_balance", 6, balance = 1_250_00)
        val contanti = wallet("Contanti", "payments", 3, balance = 80_00)
        val casa = category("Casa", EXPENSE, "home", 0)
        val spesa = category("Spesa", EXPENSE, "shopping_cart", 3, parent = casa)
        val bar = category("Bar", EXPENSE, "coffee", 1)
        val salute = category("Salute", EXPENSE, null, 9)
        val stipendio = category("Stipendio", INCOME, "badge", 3)
        add(1_500_00, stipendio, conto, "Novembre", today.minusDays(1), MovementType.INCOME)
        add(650_00, casa, conto, "Affitto", today.minusDays(1))
        val esselunga = add(54_30, spesa, conto, "Esselunga", today)
        add(1_20, bar, conto, "", today)
        add(18_90, salute, conto, "Farmacia comunale di via Roma, ricetta e integratori", today.minusDays(3))
        add(80_00, casa, conto, "Bolletta luce", today.plusDays(4))
        add(12_00, bar, contanti, "Aperitivo", today)
        return Sample(conto, contanti, casa, spesa, bar, stipendio, esselunga)
    }

    private fun viewState(walletId: Long): WalletViewState = runBlocking {
        val all = wallets.wallets(today).first()
        WalletViewState(
            status = WalletViewStatus.READY,
            wallet = all.first { it.id == walletId },
            active = activeWallets(all),
            movements = movements.walletMovements(walletId, today, 100).first(),
        )
    }

    private fun showView(state: WalletViewState) = show {
        WalletViewScreen(
            state = state, onSelectWallet = {}, onNewMovement = {}, onOpenMovement = {},
            onCreateWallet = {}, onOpenWallets = {}, onLoadMore = {},
        )
    }

    private fun showForm(movementId: Long? = null, walletId: Long? = null, at: LocalDateTime = now): MovementFormViewModel {
        val viewModel = MovementFormViewModel(movements, wallets, categories, movementId, walletId, at)
        show { MovementFormScreen(viewModel, onClose = {}) }
        await { viewModel.loaded }
        compose.waitForIdle()
        return viewModel
    }

    private fun type(viewModel: MovementFormViewModel, text: String) {
        compose.runOnUiThread { viewModel.onDescriptionChange(text) }
    }

    private fun labels(viewModel: MovementFormViewModel) =
        viewModel.suggestions.map { listOfNotNull(it.description, it.categoryLabel).joinToString(" · ") }

    // --- Vista Portafoglio ---

    @Test
    fun view_noWallets_light() { showView(WalletViewState(WalletViewStatus.NO_WALLETS)); shot("vista-nessun-portafoglio-chiaro") }

    @Test
    fun view_allArchived_light() { showView(WalletViewState(WalletViewStatus.ALL_ARCHIVED)); shot("vista-tutti-archiviati-chiaro") }

    @Test
    fun view_emptyWallet_light() {
        showView(viewState(wallet("Conto BPM", "account_balance", 6, balance = 1_250_00)))
        shot("vista-senza-movimenti-chiaro")
    }

    @Test
    fun view_list_light() { showView(viewState(sample().conto)); shot("vista-portafoglio-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun view_list_dark() { showView(viewState(sample().conto)); shot("vista-portafoglio-scuro") }

    @Test
    fun view_walletChoice_light() {
        showView(viewState(sample().conto))
        compose.onNodeWithText("Conto BPM").performClick()
        compose.waitForIdle()
        shot("vista-scelta-portafoglio-chiaro")
    }

    // --- Modulo ---

    @Test
    fun form_new_light() { val s = sample(); showForm(walletId = s.conto); shot("transazione-nuova-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun form_new_dark() { val s = sample(); showForm(walletId = s.conto); shot("transazione-nuova-scuro") }

    @Test
    fun form_edit_light() { val s = sample(); showForm(movementId = s.esselunga); shot("transazione-modifica-chiaro") }

    @Test
    fun form_errors_light() {
        sample()
        val viewModel = showForm()
        compose.onNodeWithText("Salva").performClick()
        await { viewModel.amountError }
        compose.onNodeWithText("Inserisci un importo maggiore di zero").assertIsDisplayed()
        compose.onNodeWithContentDescription("Categoria: —. Scegli una categoria").assertIsDisplayed()
        compose.onNodeWithContentDescription("Portafoglio: —. Scegli un portafoglio").assertIsDisplayed()
        shot("transazione-errori-chiaro")
    }

    @Test
    fun form_suggestions_light() {
        val s = sample()
        add(9_90, s.bar, s.conto, "Esselunga bar")
        val viewModel = showForm(walletId = s.conto)
        compose.onNodeWithText("Descrizione").performTextInput("ess")
        await { viewModel.suggestions.isNotEmpty() }
        compose.waitForIdle()
        shot("transazione-suggerimenti-chiaro")
        compose.onNodeWithText("Esselunga · Casa › Spesa").performClick()
        compose.waitForIdle()
        assertEquals("Esselunga", viewModel.description)
        assertEquals(s.spesa, viewModel.categoryId)
        assertTrue(viewModel.suggestions.isEmpty())
    }

    @Test
    fun form_categoryChoice_light() {
        val s = sample()
        showForm(walletId = s.conto)
        compose.onNodeWithContentDescription("Categoria: —").performClick()
        compose.waitForIdle()
        shot("transazione-scelta-categoria-chiaro")
    }

    @Test
    fun form_categoryChoiceEmpty_light() {
        val conto = wallet("Conto BPM", "account_balance", 6)
        showForm(walletId = conto)
        compose.onNodeWithContentDescription("Categoria: —").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Non hai ancora categorie di uscita").assertIsDisplayed()
        shot("transazione-scelta-categoria-vuota-chiaro")
    }

    @Test
    fun form_futureDate_light() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        compose.runOnUiThread { viewModel.onDateChange(today.plusDays(4)) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Data: 30/11/2026. Conterà nel saldo dal giorno indicato").assertIsDisplayed()
        shot("transazione-data-futura-chiaro")
    }

    @Test
    fun form_deleteConfirm_light() {
        val s = sample()
        showForm(movementId = s.esselunga)
        compose.onNodeWithText("Cancella").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Vuoi cancellare questa transazione?").assertIsDisplayed()
        shot("transazione-conferma-cancella-chiaro")
    }

    // --- Comportamento ---

    // RB-TRX-03 e RB-TRX-12: dalla vista Portafoglio il portafoglio è già impostato; la data proposta è
    // la giornata in corso, che cambia alle 04:00.
    @Test
    fun newMovement_startsWithTheViewWalletAndTheCurrentDay() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        assertEquals(s.conto, viewModel.walletId)
        assertEquals(today, viewModel.date)
        assertEquals(EXPENSE, viewModel.type)
        assertNull(viewModel.categoryId)
        assertFalse(viewModel.isDirty)
    }

    // RB-TRX-12: domenica 29/11 alle 01:30 la data proposta è il 28/11; dalla vista Totale nessun portafoglio.
    @Test
    fun newMovement_atNight_proposesTheDayBefore() {
        sample()
        val atNight = showForm(at = LocalDateTime.of(2026, 11, 29, 1, 30))
        assertEquals(LocalDate.of(2026, 11, 28), atNight.date)
        assertNull(atNight.walletId)
        // È ieri, non una data futura.
        assertFalse(atNight.isFuture)
    }

    // RB-TRX-02: cambiare verso azzera la categoria e mostra solo le categorie dell'altro tipo.
    @Test
    fun changingDirection_clearsTheCategory() {
        val s = sample()
        val viewModel = showForm(movementId = s.esselunga)
        assertEquals("Casa › Spesa", viewModel.categoryName)
        assertEquals(listOf("Bar", "Casa", "Salute"), viewModel.categoryTree.map { it.main.name })
        compose.runOnUiThread { viewModel.onTypeChange(INCOME) }
        await { viewModel.recentCategories.map { it.second } == listOf("Stipendio") }
        assertNull(viewModel.categoryId)
        assertEquals(listOf("Stipendio"), viewModel.categoryTree.map { it.main.name })
        assertTrue(viewModel.isDirty)
    }

    // RB-CAT-08 nel pannello: le ultime inserite, con il nome completo.
    @Test
    fun categoryChoice_showsRecentCategoriesWithFullName() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        // Ultime uscite inserite: Bar (Aperitivo), Casa (bolletta), Salute, Bar, Casa › Spesa, Casa.
        assertEquals(listOf("Bar", "Casa", "Salute", "Casa › Spesa"), viewModel.recentCategories.map { it.second })
    }

    // RB-TRX-09: con la principale "Casa" scelta a mano, "ess" porta su "Casa › Spesa"; riscrivendo "aff"
    // e toccando "Affitto" la categoria torna "Casa". La scelta a mano resta la principale.
    @Test
    fun suggestions_withMainChosenByHand_moveOnlyInsideIt() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        compose.runOnUiThread { viewModel.onCategoryChosen(s.casa) }

        type(viewModel, "ess")
        await { labels(viewModel) == listOf("Esselunga · Casa › Spesa") }
        compose.runOnUiThread { viewModel.onSuggestionChosen(viewModel.suggestions.single()) }
        assertEquals(s.spesa, viewModel.categoryId)

        type(viewModel, "aff")
        await { labels(viewModel) == listOf("Affitto") }
        compose.runOnUiThread { viewModel.onSuggestionChosen(viewModel.suggestions.single()) }
        assertEquals(s.casa, viewModel.categoryId)

        // "Farmacia" è stata usata solo in "Salute": nessun suggerimento.
        type(viewModel, "far")
        await { viewModel.description == "far" }
        compose.waitForIdle()
        assertTrue(viewModel.suggestions.isEmpty())
    }

    // RB-TRX-09: una categoria riempita da un suggerimento o già salvata non vale come scelta a mano;
    // in modifica la transazione stessa non viene suggerita; cambiare tipo non fa comparire nulla.
    @Test
    fun suggestions_inEdit_areCompleteAndExcludeTheMovementItself() {
        val s = sample()
        val viewModel = showForm(movementId = s.esselunga)
        type(viewModel, "ess")
        await { viewModel.description == "ess" }
        compose.waitForIdle()
        assertTrue(viewModel.suggestions.isEmpty())

        type(viewModel, "far")
        await { viewModel.suggestions.isNotEmpty() }
        assertEquals(listOf("Farmacia comunale di via Roma, ricetta e integratori · Salute"), labels(viewModel))
        compose.runOnUiThread { viewModel.onSuggestionChosen(viewModel.suggestions.single()) }
        assertEquals("Salute", viewModel.categoryName)

        // Dopo un suggerimento i suggerimenti restano completi.
        type(viewModel, "aff")
        await { labels(viewModel) == listOf("Affitto · Casa") }

        // Cambio di tipo: nessun suggerimento finché non si riscrive; poi pescano dalle entrate.
        compose.runOnUiThread { viewModel.onTypeChange(INCOME) }
        assertTrue(viewModel.suggestions.isEmpty())
        type(viewModel, "nov")
        await { labels(viewModel) == listOf("Novembre · Stipendio") }
    }

    // SCH-TRX-03: salvataggio dal modulo, con la descrizione ripulita (RB-TRX-13) e il saldo aggiornato.
    @Test
    fun save_fromTheForm_storesTheMovement() {
        val s = sample()
        val viewModel = showForm(walletId = s.contanti)
        compose.runOnUiThread {
            viewModel.onAmountChange("12.5")
            viewModel.onDescriptionChange("  Caffè   e brioche ")
            viewModel.onCategoryChosen(s.bar)
            viewModel.save()
        }
        await { viewModel.closed }
        val saved = runBlocking { movements.get(viewModel.savedId!!)!! }
        assertEquals(12_50L, saved.amount)
        assertEquals("Caffè e brioche", saved.description)
        assertEquals(today, saved.date)
        val contanti = runBlocking { wallets.wallets(today).first().first { it.id == s.contanti } }
        assertEquals(80_00L - 12_00L - 12_50L, contanti.balance)
    }

    // RB-TRX-10: la vista mostra il primo attivo se nessuno è stato scelto, ricorda l'ultimo scelto e,
    // se quello viene archiviato, passa al primo attivo nell'ordine.
    @Test
    fun view_remembersTheSelectedWallet() {
        val s = sample()
        val settings = MemorySettings()
        val viewModel = WalletViewViewModel(wallets, movements, settings, today)
        // Un'altra apertura dell'app con le stesse preferenze.
        val again = WalletViewViewModel(wallets, movements, settings, today)
        var shown by mutableStateOf(viewModel)
        show {
            val state by shown.state.collectAsState()
            WalletViewScreen(
                state = state, onSelectWallet = shown::selectWallet, onNewMovement = {}, onOpenMovement = {},
                onCreateWallet = {}, onOpenWallets = {}, onLoadMore = shown::loadMore,
            )
        }
        await { viewModel.state.value?.wallet?.id == s.conto }
        assertEquals(6, viewModel.state.value!!.movements.size)

        compose.runOnUiThread { viewModel.selectWallet(s.contanti) }
        await { viewModel.state.value?.wallet?.id == s.contanti }
        await { viewModel.state.value?.movements?.map { it.description } == listOf("Aperitivo") }
        assertEquals(s.contanti, runBlocking { settings.selectedWalletId.first() })

        // La seconda apertura riparte da Contanti.
        compose.runOnUiThread { shown = again }
        await { again.state.value?.wallet?.id == s.contanti }

        runBlocking { wallets.archive(s.contanti) }
        await { again.state.value?.wallet?.id == s.conto }
    }
}
