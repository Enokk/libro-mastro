package io.github.enokk.libromastro.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import io.github.enokk.libromastro.movement.MovementDraft
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.movement.OpenMonths
import io.github.enokk.libromastro.ui.manage.ManageScreen
import io.github.enokk.libromastro.ui.movement.ArchivedWalletScreen
import io.github.enokk.libromastro.ui.movement.ArchivedWalletViewModel
import io.github.enokk.libromastro.ui.movement.RowStyle
import io.github.enokk.libromastro.ui.movement.TotalViewScreen
import io.github.enokk.libromastro.ui.movement.TotalViewState
import io.github.enokk.libromastro.ui.movement.TotalViewStatus
import io.github.enokk.libromastro.ui.movement.TotalViewViewModel
import io.github.enokk.libromastro.ui.movement.WalletViewScreen
import io.github.enokk.libromastro.ui.movement.WalletViewViewModel
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.ui.wallet.WalletFormScreen
import io.github.enokk.libromastro.ui.wallet.WalletFormViewModel
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

private const val LIGHT = "w412dp-h915dp-port-notnight-420dpi"
private const val DARK = "w412dp-h915dp-port-night-420dpi"

/** Schermate di controllo e comportamento dell'elenco per mesi, della vista Totale e di SCH-WAL-06 (tappa B7). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = LIGHT)
class MonthViewsScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val day = LocalDate.of(2026, 11, 26)
    private val today = MutableStateFlow(day)
    private val november = LocalDate.of(2026, 11, 1)
    private val october = LocalDate.of(2026, 10, 1)

    private lateinit var db: LibroMastroDatabase
    private lateinit var wallets: WalletRepository
    private lateinit var categories: CategoryRepository
    private lateinit var movements: MovementRepository
    private val settings = MemorySettings()
    private val openMonths = OpenMonths()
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

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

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
        to: Long? = null, accrual: LocalDate? = null,
    ): Long = runBlocking {
        movements.save(null, MovementDraft(type, amount, description, categoryId, walletId, to, date, "", accrual), now = clock++).id!!
    }

    private class Sample(val conto: Long, val contanti: Long, val satispay: Long, val vecchio: Long, val farmacia: Long)

    /** Tre mesi di movimenti su più portafogli: uno senza icona, uno che non conta nel totale, uno archiviato. */
    private fun sample(): Sample {
        val conto = wallet("Conto BPM", "account_balance", 6, balance = 1_250_00)
        val contanti = wallet("Contanti", "payments", 3, balance = 80_00)
        val satispay = wallet("Satispay", null, 9, balance = 25_00)
        val salvadanaio = wallet("Salvadanaio", null, 1, balance = 300_00, counts = false)
        val vecchio = wallet("Vecchio conto", "account_balance", 0, balance = 40_00)
        val casa = category("Casa", EXPENSE, "home", 0)
        val spesa = category("Spesa", EXPENSE, "shopping_cart", 3, parent = casa)
        val bar = category("Bar", EXPENSE, "coffee", 1)
        val salute = category("Salute", EXPENSE, null, 9)
        val stipendio = category("Stipendio", INCOME, "badge", 3)

        add(MovementType.EXPENSE, 35_00, spesa, vecchio, "Ultima spesa", day.minusDays(70))
        add(MovementType.EXPENSE, 12_50, bar, vecchio, "Colazioni", day.minusDays(40))
        add(MovementType.INCOME, 1_500_00, stipendio, conto, "Ottobre", day.minusDays(30))
        add(MovementType.EXPENSE, 650_00, casa, conto, "Affitto", day.minusDays(29))
        add(MovementType.EXPENSE, 61_40, spesa, conto, "Esselunga", day.minusDays(27))
        add(MovementType.INCOME, 1_500_00, stipendio, conto, "Novembre", day.minusDays(1))
        add(MovementType.EXPENSE, 650_00, casa, conto, "Affitto", day.minusDays(1))
        add(MovementType.TRANSFER, 100_00, null, conto, "Prelievo", day.minusDays(6), to = contanti)
        add(MovementType.TRANSFER, 50_00, null, conto, "Risparmio", day.minusDays(5), to = salvadanaio)
        val farmacia = add(MovementType.EXPENSE, 18_90, salute, satispay, "Farmacia comunale di via Roma, ricetta e integratori", day.minusDays(3))
        add(MovementType.EXPENSE, 54_30, spesa, conto, "Esselunga", day)
        add(MovementType.EXPENSE, 1_20, bar, contanti, "", day)
        add(MovementType.EXPENSE, 12_00, bar, satispay, "Aperitivo", day)
        add(MovementType.REFUND, 20_00, spesa, conto, "Reso", day.minusDays(2), accrual = day.minusDays(27))
        add(MovementType.EXPENSE, 80_00, casa, conto, "Bolletta luce", day.plusDays(2))
        add(MovementType.EXPENSE, 45_00, casa, conto, "Bolletta gas", day.plusDays(12))
        runBlocking { assertTrue(wallets.archive(vecchio)) }
        return Sample(conto, contanti, satispay, vecchio, farmacia)
    }

    private fun walletModel() = WalletViewViewModel(wallets, movements, settings, today, openMonths)

    private fun totalModel() = TotalViewViewModel(wallets, movements, settings, today, openMonths)

    private fun showWalletView(viewModel: WalletViewViewModel = walletModel()): WalletViewViewModel {
        show {
            val state by viewModel.state.collectAsState()
            WalletViewScreen(
                state = state, onSelectWallet = viewModel::selectWallet, onNewMovement = {}, onOpenMovement = {},
                onCreateWallet = {}, onOpenWallets = {}, onToggleMonth = viewModel::toggleMonth,
            )
        }
        await { viewModel.state.value != null }
        compose.waitForIdle()
        return viewModel
    }

    private fun showTotalView(style: RowStyle = RowStyle.TOTAL_BADGE): TotalViewViewModel {
        val viewModel = totalModel()
        show {
            val state by viewModel.state.collectAsState()
            TotalViewScreen(
                state = state, onNewMovement = {}, onOpenMovement = {}, onCreateWallet = {}, onOpenWallets = {},
                onToggleMonth = viewModel::toggleMonth, style = style,
            )
        }
        await { viewModel.state.value != null }
        compose.waitForIdle()
        return viewModel
    }

    private fun showArchived(walletId: Long): ArchivedWalletViewModel {
        val viewModel = ArchivedWalletViewModel(wallets, movements, settings, today, walletId)
        show {
            val state by viewModel.state.collectAsState()
            ArchivedWalletScreen(state = state, onBack = {}, onOpenMovement = {}, onToggleMonth = viewModel::toggleMonth)
        }
        await { viewModel.state.value != null }
        compose.waitForIdle()
        return viewModel
    }

    private fun openTitles(viewModel: WalletViewViewModel) =
        viewModel.state.value!!.months.filter { it.open }.map { it.title }

    private fun openTitles(viewModel: TotalViewViewModel) =
        viewModel.state.value!!.months.filter { it.open }.map { it.title }

    // --- Vista Portafoglio ---

    @Test
    fun wallet_months_light() { sample(); showWalletView(); shot("mesi-portafoglio-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun wallet_months_dark() { sample(); showWalletView(); shot("mesi-portafoglio-scuro") }

    // DF §5.3: più mesi aperti insieme; il mese corrente si può chiudere.
    @Test
    fun wallet_toggleMonths_byTouchingTheHeaders() {
        sample()
        val viewModel = showWalletView()
        assertEquals(listOf("novembre 2026"), openTitles(viewModel))
        assertFalse(shown("Ottobre"))

        compose.onNodeWithText("ottobre 2026").performClick()
        await { shown("Ottobre") }
        assertEquals(listOf("novembre 2026", "ottobre 2026"), openTitles(viewModel))
        shot("mesi-due-aperti-chiaro")

        compose.onNodeWithText("novembre 2026").performClick()
        await { !shown("Novembre") }
        assertEquals(listOf("ottobre 2026"), openTitles(viewModel))
        shot("mesi-corrente-chiuso-chiaro")
    }

    // DF §5.3, esempio: apro ottobre su Conto BPM; passo a Contanti → ottobre è aperto; nella vista Totale → è chiuso.
    @Test
    fun openMonths_areSharedAcrossWallets_notAcrossViews() {
        val s = sample()
        val viewModel = showWalletView()
        compose.runOnUiThread { viewModel.toggleMonth(october) }
        await { openTitles(viewModel) == listOf("novembre 2026", "ottobre 2026") }
        compose.runOnUiThread { viewModel.selectWallet(s.contanti) }
        await { viewModel.state.value?.wallet?.id == s.contanti }
        // Contanti non ha movimenti in ottobre: il mese non c'è nell'elenco, ma la scelta resta per il Conto.
        compose.runOnUiThread { viewModel.selectWallet(s.conto) }
        await { viewModel.state.value?.wallet?.id == s.conto && openTitles(viewModel).size == 2 }

        val total = totalModel()
        val reading = CoroutineScope(Dispatchers.Unconfined).launch { total.state.collect {} }
        await { total.state.value != null }
        assertEquals(listOf("novembre 2026"), openTitles(total))
        reading.cancel()
    }

    // RB-TRX-06: con il giorno d'inizio 27 cambiano i nomi dei mesi e i netti, e si riparte dal solo mese corrente.
    @Test
    fun startDayChange_renamesTheMonths_andResetsTheOpenOnes() {
        sample()
        val viewModel = showWalletView()
        compose.runOnUiThread { viewModel.toggleMonth(october) }
        await { openTitles(viewModel).size == 2 }
        runBlocking { settings.setMonthStartDay(27) }
        await { openTitles(viewModel) == listOf("27 ott – 26 nov 2026") }
        assertEquals(
            listOf("27 nov – 26 dic 2026", "27 ott – 26 nov 2026"),
            viewModel.state.value!!.months.map { it.title },
        )
        compose.waitForIdle()
        shot("mesi-giorno-27-chiaro")
    }

    // RB-NAV-03: al cambio di giorno la bolletta futura diventa normale, il saldo scende e il netto la conta.
    @Test
    fun dayChange_updatesFutureMovements_balanceAndNet() {
        sample()
        val viewModel = showWalletView()
        val before = viewModel.state.value!!
        val bill = before.months.flatMap { it.movements }.first { it.description == "Bolletta luce" }
        assertTrue(bill.future)
        val net = before.months.first { it.current }.net

        today.value = day.plusDays(2)
        await { viewModel.state.value!!.months.flatMap { it.movements }.first { it.description == "Bolletta luce" }.future.not() }
        val after = viewModel.state.value!!
        assertEquals(before.wallet!!.balance - 80_00, after.wallet!!.balance)
        assertEquals(net - 80_00, after.months.first { it.current }.net)

        // Cambio di mese: dicembre diventa il mese corrente ed è il solo aperto.
        compose.runOnUiThread { viewModel.toggleMonth(october) }
        today.value = LocalDate.of(2026, 12, 1)
        await { openTitles(viewModel) == listOf("dicembre 2026") }
        assertEquals(listOf(true, false, false), viewModel.state.value!!.months.map { it.current })
    }

    // SCH-TRX-03, "Salva": al ritorno il mese del movimento salvato è aperto.
    @Test
    fun reveal_opensTheMonthOfTheSavedMovement() {
        val s = sample()
        val viewModel = showWalletView()
        val old = add(MovementType.EXPENSE, 9_00, runBlocking { categories.categories().first().first().id }, s.conto, "Vecchia", october.plusDays(4))
        compose.runOnUiThread { viewModel.reveal(old) }
        await { viewModel.state.value!!.months.flatMap { it.movements }.any { it.id == old } }
        assertEquals(listOf("novembre 2026", "ottobre 2026"), openTitles(viewModel))
    }

    // --- Vista Totale ---

    @Test
    fun total_badge_light() { sample(); showTotalView(); shot("totale-cerchietto-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun total_badge_dark() { sample(); showTotalView(); shot("totale-cerchietto-scuro") }

    @Test @Config(fontScale = 1.3f)
    fun total_badge_largeText_light() { sample(); showTotalView(); shot("totale-cerchietto-testo-grande-chiaro") }

    @Test
    fun total_thirdLine_light() { sample(); showTotalView(RowStyle.TOTAL_THIRD_LINE); shot("totale-terza-riga-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun total_thirdLine_dark() { sample(); showTotalView(RowStyle.TOTAL_THIRD_LINE); shot("totale-terza-riga-scuro") }

    @Test @Config(fontScale = 1.3f)
    fun total_thirdLine_largeText_light() { sample(); showTotalView(RowStyle.TOTAL_THIRD_LINE); shot("totale-terza-riga-testo-grande-chiaro") }

    // SCH-TRX-05: totale e netti; il Salvadanaio non conta, il portafoglio archiviato sì.
    @Test
    fun total_state_followsTheWallets() {
        sample()
        val viewModel = showTotalView()
        val state = viewModel.state.value!!
        assertEquals(TotalViewStatus.READY, state.status)
        assertFalse(state.allArchived)
        val all = runBlocking { wallets.wallets(day).first() }
        assertEquals(all.filter { it.countsInTotal }.sumOf { it.balance }, state.total)
        val rows = state.months.first { it.current }.movements
        assertTrue(rows.none { it.description == "Bolletta gas" })
        // Novembre: stipendio − affitto − farmacia − spesa − bar − aperitivo − risparmio (verso chi non conta); il prelievo vale zero.
        assertEquals(1_500_00 - 650_00 - 18_90 - 54_30 - 1_20 - 12_00 - 50_00L, state.months.first { it.current }.net)
        // Ottobre: stipendio − affitto − spesa + reso (competenza) − colazioni del portafoglio archiviato.
        assertEquals(1_500_00 - 650_00 - 61_40 + 20_00 - 12_50L, state.months.first { it.start == october }.net)
    }

    @Test
    fun total_noWallets_light() { showTotalView(); shot("totale-nessun-portafoglio-chiaro") }

    @Test
    fun total_noneCounts_light() {
        wallet("Salvadanaio", null, 1, balance = 300_00, counts = false)
        val viewModel = showTotalView()
        assertEquals(TotalViewStatus.NONE_COUNTS, viewModel.state.value!!.status)
        shot("totale-nessuno-conta-chiaro")
    }

    @Test
    fun total_allArchived_light() {
        val conto = wallet("Conto BPM", "account_balance", 6, balance = 100_00)
        val bar = category("Bar", EXPENSE, "coffee", 1)
        add(MovementType.EXPENSE, 12_00, bar, conto, "Aperitivo", day)
        runBlocking { assertTrue(wallets.archive(conto)) }
        val viewModel = showTotalView()
        assertTrue(viewModel.state.value!!.allArchived)
        assertEquals(88_00L, viewModel.state.value!!.total)
        shot("totale-tutti-archiviati-chiaro")
    }

    // --- SCH-WAL-06 ---

    @Test
    fun archived_light() {
        val s = sample()
        val viewModel = showArchived(s.vecchio)
        compose.runOnUiThread { viewModel.toggleMonth(october) }
        await { shown("Colazioni") }
        // I mesi aperti qui sono solo di questa schermata.
        runBlocking { assertEquals(setOf(november), openMonths.also { it.sync(november) }.open(OpenMonths.WALLET_VIEW).first()) }
        shot("archiviato-movimenti-chiaro")
    }

    @Test @Config(qualifiers = DARK)
    fun archived_dark() { val s = sample(); showArchived(s.vecchio); shot("archiviato-movimenti-scuro") }

    @Test
    fun walletForm_archived_light() {
        val s = sample()
        val viewModel = WalletFormViewModel(wallets, s.vecchio)
        var opened: Long? = null
        show { WalletFormScreen(viewModel, onClose = {}, onOpenMovements = { opened = it }) }
        await { viewModel.loaded }
        compose.waitForIdle()
        shot("portafoglio-archiviato-modulo-chiaro")
        compose.onNodeWithText("Vedi movimenti").performClick()
        compose.waitForIdle()
        assertEquals(s.vecchio, opened)
    }

    // --- SCH-NAV-01: giorno d'inizio del mese ---

    @Test
    fun startDayDialog_light() {
        var chosen: Int? = null
        show { ManageScreen("1.0.0", 1, {}, {}, { chosen = it }) }
        compose.onNodeWithText("Giorno d'inizio del mese").performClick()
        compose.waitForIdle()
        shot("giorno-inizio-chiaro")
        compose.onNodeWithText("27").performClick()
        compose.onNodeWithText("Conferma").performClick()
        compose.waitForIdle()
        assertEquals(27, chosen)
    }

    @Test @Config(qualifiers = DARK)
    fun startDayDialog_dark() {
        var chosen: Int? = null
        show { ManageScreen("1.0.0", 27, {}, {}, { chosen = it }) }
        compose.onNodeWithText("Giorno d'inizio del mese").performClick()
        compose.waitForIdle()
        shot("giorno-inizio-scuro")
        compose.onNodeWithText("Annulla").performClick()
        compose.waitForIdle()
        assertEquals(null, chosen)
    }
}
