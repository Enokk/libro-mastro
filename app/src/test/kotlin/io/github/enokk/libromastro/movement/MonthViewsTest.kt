package io.github.enokk.libromastro.movement

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.enokk.libromastro.category.CategoryDraft
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import io.github.enokk.libromastro.wallet.total
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Mesi, netti e vista Totale (RB-TRX-05…07, RB-TRF-04…06, RB-RMB-01) provati sulla base dati vera (in memoria). */
@RunWith(AndroidJUnit4::class)
class MonthViewsTest {

    private val today = LocalDate.of(2026, 11, 26)
    private val november = LocalDate.of(2026, 11, 1)
    private val december = LocalDate.of(2026, 12, 1)
    private lateinit var db: LibroMastroDatabase
    private lateinit var wallets: WalletRepository
    private lateinit var categories: CategoryRepository
    private lateinit var repository: MovementRepository
    private var clock = 1_000L

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wallets = WalletRepository(db)
        categories = CategoryRepository(db)
        repository = MovementRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun day(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)

    private suspend fun wallet(name: String, balance: Long = 0, counts: Boolean = true): Long {
        wallets.save(null, WalletDraft(name, null, 0, balance, counts, ""))
        return wallets.wallets(today).first().first { it.name == name }.id
    }

    private suspend fun balance(id: Long, on: LocalDate): Long = wallets.wallets(on).first().first { it.id == id }.balance

    private suspend fun category(name: String, type: CategoryType = CategoryType.EXPENSE): Long {
        val draft = CategoryDraft(name, type, null, null, 0)
        categories.save(null, draft)
        return categories.idOf(draft)!!
    }

    private suspend fun save(draft: MovementDraft): Long {
        val saved = repository.save(null, draft, now = clock++)
        assertEquals(SaveMovementResult.SAVED, saved.result)
        return saved.id!!
    }

    private suspend fun expense(amount: Long, category: Long, wallet: Long, date: LocalDate = today, description: String = "") =
        save(MovementDraft(MovementType.EXPENSE, amount, description, category, wallet, null, date, ""))

    private suspend fun income(amount: Long, category: Long, wallet: Long, date: LocalDate = today, description: String = "") =
        save(MovementDraft(MovementType.INCOME, amount, description, category, wallet, null, date, ""))

    private suspend fun transfer(amount: Long, from: Long, to: Long, date: LocalDate = today, description: String = "") =
        save(MovementDraft(MovementType.TRANSFER, amount, description, null, from, to, date, ""))

    private suspend fun refund(
        amount: Long, category: Long, wallet: Long, date: LocalDate, accrual: LocalDate, description: String = "",
    ) = save(MovementDraft(MovementType.REFUND, amount, description, category, wallet, null, date, "", accrual))

    private fun of(walletId: Long) = MovementView.OfWallet(walletId)

