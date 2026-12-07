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
import io.github.enokk.libromastro.movement.MonthSection
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.movement.MovementView
import io.github.enokk.libromastro.movement.OpenMonths
import io.github.enokk.libromastro.movement.monthSections
import io.github.enokk.libromastro.movement.monthStart
import io.github.enokk.libromastro.settings.MainView
import io.github.enokk.libromastro.settings.Settings
import io.github.enokk.libromastro.ui.movement.MovementFormScreen
import io.github.enokk.libromastro.ui.movement.MovementFormViewModel
import io.github.enokk.libromastro.ui.movement.SuggestionStyle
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
class MemorySettings(initial: Long? = null, startDay: Int = 1) : Settings {
    private val selected = MutableStateFlow(initial)
    override val selectedWalletId: Flow<Long?> = selected
    override suspend fun setSelectedWalletId(id: Long) {
        selected.value = id
    }

    private val day = MutableStateFlow(startDay)
    override val monthStartDay: Flow<Int> = day
    override suspend fun setMonthStartDay(day: Int) {
        this.day.value = day
    }

    private val view = MutableStateFlow(MainView.WALLET)
    override val lastView: Flow<MainView> = view
    override suspend fun setLastView(view: MainView) {
        this.view.value = view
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
    fun tearDown() {
        // Si lasciano finire le letture ancora in corso dei moduli prima di chiudere la base dati.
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
        movements.save(null, MovementDraft(type, amount, description, categoryId, walletId, null, date, ""), now = clock++).id!!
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
            months = months(MovementView.OfWallet(walletId)),
        )
    }

    /** I mesi di una vista come li prepara il modello: aperto il solo mese corrente, se non indicato altrimenti. */
    private fun months(view: MovementView, open: Set<LocalDate>? = null, startDay: Int = 1): List<MonthSection> = runBlocking {
        val openMonths = open ?: setOf(monthStart(today, startDay))
        monthSections(
            movements.monthSummaries(view, today, startDay).first(),
            movements.monthMovements(view, today, startDay, openMonths).first(),
            openMonths, today, startDay,
        )
    }

