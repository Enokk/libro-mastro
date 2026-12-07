package io.github.enokk.libromastro.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import io.github.enokk.libromastro.movement.AmountSign
import io.github.enokk.libromastro.movement.MovementDraft
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.movement.OpenMonths
import io.github.enokk.libromastro.ui.common.AmountsVisibility
import io.github.enokk.libromastro.ui.common.LocalAmountsVisibility
import io.github.enokk.libromastro.ui.movement.ArchivedWalletScreen
import io.github.enokk.libromastro.ui.movement.ArchivedWalletViewModel
import io.github.enokk.libromastro.ui.movement.SearchScreen
import io.github.enokk.libromastro.ui.movement.SearchViewModel
import io.github.enokk.libromastro.ui.movement.TotalViewScreen
import io.github.enokk.libromastro.ui.movement.TotalViewViewModel
import io.github.enokk.libromastro.ui.movement.WalletViewScreen
import io.github.enokk.libromastro.ui.movement.WalletViewViewModel
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.ui.wallet.WalletListScreen
import io.github.enokk.libromastro.ui.wallet.WalletListState
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.activeWallets
import io.github.enokk.libromastro.wallet.archivedWallets
import io.github.enokk.libromastro.wallet.total
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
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

private const val HS_LIGHT = "w412dp-h915dp-port-notnight-420dpi"
private const val HS_DARK = "w412dp-h915dp-port-night-420dpi"