    // RB-TRX-07: novembre con entrata 1.500,00, uscite 300,00 e 200,00, e un'uscita futura di 80,00 → netto +1.000,00.
    // RB-GEN-02: l'importo è sempre positivo; nei calcoli e nella riga l'entrata vale + e l'uscita −.
    @Test
    fun net_followsTheExample_andSkipsFutureMovements() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        income(1_500_00, stipendio, conto, day(11, 2))
        expense(300_00, spesa, conto, day(11, 10))
        expense(200_00, spesa, conto, day(11, 20))
        expense(80_00, spesa, conto, day(11, 30))
        assertEquals(1_000_00, repository.net(of(conto), november, today))
        assertEquals(1_000_00, repository.net(MovementView.Total, november, today))
        // RB-TRX-04, RB-NAV-03: dal 30/11 l'uscita futura conta da sola.
        assertEquals(920_00, repository.net(of(conto), november, day(11, 30)))
        // La riga futura c'è, attenuata, in cima al mese corrente.
        val rows = repository.allMovements(of(conto), today)
        assertEquals(listOf(true, false, false, false), rows.map { it.future })
        assertEquals(listOf(AmountSign.MINUS, AmountSign.MINUS, AmountSign.MINUS, AmountSign.PLUS), rows.map { it.sign })
        assertTrue(rows.all { it.month == november })
        assertFalse(repository.allMovements(of(conto), day(11, 30)).first().future)
    }

    // RB-TRF-04, esempio in Contanti: prelievo di 200,00 dal Conto e uscite per 150,00 → netto +50,00.
    @Test
    fun walletNet_countsTransfers() = runTest {
        val conto = wallet("Conto", 1_000_00)
        val contanti = wallet("Contanti")
        val spesa = category("Spesa")
        transfer(200_00, conto, contanti, day(11, 5))
        expense(100_00, spesa, contanti, day(11, 6))
        expense(50_00, spesa, contanti, day(11, 7))
        assertEquals(50_00, repository.net(of(contanti), november, today))
        assertEquals(-200_00, repository.net(of(conto), november, today))
        // Entrambi contano nel totale: nella vista Totale il trasferimento vale zero.
        assertEquals(-150_00, repository.net(MovementView.Total, november, today))
        // Saldo di fine mese = saldo di inizio + netto.
        assertEquals(50_00, balance(contanti, today))
        assertEquals(800_00, balance(conto, today))
        // RB-TRF-08: per la data futura un trasferimento segue le regole delle transazioni (RB-TRX-04): non conta finché non arriva.
        transfer(30_00, conto, contanti, day(11, 28))
        assertEquals(50_00, repository.net(of(contanti), november, today))
        assertEquals(80_00, repository.net(of(contanti), november, day(11, 28)))
    }

    // RB-TRX-05, RB-TRF-04, RB-TRF-05: cosa mostra la vista Totale e con che segno contano i trasferimenti.
    @Test
    fun totalView_showsCountingWallets_andTransfersOnce() = runTest {
        val conto = wallet("Conto", 1_000_00)
        val contanti = wallet("Contanti")
        val salvadanaio = wallet("Salvadanaio", counts = false)
        val altro = wallet("Altro", counts = false)
        val spesa = category("Spesa")
        expense(10_00, spesa, conto, description = "del conto")
        expense(5_00, spesa, salvadanaio, description = "del salvadanaio")
        transfer(200_00, conto, contanti, description = "prelievo")
        transfer(100_00, conto, salvadanaio, description = "risparmio")
        transfer(40_00, salvadanaio, contanti, description = "ripresa")
        transfer(7_00, salvadanaio, altro, description = "fuori dal totale")

        val rows = repository.allMovements(MovementView.Total, today)
        assertEquals(listOf("ripresa", "risparmio", "prelievo", "del conto"), rows.map { it.description })
        assertEquals(
            listOf(AmountSign.PLUS, AmountSign.MINUS, AmountSign.NONE, AmountSign.MINUS),
            rows.map { it.sign },
        )
        // Il titolo del trasferimento ha origine e destinazione; la transazione porta il suo portafoglio.
        assertEquals(listOf("Salvadanaio", "Conto", "Conto", "Conto"), rows.map { it.walletName })
        assertEquals(listOf("Contanti", "Salvadanaio", "Contanti", null), rows.map { it.toWalletName })
        assertEquals(-10_00 - 100_00 + 40_00, repository.net(MovementView.Total, november, today))
        // Saldo di fine mese = saldo di inizio + netto, anche per il totale.
        assertEquals(1_000_00 - 70_00, total(wallets.wallets(today).first()))

        // Nella vista Portafoglio il trasferimento c'è sia nell'origine sia nella destinazione.
        val ofSalvadanaio = repository.allMovements(of(salvadanaio), today)
        assertEquals(listOf("fuori dal totale", "ripresa", "risparmio", "del salvadanaio"), ofSalvadanaio.map { it.description })
        assertEquals(
            listOf(AmountSign.MINUS, AmountSign.MINUS, AmountSign.PLUS, AmountSign.MINUS),
            ofSalvadanaio.map { it.sign },
        )
        assertEquals(listOf("Altro", "Contanti", "Conto", null), ofSalvadanaio.map { it.otherWalletName })
        assertEquals(-5_00 + 100_00 - 40_00 - 7_00, repository.net(of(salvadanaio), november, today))
    }

    // DF §9: accendere o spegnere "Conta nel totale" fa entrare o uscire le transazioni e cambia segno ai trasferimenti.
    @Test
    fun countsInTotal_switch_changesTheTotalView() = runTest {
        val conto = wallet("Conto")
        val contanti = wallet("Contanti")
        val spesa = category("Spesa")
        expense(10_00, spesa, contanti, description = "caffè")
        transfer(200_00, conto, contanti, description = "prelievo")
        assertEquals(-10_00, repository.net(MovementView.Total, november, today))

        wallets.save(contanti, WalletDraft("Contanti", null, 0, 0, false, ""))
        val rows = repository.allMovements(MovementView.Total, today)
        assertEquals(listOf("prelievo"), rows.map { it.description })
        assertEquals(AmountSign.MINUS, rows.single().sign)
        assertEquals(-200_00, repository.net(MovementView.Total, november, today))

        wallets.save(conto, WalletDraft("Conto", null, 0, 0, false, ""))
        assertTrue(repository.monthSummaries(MovementView.Total, today, 1).first().isEmpty())
    }

    // RB-TRX-05, D-WAL-03: un portafoglio archiviato che conta resta nella vista Totale; SCH-WAL-06 ne legge i movimenti.
    @Test
    fun archivedWallet_staysInTheTotalView() = runTest {
        val conto = wallet("Conto")
        val vecchio = wallet("Vecchio conto")
        val spesa = category("Spesa")
        expense(10_00, spesa, vecchio, day(10, 10), "ottobre")
        expense(20_00, spesa, conto, description = "novembre")
        assertTrue(wallets.archive(vecchio))
        assertEquals(listOf("novembre", "ottobre"), repository.allMovements(MovementView.Total, today).map { it.description })
        assertEquals(-10_00, repository.net(MovementView.Total, day(10, 1), today))
        assertEquals(listOf("ottobre"), repository.allMovements(of(vecchio), today).map { it.description })
        assertEquals(-10_00, repository.net(of(vecchio), day(10, 1), today))
    }

    // RB-TRX-06: con G = 27 il 26/11 sta nel mese "27 ott – 26 nov" e il 27/11 in "27 nov – 26 dic"; cambiare G non riscrive nulla.
    @Test
    fun startDay_movesMovementsBetweenMonths() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val first = expense(10_00, spesa, conto, day(11, 26), "il 26")
        val second = expense(20_00, spesa, conto, day(11, 27), "il 27")
        val on = day(11, 30)
        val view = of(conto)

        assertEquals(listOf(MonthSummary(november, -30_00)), repository.monthSummaries(view, on, 1).first())
        assertEquals(
            listOf(MonthSummary(day(11, 27), -20_00), MonthSummary(day(10, 27), -10_00)),
            repository.monthSummaries(view, on, 27).first().sortedByDescending { it.start },
        )
        assertEquals(day(10, 27), repository.monthOf(first, on, 27))
        assertEquals(day(11, 27), repository.monthOf(second, on, 27))
        assertEquals(november, repository.monthOf(second, on, 1))
        assertNull(repository.monthOf(999, on, 1))
        assertEquals(
            listOf("il 26"),
            repository.monthMovements(view, on, 27, setOf(day(10, 27))).first().map { it.description },
        )
        assertEquals(day(11, 27), repository.allMovements(view, on, 27).first().month)
    }

    // RB-RMB-01, esempio completo: i rimborsi stanno e contano nel mese della Competenza, da quando sono arrivati.
    @Test
    fun refunds_followTheFullExample() = runTest {
        val conto = wallet("Conto", 1_000_00)
        val spesa = category("Spesa")
        val abbigliamento = category("Abbigliamento")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        income(1_500_00, stipendio, conto, day(11, 2))
        expense(120_00, spesa, conto, day(11, 15), "spesa grossa")
        expense(70_00, abbigliamento, conto, day(11, 20), "giacca")
        income(1_500_00, stipendio, conto, day(12, 2))
        expense(100_00, spesa, conto, day(12, 5))
        income(30_00, stipendio, conto, day(12, 10))
        refund(50_00, spesa, conto, day(12, 20), day(11, 15), "reso spesa")
        refund(70_00, abbigliamento, conto, day(12, 25), day(11, 20), "reso giacca")

        for (view in listOf(of(conto), MovementView.Total)) {
            // Fine novembre: saldo 2.310,00, netto +1.310,00; i rimborsi sono futuri e stanno in dicembre.
            assertEquals(1_310_00, repository.net(view, november, day(11, 30)))
            assertEquals(0, repository.net(view, december, day(11, 30)))
            assertEquals(
                listOf(december, december),
                repository.allMovements(view, day(11, 30)).filter { it.isRefund }.map { it.month },
            )
            // Dal 20/12 e dal 25/12 il netto di novembre sale; quello di dicembre non li conta.
            assertEquals(1_310_00, repository.net(view, november, day(12, 19)))
            assertEquals(1_360_00, repository.net(view, november, day(12, 20)))
            assertEquals(1_430_00, repository.net(view, november, day(12, 25)))
            assertEquals(1_430_00, repository.net(view, december, day(12, 31)))
            val atTheEnd = repository.allMovements(view, day(12, 31))
            assertEquals(listOf(november, november), atTheEnd.filter { it.isRefund }.map { it.month })
            // RB-RMB-05: in novembre il rimborso sta subito sopra la spesa dello stesso giorno.
            assertEquals(
                listOf("reso giacca", "giacca", "reso spesa", "spesa grossa", ""),
                atTheEnd.filter { it.month == november }.map { it.description },
            )
        }
        assertEquals(2_310_00, balance(conto, day(11, 30)))
        assertEquals(3_860_00, balance(conto, day(12, 31)))
    }

    // RB-RMB-01, variante: il rimborso della giacca arriva su Contanti invece che sul Conto.
    @Test
    fun refundOnAnotherWallet_countsInThatWalletOnly() = runTest {
        val conto = wallet("Conto", 1_000_00)
        val contanti = wallet("Contanti")
        val spesa = category("Spesa")
        val abbigliamento = category("Abbigliamento")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        income(1_500_00, stipendio, conto, day(11, 2))
        expense(120_00, spesa, conto, day(11, 15))
        expense(70_00, abbigliamento, conto, day(11, 20))
        refund(50_00, spesa, conto, day(12, 20), day(11, 15))
        refund(70_00, abbigliamento, contanti, day(12, 25), day(11, 20), "reso giacca")
        val end = day(12, 31)
        assertEquals(1_430_00, repository.net(MovementView.Total, november, end))
        assertEquals(1_360_00, repository.net(of(conto), november, end))
        assertEquals(listOf(MonthSummary(november, 70_00)), repository.monthSummaries(of(contanti), end, 1).first())
        assertEquals(listOf("reso giacca"), repository.allMovements(of(contanti), end).map { it.description })
    }

    // RB-RMB-01, rimborso futuro: Data 15/3 e Competenza 10/10 → fino al 14/3 sta in marzo e non conta; dal 15/3 sta in ottobre.
    @Test
    fun futureRefund_staysInTheMonthOfItsDate_untilItArrives() = runTest {
        val conto = wallet("Conto")
        val salute = category("Salute")
        val id = refund(80_00, salute, conto, day(3, 15, 2027), day(10, 10))
        val march = day(3, 1, 2027)
        val october = day(10, 1)
        val view = of(conto)

        for (before in listOf(day(12, 6), day(3, 14, 2027))) {
            assertEquals(listOf(MonthSummary(march, 0)), repository.monthSummaries(view, before, 1).first())
            assertEquals(march, repository.monthOf(id, before, 1))
            assertTrue(repository.allMovements(view, before).single().future)
            assertEquals(0, balance(conto, before))
        }
        val arrival = day(3, 15, 2027)
        assertEquals(listOf(MonthSummary(october, 80_00)), repository.monthSummaries(view, arrival, 1).first())
        assertEquals(october, repository.monthOf(id, arrival, 1))
        val row = repository.allMovements(view, arrival).single()
        assertFalse(row.future)
        assertEquals(october, row.month)
        assertEquals(AmountSign.PLUS, row.sign)
        assertEquals(80_00, balance(conto, arrival))
    }

    // RB-RMB-08: nessun controllo sul rapporto con le spese: un rimborso senza spesa, o più grande delle uscite, è accettato.
    @Test
    fun refund_isAcceptedWithoutAnyExpense() = runTest {
        val conto = wallet("Conto")
        val abbigliamento = category("Abbigliamento")
        refund(100_00, abbigliamento, conto, day(11, 20), day(11, 20))
        assertEquals(100_00, balance(conto, today))
        assertEquals(100_00, repository.net(of(conto), november, today))
        // RB-GEN-02: il rimborso ha una categoria di uscita ma vale +.
        assertEquals(AmountSign.PLUS, repository.allMovements(of(conto), today).single().sign)

        expense(70_00, abbigliamento, conto, day(11, 21))
        refund(200_00, abbigliamento, conto, day(11, 22), day(11, 22))
        assertEquals(230_00, repository.net(of(conto), november, today))
    }

    // DF §9: correggere il saldo iniziale cambia saldo e totale, non i netti dei mesi.
    @Test
    fun initialBalance_doesNotChangeTheNets() = runTest {
        val conto = wallet("Conto", 100_00)
        val spesa = category("Spesa")
        expense(10_00, spesa, conto)
        wallets.save(conto, WalletDraft("Conto", null, 0, 500_00, true, ""))
        assertEquals(490_00, balance(conto, today))
        assertEquals(-10_00, repository.net(of(conto), november, today))
        assertEquals(-10_00, repository.net(MovementView.Total, november, today))
    }
}