    private fun showView(state: WalletViewState) = show {
        WalletViewScreen(
            state = state, onSelectWallet = {}, onNewMovement = {}, onOpenMovement = {},
            onCreateWallet = {}, onOpenWallets = {}, onToggleMonth = {},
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

    // Tavola di confronto: lo stesso elenco di suggerimenti nei tre aspetti in prova e in quello attuale.
    private fun suggestionsBoard(style: SuggestionStyle, name: String) {
        val s = sample()
        add(9_90, s.bar, s.conto, "Farina e caffè al bar")
        add(42_00, s.casa, s.conto, "Fabbro")
        add(23_50, s.spesa, s.conto, "Farina, lievito e uova per la settimana")
        val viewModel = MovementFormViewModel(movements, wallets, categories, null, s.conto, now)
        show { MovementFormScreen(viewModel, onClose = {}, suggestionStyle = style) }
        await { viewModel.loaded }
        compose.onNodeWithText("Descrizione").performTextInput("fa")
        await { viewModel.suggestions.size == 4 }
        compose.waitForIdle()
        shot(name)
    }

    @Test fun board_plain_light() = suggestionsBoard(SuggestionStyle.PLAIN, "suggerimenti-adesso-chiaro")
    @Test fun board_twoLines_light() = suggestionsBoard(SuggestionStyle.TWO_LINES, "suggerimenti-a-chiaro")
    @Test fun board_detailRight_light() = suggestionsBoard(SuggestionStyle.DETAIL_RIGHT, "suggerimenti-b-chiaro")
    @Test fun board_avatarOnly_light() = suggestionsBoard(SuggestionStyle.AVATAR_ONLY, "suggerimenti-c-chiaro")
    @Test @Config(qualifiers = DARK) fun board_plain_dark() = suggestionsBoard(SuggestionStyle.PLAIN, "suggerimenti-adesso-scuro")
    @Test @Config(qualifiers = DARK) fun board_twoLines_dark() = suggestionsBoard(SuggestionStyle.TWO_LINES, "suggerimenti-a-scuro")
    @Test @Config(qualifiers = DARK) fun board_detailRight_dark() = suggestionsBoard(SuggestionStyle.DETAIL_RIGHT, "suggerimenti-b-scuro")
    @Test @Config(qualifiers = DARK) fun board_avatarOnly_dark() = suggestionsBoard(SuggestionStyle.AVATAR_ONLY, "suggerimenti-c-scuro")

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
        assertEquals(MovementType.EXPENSE, viewModel.type)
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
        compose.runOnUiThread { viewModel.onTypeChange(MovementType.INCOME) }
        assertNull(viewModel.categoryId)
        assertEquals(listOf("Stipendio"), viewModel.categoryTree.map { it.main.name })
        assertTrue(viewModel.isDirty)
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
        compose.runOnUiThread { viewModel.onTypeChange(MovementType.INCOME) }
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
        val viewModel = WalletViewViewModel(wallets, movements, settings, MutableStateFlow(today), OpenMonths())
        // Un'altra apertura dell'app con le stesse preferenze.
        val again = WalletViewViewModel(wallets, movements, settings, MutableStateFlow(today), OpenMonths())
        var shown by mutableStateOf(viewModel)
        show {
            val state by shown.state.collectAsState()
            WalletViewScreen(
                state = state, onSelectWallet = shown::selectWallet, onNewMovement = {}, onOpenMovement = {},
                onCreateWallet = {}, onOpenWallets = {}, onToggleMonth = shown::toggleMonth,
            )
        }
        await { viewModel.state.value?.wallet?.id == s.conto }
        assertEquals(6, viewModel.state.value!!.months.sumOf { it.movements.size })

        compose.runOnUiThread { viewModel.selectWallet(s.contanti) }
        await { viewModel.state.value?.wallet?.id == s.contanti }
        await { viewModel.state.value?.months?.flatMap { it.movements }?.map { it.description } == listOf("Aperitivo") }
        assertEquals(s.contanti, runBlocking { settings.selectedWalletId.first() })

        // La seconda apertura riparte da Contanti.
        compose.runOnUiThread { shown = again }
        await { again.state.value?.wallet?.id == s.contanti }

        runBlocking { wallets.archive(s.contanti) }
        await { again.state.value?.wallet?.id == s.conto }
    }

    // --- Trasferimenti (tappa B5) ---

    private fun transfer(amount: Long, from: Long, to: Long, description: String = "", date: LocalDate = today): Long =
        runBlocking {
            movements.save(
                null, MovementDraft(MovementType.TRANSFER, amount, description, null, from, to, date, ""), now = clock++,
            ).id!!
        }

    private class TransferSample(val conto: Long, val contanti: Long, val salvadanaio: Long, val prelievo: Long)

    /** I trasferimenti degli esempi di RB-TRF-11, più qualche transazione. */
    private fun transferSample(): TransferSample {
        val s = sample()
        val salvadanaio = wallet("Salvadanaio", "savings", 9)
        val prelievo = transfer(200_00, s.conto, s.contanti, "Prelievo", today)
        transfer(20_00, s.conto, salvadanaio, "Paghetta", today.minusDays(2))
        transfer(150_00, s.conto, s.contanti, "", today.plusDays(2))
        return TransferSample(s.conto, s.contanti, salvadanaio, prelievo)
    }

    private fun transferLabels(viewModel: MovementFormViewModel) =
        viewModel.transferSuggestions.map { "${it.description} · ${it.walletsLabel}" }

    private fun toTransfer(viewModel: MovementFormViewModel) =
        compose.runOnUiThread { viewModel.onTypeChange(MovementType.TRANSFER) }

    @Test
    fun view_withTransfers_origin_light() { showView(viewState(transferSample().conto)); shot("vista-trasferimenti-origine-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun view_withTransfers_origin_dark() { showView(viewState(transferSample().conto)); shot("vista-trasferimenti-origine-scuro") }

    @Test
    fun view_withTransfers_destination_light() {
        showView(viewState(transferSample().contanti))
        shot("vista-trasferimenti-destinazione-chiaro")
    }

    @Test
    fun form_newTransfer_light() {
        val s = transferSample()
        val viewModel = showForm(walletId = s.conto)
        toTransfer(viewModel)
        compose.waitForIdle()
        compose.onNodeWithText("Nuovo trasferimento").assertIsDisplayed()
        shot("trasferimento-nuovo-chiaro")
    }

    @Test @Config(qualifiers = DARK)
    fun form_editTransfer_dark() {
        val s = transferSample()
        showForm(movementId = s.prelievo)
        compose.onNodeWithText("Modifica trasferimento").assertIsDisplayed()
        shot("trasferimento-modifica-scuro")
    }

    @Test
    fun form_transferErrorsAndSuggestions_light() {
        val s = transferSample()
        val viewModel = showForm()
        toTransfer(viewModel)
        compose.onNodeWithText("Salva").performClick()
        await { viewModel.fromError }
        compose.onNodeWithContentDescription("Da: —. Scegli il portafoglio di origine").assertIsDisplayed()
        compose.onNodeWithContentDescription("A: —. Scegli il portafoglio di destinazione").assertIsDisplayed()
        compose.onNodeWithText("Descrizione").performTextInput("pre")
        await { viewModel.transferSuggestions.isNotEmpty() }
        compose.waitForIdle()
        shot("trasferimento-errori-e-suggerimenti-chiaro")
        compose.onNodeWithText("Prelievo · Conto BPM → Contanti").performClick()
        compose.waitForIdle()
        assertEquals(s.conto, viewModel.fromWalletId)
        assertEquals(s.contanti, viewModel.toWalletId)
        assertFalse(viewModel.fromError || viewModel.toError)
    }

    // §6.3: con un solo portafoglio attivo la voce Trasferimento non è selezionabile.
    @Test
    fun form_transferNeedsTwoWallets_light() {
        val conto = wallet("Conto BPM", "account_balance", 6)
        val viewModel = showForm(walletId = conto)
        assertFalse(viewModel.transferAvailable)
        toTransfer(viewModel)
        assertEquals(MovementType.EXPENSE, viewModel.type)
        compose.onNodeWithText("Servono almeno due portafogli").assertIsDisplayed()
        shot("trasferimento-un-solo-portafoglio-chiaro")
    }

    // RB-TRF-07: dalla vista Portafoglio l'origine è quel portafoglio; passando prima da Entrata è la
    // destinazione; dalla vista Totale sono vuote entrambe, salvo un portafoglio scelto a mano nell'uscita.
    @Test
    fun transfer_proposedWallets_followTheTypeChange() {
        val s = transferSample()
        val fromView = showForm(walletId = s.contanti)
        toTransfer(fromView)
        assertEquals(s.contanti, fromView.fromWalletId)
        assertNull(fromView.toWalletId)

        // Torno a Uscita, poi Entrata, poi Trasferimento: Contanti diventa la destinazione.
        compose.runOnUiThread {
            fromView.onTypeChange(MovementType.EXPENSE)
            fromView.onTypeChange(MovementType.INCOME)
            fromView.onTypeChange(MovementType.TRANSFER)
        }
        assertNull(fromView.fromWalletId)
        assertEquals(s.contanti, fromView.toWalletId)
    }

    // RB-TRF-09: importo, data, descrizione e nota restano; la categoria si perde; i portafogli passano.
    @Test
    fun typeChange_keepsAmountDateDescriptionAndNote() {
        val s = transferSample()
        val viewModel = showForm()
        val bar = runBlocking { categories.categories().first().first { it.name == "Bar" }.id }
        compose.runOnUiThread {
            viewModel.onAmountChange("200")
            viewModel.onDescriptionChange("Prelievo")
            viewModel.onNoteChange("bancomat")
            viewModel.onDateChange(today.minusDays(3))
            viewModel.onCategoryChosen(bar)
            viewModel.onWalletChosen(s.conto)
            viewModel.onTypeChange(MovementType.TRANSFER)
        }
        assertEquals("200", viewModel.amountText)
        assertEquals("Prelievo", viewModel.description)
        assertEquals("bancomat", viewModel.note)
        assertEquals(today.minusDays(3), viewModel.date)
        assertNull(viewModel.categoryId)
        assertEquals(s.conto, viewModel.fromWalletId)
        assertNull(viewModel.toWalletId)
        // Cambiare tipo non fa comparire suggerimenti.
        assertTrue(viewModel.transferSuggestions.isEmpty() && viewModel.suggestions.isEmpty())

        compose.runOnUiThread {
            viewModel.onToWalletChosen(s.contanti)
            // Da Trasferimento a Entrata: la destinazione diventa il portafoglio, l'origine si perde.
            viewModel.onTypeChange(MovementType.INCOME)
        }
        assertEquals(s.contanti, viewModel.walletId)
        assertNull(viewModel.categoryId)
        compose.runOnUiThread { viewModel.onTypeChange(MovementType.TRANSFER) }
        assertNull(viewModel.fromWalletId)
        assertEquals(s.contanti, viewModel.toWalletId)
        // Da Trasferimento a Uscita: l'origine diventa il portafoglio.
        compose.runOnUiThread {
            viewModel.onFromWalletChosen(s.salvadanaio)
            viewModel.onTypeChange(MovementType.EXPENSE)
        }
        assertEquals(s.salvadanaio, viewModel.walletId)
        assertEquals("Prelievo", viewModel.description)
    }

    // RB-TRF-12: "Da Conto, A Contanti", in "Da" scelgo Contanti → "Da Contanti, A Conto";
    // "Da Contanti, A vuoto", in "A" scelgo Contanti → "Da vuoto, A Contanti".
    @Test
    fun transfer_choosingTheOtherWallet_swapsTheTwoFields() {
        val s = transferSample()
        val viewModel = showForm(walletId = s.conto)
        toTransfer(viewModel)
        compose.runOnUiThread { viewModel.onToWalletChosen(s.contanti) }
        compose.runOnUiThread { viewModel.onFromWalletChosen(s.contanti) }
        assertEquals(s.contanti, viewModel.fromWalletId)
        assertEquals(s.conto, viewModel.toWalletId)

    }

    @Test
    fun transfer_choosingTheOtherWallet_canLeaveTheOriginEmpty() {
        val s = transferSample()
        val other = showForm(walletId = s.contanti)
        toTransfer(other)
        compose.runOnUiThread { other.onToWalletChosen(s.contanti) }
        assertNull(other.fromWalletId)
        assertEquals(s.contanti, other.toWalletId)
    }

    // RB-TRF-11: un campo riempito da un suggerimento non fa da filtro e un nuovo suggerimento lo sostituisce;
    // un portafoglio già impostato non viene mai cambiato.
    @Test
    fun transferSuggestions_fillOnlyWhatIsNotSet() {
        val s = transferSample()
        // Dalla vista Totale: "Da" e "A" vuoti.
        val viewModel = showForm()
        toTransfer(viewModel)
        type(viewModel, "pre")
        await { transferLabels(viewModel) == listOf("Prelievo · Conto BPM → Contanti") }
        compose.runOnUiThread { viewModel.onTransferSuggestionChosen(viewModel.transferSuggestions.single()) }
        assertEquals(s.conto, viewModel.fromWalletId)
        assertEquals(s.contanti, viewModel.toWalletId)

        // Riscrivo: "Da" e "A" restano a schermo ma non filtrano.
        type(viewModel, "pa")
        await { transferLabels(viewModel) == listOf("Paghetta · Conto BPM → Salvadanaio") }
        compose.runOnUiThread { viewModel.onTransferSuggestionChosen(viewModel.transferSuggestions.single()) }
        assertEquals(s.conto, viewModel.fromWalletId)
        assertEquals(s.salvadanaio, viewModel.toWalletId)

        // Scelgo a mano "Da" = Contanti: ora è impostato e filtra; "A" (Salvadanaio) dopo la scelta conta come impostato.
        compose.runOnUiThread { viewModel.onFromWalletChosen(s.contanti) }
        type(viewModel, "pre")
        await { viewModel.description == "pre" }
        compose.waitForIdle()
        assertTrue(viewModel.transferSuggestions.isEmpty())
    }

    // RB-TRF-11: dalla vista Portafoglio su Conto BPM "pa" riempie solo "A"; su Contanti "pre" non dà nulla;
    // passando da Entrata, "A" = Contanti e "pre" riempie "Da".
    @Test
    fun transferSuggestions_respectTheWalletOfTheView() {
        val s = transferSample()
        val viewModel = showForm(walletId = s.contanti)
        toTransfer(viewModel)
        type(viewModel, "pre")
        await { viewModel.description == "pre" }
        compose.waitForIdle()
        assertTrue(viewModel.transferSuggestions.isEmpty())

        compose.runOnUiThread {
            viewModel.onTypeChange(MovementType.EXPENSE)
            viewModel.onTypeChange(MovementType.INCOME)
            viewModel.onTypeChange(MovementType.TRANSFER)
        }
        type(viewModel, "prel")
        await { transferLabels(viewModel) == listOf("Prelievo · Conto BPM → Contanti") }
        compose.runOnUiThread { viewModel.onTransferSuggestionChosen(viewModel.transferSuggestions.single()) }
        assertEquals(s.conto, viewModel.fromWalletId)
        assertEquals(s.contanti, viewModel.toWalletId)
    }

    // RB-TRF-11: in modifica di un trasferimento salvato i suggerimenti sono solo quelli della stessa coppia
    // e riempiono solo la descrizione.
    @Test
    fun transferSuggestions_inEdit_keepTheSavedWallets() {
        val s = transferSample()
        transfer(60_00, s.conto, s.contanti, "Bancomat")
        transfer(10_00, s.contanti, s.conto, "Versamento banca")
        val viewModel = showForm(movementId = s.prelievo)
        type(viewModel, "ban")
        await { transferLabels(viewModel) == listOf("Bancomat · Conto BPM → Contanti") }
        compose.runOnUiThread { viewModel.onTransferSuggestionChosen(viewModel.transferSuggestions.single()) }
        assertEquals("Bancomat", viewModel.description)
        assertEquals(s.conto, viewModel.fromWalletId)
        assertEquals(s.contanti, viewModel.toWalletId)
    }

    // Salvataggio di un trasferimento dal modulo: i due saldi si muovono (RB-TRF-02).
    @Test
    fun save_transferFromTheForm_movesTheBalances() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        compose.runOnUiThread {
            viewModel.onTypeChange(MovementType.TRANSFER)
            viewModel.onAmountChange("100")
            viewModel.onToWalletChosen(s.contanti)
            viewModel.save()
        }
        await { viewModel.closed }
        val all = runBlocking { wallets.wallets(today).first() }
        // Conto: 1.250,00 + 1.500,00 − 650,00 − 54,30 − 1,20 − 18,90 = 2.025,60; Contanti: 80,00 − 12,00 = 68,00.
        assertEquals(2_025_60L - 100_00L, all.first { it.id == s.conto }.balance)
        assertEquals(68_00L + 100_00L, all.first { it.id == s.contanti }.balance)
    }

    // --- Rimborsi (tappa B6) ---

    private fun refund(
        amount: Long, categoryId: Long, walletId: Long, description: String = "",
        date: LocalDate = today, accrual: LocalDate? = null,
    ): Long = runBlocking {
        movements.save(
            null, MovementDraft(MovementType.REFUND, amount, description, categoryId, walletId, null, date, "", accrual),
            now = clock++,
        ).id!!
    }

    private class RefundSample(val s: Sample, val giacca: Long)

    /** Un rimborso arrivato con competenza a qualche giorno prima, uno dello stesso giorno e uno futuro. */
    private fun refundSample(): RefundSample {
        val s = sample()
        val giacca = refund(27_15, s.spesa, s.conto, "Reso Esselunga", today, accrual = today.minusDays(2))
        refund(9_00, s.bar, s.conto, "", today)
        refund(80_00, s.casa, s.conto, "Conguaglio luce", today.plusDays(6), accrual = today.minusDays(20))
        return RefundSample(s, giacca)
    }

    private fun toType(viewModel: MovementFormViewModel, type: MovementType) =
        compose.runOnUiThread { viewModel.onTypeChange(type) }

    @Test
    fun view_withRefunds_light() { showView(viewState(refundSample().s.conto)); shot("vista-rimborsi-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun view_withRefunds_dark() { showView(viewState(refundSample().s.conto)); shot("vista-rimborsi-scuro") }

    @Test
    fun form_newRefund_light() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        toType(viewModel, MovementType.REFUND)
        compose.waitForIdle()
        compose.onNodeWithText("Nuovo rimborso").assertIsDisplayed()
        shot("rimborso-nuovo-chiaro")
    }

    @Test @Config(qualifiers = DARK)
    fun form_editRefund_dark() {
        val r = refundSample()
        val viewModel = showForm(movementId = r.giacca)
        compose.onNodeWithText("Modifica rimborso").assertIsDisplayed()
        assertEquals(today.minusDays(2), viewModel.accrualDate)
        shot("rimborso-modifica-scuro")
    }

    // RB-RMB-03: gli esempi del documento. Nuovo rimborso → Competenza uguale alla Data; cambio la Data →
    // la Competenza la segue; imposto la Competenza a un altro giorno e cambio la Data → la Competenza resta.
    @Test
    fun accrual_followsTheDateWhileTheyCoincide() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto, at = LocalDateTime.of(2026, 12, 5, 10, 0))
        assertNull(viewModel.accrualDate)
        toType(viewModel, MovementType.REFUND)
        assertEquals(LocalDate.of(2026, 12, 5), viewModel.accrualDate)
        compose.runOnUiThread { viewModel.onDateChange(LocalDate.of(2026, 12, 2)) }
        assertEquals(LocalDate.of(2026, 12, 2), viewModel.accrualDate)
        compose.runOnUiThread {
            viewModel.onAccrualDateChange(LocalDate.of(2026, 11, 20))
            viewModel.onDateChange(LocalDate.of(2026, 12, 3))
        }
        assertEquals(LocalDate.of(2026, 11, 20), viewModel.accrualDate)
        assertEquals(LocalDate.of(2026, 12, 3), viewModel.date)
        // Riportate uguali, tornano a muoversi insieme.
        compose.runOnUiThread {
            viewModel.onAccrualDateChange(LocalDate.of(2026, 12, 3))
            viewModel.onDateChange(LocalDate.of(2026, 12, 10))
        }
        assertEquals(LocalDate.of(2026, 12, 10), viewModel.accrualDate)
    }

    // RB-RMB-03 e RB-TRX-12: di notte la Competenza parte dalla giornata in corso, come la Data.
    @Test
    fun accrual_atNight_startsFromTheProposedDay() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto, at = LocalDateTime.of(2026, 11, 29, 1, 30))
        toType(viewModel, MovementType.REFUND)
        assertEquals(LocalDate.of(2026, 11, 28), viewModel.date)
        assertEquals(LocalDate.of(2026, 11, 28), viewModel.accrualDate)
    }

    // RB-RMB-03: in modifica di un rimborso salvato con Data e Competenza uguali, correggere la Data sposta anche la Competenza.
    @Test
    fun accrual_inEdit_followsTheDateToo() {
        val s = sample()
        val same = refund(10_00, s.bar, s.conto, date = today)
        val viewModel = showForm(movementId = same)
        compose.runOnUiThread { viewModel.onDateChange(today.minusDays(30)) }
        assertEquals(today.minusDays(30), viewModel.accrualDate)
        assertTrue(viewModel.isDirty)
    }

    // RB-RMB-04: tra Uscita e Rimborso categoria e portafoglio restano; tra Entrata e Rimborso la categoria
    // si azzera; la Competenza si perde lasciando Rimborso e riparte dalla Data tornandoci.
    @Test
    fun typeChange_withRefund_followsTheRules() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        compose.runOnUiThread {
            viewModel.onAmountChange("20")
            viewModel.onCategoryChosen(s.spesa)
        }
        toType(viewModel, MovementType.REFUND)
        assertEquals(s.spesa, viewModel.categoryId)
        assertEquals(s.conto, viewModel.walletId)
        assertEquals(CategoryType.EXPENSE, viewModel.categoryType)
        compose.runOnUiThread { viewModel.onAccrualDateChange(today.minusDays(10)) }

        toType(viewModel, MovementType.EXPENSE)
        assertEquals(s.spesa, viewModel.categoryId)
        assertNull(viewModel.accrualDate)
        toType(viewModel, MovementType.REFUND)
        assertEquals(today, viewModel.accrualDate)

        toType(viewModel, MovementType.INCOME)
        assertNull(viewModel.categoryId)
        assertEquals(s.conto, viewModel.walletId)
        assertNull(viewModel.accrualDate)
        compose.runOnUiThread { viewModel.onCategoryChosen(s.stipendio) }
        toType(viewModel, MovementType.REFUND)
        assertNull(viewModel.categoryId)
        assertEquals("20", viewModel.amountText)

        // Da Rimborso a Trasferimento: il portafoglio diventa la destinazione; e ritorno.
        toType(viewModel, MovementType.TRANSFER)
        assertNull(viewModel.fromWalletId)
        assertEquals(s.conto, viewModel.toWalletId)
        assertNull(viewModel.accrualDate)
        compose.runOnUiThread { viewModel.onFromWalletChosen(s.contanti) }
        toType(viewModel, MovementType.REFUND)
        assertEquals(s.conto, viewModel.walletId)
        assertNull(viewModel.categoryId)
        assertEquals(today, viewModel.accrualDate)
    }

    // RB-RMB-04: la categoria scelta a mano resta scelta a mano tra Uscita e Rimborso (RB-RMB-06):
    // i suggerimenti restano dentro quella scelta.
    @Test
    fun typeChange_betweenExpenseAndRefund_keepsTheManualChoice() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        compose.runOnUiThread { viewModel.onCategoryChosen(s.bar) }
        toType(viewModel, MovementType.REFUND)
        type(viewModel, "ess")
        await { true }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), labels(viewModel))
        type(viewModel, "ape")
        await { viewModel.suggestions.isNotEmpty() }
        assertEquals(listOf("Aperitivo"), labels(viewModel))
    }

    // RB-RMB-06: non ho ancora nessun rimborso; in un nuovo rimborso scrivo "ess" → "Esselunga · Casa › Spesa",
    // presa da un'uscita; toccandola si riempiono descrizione e categoria. Un'uscita non pesca dai rimborsi.
    @Test
    fun refundSuggestions_comeFromExpenses_andExpensesIgnoreRefunds() {
        val s = sample()
        refund(5_00, s.bar, s.conto, "Reso tazzine")
        val viewModel = showForm(walletId = s.conto)
        type(viewModel, "reso")
        await { true }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), labels(viewModel))

        toType(viewModel, MovementType.REFUND)
        // Cambiare tipo non fa comparire suggerimenti.
        assertEquals(emptyList<String>(), labels(viewModel))
        type(viewModel, "ess")
        await { viewModel.suggestions.isNotEmpty() }
        assertEquals(listOf("Esselunga · Casa › Spesa"), labels(viewModel))
        compose.runOnUiThread { viewModel.onSuggestionChosen(viewModel.suggestions.first()) }
        assertEquals("Esselunga", viewModel.description)
        assertEquals(s.spesa, viewModel.categoryId)
        type(viewModel, "reso")
        await { viewModel.suggestions.isNotEmpty() }
        assertEquals(listOf("Reso tazzine · Bar"), labels(viewModel))
    }

    // Salvataggio di un rimborso dal modulo: il saldo sale e la competenza viene salvata.
    @Test
    fun save_refundFromTheForm_raisesTheBalance() {
        val s = sample()
        val viewModel = showForm(walletId = s.conto)
        compose.runOnUiThread {
            viewModel.onTypeChange(MovementType.REFUND)
            viewModel.onAmountChange("27,15")
            viewModel.save()
        }
        await { viewModel.categoryError }
        compose.runOnUiThread {
            viewModel.onCategoryChosen(s.spesa)
            viewModel.onAccrualDateChange(today.minusDays(9))
            viewModel.save()
        }
        await { viewModel.closed }
        val saved = runBlocking { movements.get(viewModel.savedId!!)!! }
        assertEquals(MovementType.REFUND, saved.type)
        assertEquals(today.minusDays(9), saved.accrualDate)
        val all = runBlocking { wallets.wallets(today).first() }
        assertEquals(2_025_60L + 27_15L, all.first { it.id == s.conto }.balance)
    }
}