/** Importi nascosti (DF §13) e ricerca dei movimenti (DF §14): comportamento e schermate di controllo. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = HS_LIGHT)
class HiddenAndSearchScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val day = LocalDate.of(2026, 11, 26)
    private val today = MutableStateFlow(day)

    private lateinit var db: LibroMastroDatabase
    private lateinit var wallets: WalletRepository
    private lateinit var categories: CategoryRepository
    private lateinit var movements: MovementRepository
    private val settings = MemorySettings()
    private var clock = 1_000L

    /** L'interruttore degli importi nascosti, come lo tiene l'app. */
    private var amountsHidden by mutableStateOf(false)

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
        compose.setContent {
            LibroMastroTheme {
                val visibility = AmountsVisibility(amountsHidden) { amountsHidden = !amountsHidden }
                CompositionLocalProvider(LocalAmountsVisibility provides visibility) { content() }
            }
        }
        compose.waitForIdle()
    }

    private fun await(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun hiddenAmounts() =
        compose.onAllNodes(hasContentDescription("Importo nascosto"), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun wallet(name: String, icon: String?, color: Int, balance: Long = 0, counts: Boolean = true): Long = runBlocking {
        wallets.save(null, WalletDraft(name, icon, color, balance, counts, ""))
        wallets.wallets(day).first().first { it.name == name }.id
    }

    private fun category(name: String, type: CategoryType, icon: String?, color: Int, parent: Long? = null): Long = runBlocking {
        val draft = CategoryDraft(name, type, parent, icon, color)
        categories.save(null, draft)
        categories.idOf(draft)!!
    }

    private fun add(
        type: MovementType, amount: Long, categoryId: Long?, walletId: Long, description: String, date: LocalDate,
        to: Long? = null, note: String = "",
    ): Long = runBlocking {
        movements.save(null, MovementDraft(type, amount, description, categoryId, walletId, to, date, note, null), now = clock++).id!!
    }

    private class Sample(val conto: Long, val vecchio: Long, val esselunga: Long)

    /** Movimenti su più portafogli: uno che non conta nel totale e uno archiviato. */
    private fun sample(): Sample {
        val conto = wallet("Conto BPM", "account_balance", 6, balance = 1_250_00)
        val contanti = wallet("Contanti", "payments", 3, balance = 80_00)
        val salvadanaio = wallet("Salvadanaio", null, 1, balance = 300_00, counts = false)
        val vecchio = wallet("Vecchio conto", "account_balance", 0, balance = 40_00)
        val casa = category("Casa", EXPENSE, "home", 0)
        val spesa = category("Spesa", EXPENSE, "shopping_cart", 3, parent = casa)
        val bar = category("Bar", EXPENSE, "coffee", 1)
        val stipendio = category("Stipendio", INCOME, "badge", 3)

        add(MovementType.EXPENSE, 12_50, bar, vecchio, "Colazioni", day.minusDays(400))
        add(MovementType.INCOME, 1_500_00, stipendio, conto, "Ottobre", day.minusDays(30))
        add(MovementType.EXPENSE, 650_00, casa, conto, "Affitto", day.minusDays(29))
        add(MovementType.EXPENSE, 61_40, spesa, conto, "Esselunga", day.minusDays(27), note = "Con i buoni pasto")
        add(MovementType.TRANSFER, 100_00, null, conto, "Prelievo", day.minusDays(6), to = contanti)
        add(MovementType.TRANSFER, 50_00, null, salvadanaio, "Regalo casa nuova", day.minusDays(5), to = contanti)
        val esselunga = add(MovementType.EXPENSE, 54_30, spesa, conto, "Esselunga", day)
        add(MovementType.EXPENSE, 1_20, bar, contanti, "Caffè", day)
        add(MovementType.EXPENSE, 9_00, bar, salvadanaio, "Aperitivo", day.minusDays(1))
        add(MovementType.EXPENSE, 80_00, casa, conto, "Bolletta luce", day.plusDays(2))
        runBlocking { assertTrue(wallets.archive(vecchio)) }
        return Sample(conto, vecchio, esselunga)
    }

    // --- DF §13: importi nascosti ---

    private fun showWalletView() {
        val viewModel = WalletViewViewModel(wallets, movements, settings, today, OpenMonths())
        show {
            val state by viewModel.state.collectAsState()
            WalletViewScreen(
                state = state, onSelectWallet = viewModel::selectWallet, onNewMovement = {}, onOpenMovement = {},
                onCreateWallet = {}, onOpenWallets = {}, onToggleMonth = viewModel::toggleMonth,
            )
        }
        await { viewModel.state.value != null }
        compose.waitForIdle()
    }

    private fun showTotalView() {
        val viewModel = TotalViewViewModel(wallets, movements, settings, today, OpenMonths())
        show {
            val state by viewModel.state.collectAsState()
            TotalViewScreen(
                state = state, onNewMovement = {}, onOpenMovement = {}, onCreateWallet = {}, onOpenWallets = {},
                onToggleMonth = viewModel::toggleMonth,
            )
        }
        await { viewModel.state.value != null }
        compose.waitForIdle()
    }

    // RB-NAS-01, RB-NAS-02: l'occhio nasconde il saldo in alto e i saldi della scelta del portafoglio; il resto si vede.
    @Test
    fun eye_hidesTheBalance_inTheWalletView_andInThePicker() {
        sample()
        showWalletView()
        assertEquals(0, hiddenAmounts())
        compose.onNodeWithContentDescription("Nascondi gli importi").performClick()
        compose.waitForIdle()
        assertTrue(amountsHidden)
        assertEquals(1, hiddenAmounts())
        // Gli importi delle righe restano visibili.
        assertTrue(shown("−54,30 €"))
        shot("occhio-portafoglio-chiaro")

        compose.onNodeWithText("Conto BPM").performClick()
        compose.waitForIdle()
        // Nell'elenco i saldi dei due portafogli attivi sono nascosti, e non c'è un secondo occhio.
        assertTrue(hiddenAmounts() >= 3)
        assertEquals(1, compose.onAllNodes(hasContentDescription("Mostra gli importi")).fetchSemanticsNodes().size)
        shot("occhio-scelta-portafoglio-chiaro")
    }

    @Test
    fun eye_hidesTheTotal_inTheTotalView() {
        sample()
        amountsHidden = true
        showTotalView()
        assertEquals(1, hiddenAmounts())
        shot("occhio-totale-chiaro")
        compose.onNodeWithContentDescription("Mostra gli importi").performClick()
        compose.waitForIdle()
        assertFalse(amountsHidden)
        assertEquals(0, hiddenAmounts())
        shot("occhio-aperto-totale-chiaro")
    }

    @Test
    @Config(qualifiers = HS_DARK)
    fun eye_dark() {
        sample()
        amountsHidden = true
        showTotalView()
        shot("occhio-totale-scuro")
    }

    // RB-NAS-01, RB-NAS-04: in Gestione portafogli un solo occhio, che nasconde il totale e il saldo di ogni riga.
    @Test
    fun eye_hidesTotalAndEveryBalance_inTheWalletList() {
        sample()
        amountsHidden = true
        val all = runBlocking { wallets.wallets(day).first() }
        show {
            WalletListScreen(
                state = WalletListState(activeWallets(all), archivedWallets(all), total(all)),
                onNewWallet = {}, onOpenWallet = {}, onReorder = {},
            )
        }
        assertEquals(1 + all.size, hiddenAmounts())
        assertEquals(1, compose.onAllNodes(hasContentDescription("Mostra gli importi")).fetchSemanticsNodes().size)
        shot("occhio-gestione-portafogli-chiaro")
    }

    // RB-NAS-01: anche il saldo in alto nei movimenti di un portafoglio archiviato.
    @Test
    fun eye_hidesTheBalance_ofAnArchivedWallet() {
        val s = sample()
        amountsHidden = true
        val viewModel = ArchivedWalletViewModel(wallets, movements, settings, today, s.vecchio)
        show {
            val state by viewModel.state.collectAsState()
            ArchivedWalletScreen(state = state, onBack = {}, onOpenMovement = {}, onToggleMonth = viewModel::toggleMonth)
        }
        await { viewModel.state.value != null }
        compose.waitForIdle()
        assertEquals(1, hiddenAmounts())
        shot("occhio-archiviato-chiaro")
    }

    // --- DF §14: ricerca ---

    private fun showSearch(): SearchViewModel {
        val viewModel = SearchViewModel(movements, settings, today)
        show {
            val query by viewModel.query.collectAsState()
            val state by viewModel.state.collectAsState()
            SearchScreen(query = query, state = state, onQueryChange = viewModel::onQueryChange, onOpenMovement = {}, onBack = {})
        }
        await { viewModel.state.value != null }
        compose.waitForIdle()
        return viewModel
    }

    private fun SearchViewModel.search(text: String): List<String> {
        onQueryChange(text)
        await { query.value == text && state.value != null }
        // Il filtro gira fuori dal filo principale: si aspetta che lo stato segua il testo.
        Thread.sleep(150)
        await { true }
        compose.waitForIdle()
        return state.value!!.found.orEmpty().map { it.description }
    }

    @Test
    fun search_startsFromTheSecondCharacter() {
        sample()
        val viewModel = showSearch()
        assertTrue(shown("Scrivi almeno due caratteri: descrizione, nota, categoria o importo"))
        shot("ricerca-vuota-chiaro")
        viewModel.search("e")
        assertEquals(null, viewModel.state.value!!.found)
        viewModel.search(" e  ")
        assertEquals(null, viewModel.state.value!!.found)
        viewModel.search("zz")
        assertTrue(shown("Nessun movimento trovato"))
    }

    // RB-RIC-01…05: tutti i portafogli, i testi in cui si cerca, più parole, importo, ordine.
    @Test
    fun search_followsTheRules() {
        sample()
        val viewModel = showSearch()
        // Tutti i portafogli, anche archiviati e fuori dal totale; dal più recente.
        assertEquals(listOf("Caffè", "Aperitivo", "Colazioni"), viewModel.search("bar"))
        // Maiuscole e accenti non contano; si cerca anche in mezzo a una parola.
        assertEquals(listOf("Caffè"), viewModel.search("CAFFE"))
        assertEquals(listOf("Esselunga", "Esselunga"), viewModel.search("lunga"))
        // La nota.
        assertEquals(listOf("Esselunga"), viewModel.search("buoni"))
        // La categoria madre non vale per le sottocategorie; "casa" si trova anche in una descrizione.
        assertEquals(listOf("Bolletta luce", "Regalo casa nuova", "Affitto"), viewModel.search("casa"))
        assertEquals(listOf("Esselunga", "Esselunga"), viewModel.search("spesa"))
        assertEquals(emptyList<String>(), viewModel.search("casa spesa"))
        // I portafogli solo per i trasferimenti.
        assertEquals(listOf("Regalo casa nuova", "Prelievo"), viewModel.search("contanti"))
        // Più parole: tutte, in testi diversi.
        assertEquals(listOf("Esselunga"), viewModel.search("spesa  buoni"))
        // L'importo.
        assertEquals(listOf("Esselunga"), viewModel.search("54"))
        assertEquals(listOf("Esselunga"), viewModel.search("54,3"))
        assertEquals(listOf("Esselunga"), viewModel.search("esse 61,40"))
        assertEquals(listOf("Ottobre"), viewModel.search("1.500"))
        assertEquals(emptyList<String>(), viewModel.search("54,31"))
        // Un trasferimento, cercando tra tutti i portafogli, non ha segno.
        viewModel.search("prelievo")
        assertEquals(AmountSign.NONE, viewModel.state.value!!.found!!.single().sign)
    }

    @Test
    fun search_showsCountAndRows() {
        sample()
        val viewModel = showSearch()
        viewModel.search("a")
        viewModel.search("ol")
        // "Bolletta luce" (futura), "Colazioni" (archiviato, di un altro anno).
        assertTrue(shown("2 movimenti"))
        assertTrue(shown("previsto il 28 nov 2026"))
        assertTrue(shown("22 ott 2025"))
        shot("ricerca-due-chiaro")
        viewModel.search("es")
        shot("ricerca-risultati-chiaro")
        viewModel.search("colazioni")
        assertTrue(shown("1 movimento"))
    }

    @Test
    @Config(qualifiers = HS_DARK)
    fun search_dark() {
        sample()
        val viewModel = showSearch()
        viewModel.search("es")
        shot("ricerca-risultati-scuro")
    }

    // RB-RIC-07: l'elenco segue le modifiche; un movimento che non corrisponde più sparisce.
    @Test
    fun search_followsTheChanges() {
        val s = sample()
        val viewModel = showSearch()
        assertEquals(2, viewModel.search("esse").size)
        runBlocking { movements.delete(s.esselunga) }
        await { viewModel.state.value?.found?.size == 1 }
        compose.waitForIdle()
        assertTrue(shown("1 movimento"))
    }
}
