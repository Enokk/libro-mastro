package io.github.enokk.libromastro.movement

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.enokk.libromastro.category.CategoryDraft
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.category.DeleteCategoryResult
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.wallet.Wallet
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

/** Le regole RB-TRX di questa tappa e il saldo (RB-GEN-03) provati sulla base dati vera (in memoria). */
@RunWith(AndroidJUnit4::class)
class MovementRepositoryTest {

    private val today = LocalDate.of(2026, 11, 26)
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

    private suspend fun wallet(name: String, balance: Long = 0, counts: Boolean = true): Long {
        wallets.save(null, WalletDraft(name, null, 0, balance, counts, ""))
        return allWallets().first { it.name == name }.id
    }

    private suspend fun allWallets(): List<Wallet> = wallets.wallets(today).first()

    private suspend fun balance(id: Long): Long = allWallets().first { it.id == id }.balance

    private suspend fun category(name: String, type: CategoryType = CategoryType.EXPENSE, parent: Long? = null): Long {
        val draft = CategoryDraft(name, type, parent, null, 0)
        categories.save(null, draft)
        return categories.idOf(draft)!!
    }

    private fun draft(
        amount: Long?, categoryId: Long?, walletId: Long?, type: MovementType = MovementType.EXPENSE,
        description: String = "", date: LocalDate = today, note: String = "",
    ) = MovementDraft(type, amount, description, categoryId, walletId, null, date, note)

    /** Salva un movimento valido e ne restituisce l'identificativo; ogni inserimento è "più recente" del precedente. */
    private suspend fun add(
        amount: Long, categoryId: Long, walletId: Long, type: MovementType = MovementType.EXPENSE,
        description: String = "", date: LocalDate = today,
    ): Long {
        val saved = repository.save(null, draft(amount, categoryId, walletId, type, description, date), now = clock++)
        assertEquals(SaveMovementResult.SAVED, saved.result)
        return saved.id!!
    }

    private suspend fun list(walletId: Long): List<MovementItem> = repository.walletMovements(walletId, today, 100).first()

    // RB-GEN-03: saldo iniziale 100,00; entrata 50,00; uscita 30,00 → 120,00.
    @Test
    fun balance_followsIncomesAndExpenses() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val spesa = category("Spesa")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        add(50_00, stipendio, conto, MovementType.INCOME)
        add(30_00, spesa, conto)
        assertEquals(120_00L, balance(conto))
        assertEquals(120_00L, total(allWallets()))
    }

    // RB-TRX-04 (la parte che tocca il saldo): un'uscita futura non conta finché non arriva il suo giorno.
    @Test
    fun balance_ignoresFutureMovementsUntilTheirDay() = runTest {
        val conto = wallet("Conto", balance = 500_00)
        val spesa = category("Spesa")
        add(80_00, spesa, conto, date = LocalDate.of(2026, 11, 30))
        assertEquals(500_00L, balance(conto))
        assertTrue(list(conto).single().future)
        val onTheDay = wallets.wallets(LocalDate.of(2026, 11, 30)).first().first { it.id == conto }
        assertEquals(420_00L, onTheDay.balance)
    }

    // RB-TRX-01
    @Test
    fun amount_mustBeGreaterThanZero() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        assertEquals(SaveMovementResult.AMOUNT_INVALID, repository.save(null, draft(null, spesa, conto)).result)
        assertEquals(SaveMovementResult.AMOUNT_INVALID, repository.save(null, draft(0, spesa, conto)).result)
        assertEquals(SaveMovementResult.AMOUNT_INVALID, repository.save(null, draft(-5, spesa, conto)).result)
        assertEquals(SaveMovementResult.AMOUNT_INVALID, repository.save(null, draft(100_000_000_000L, spesa, conto)).result)
        assertEquals(SaveMovementResult.SAVED, repository.save(null, draft(1, spesa, conto)).result)
        assertEquals(SaveMovementResult.SAVED, repository.save(null, draft(99_999_999_999L, spesa, conto)).result)
    }

    // RB-TRX-02: il verso è sempre uguale al tipo della categoria.
    @Test
    fun category_isRequiredAndMustMatchTheDirection() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        assertEquals(SaveMovementResult.CATEGORY_INVALID, repository.save(null, draft(10, null, conto)).result)
        assertEquals(SaveMovementResult.CATEGORY_INVALID, repository.save(null, draft(10, stipendio, conto)).result)
        assertEquals(
            SaveMovementResult.CATEGORY_INVALID,
            repository.save(null, draft(10, spesa, conto, MovementType.INCOME)).result,
        )
        assertEquals(SaveMovementResult.SAVED, repository.save(null, draft(10, stipendio, conto, MovementType.INCOME)).result)
    }

    // RB-TRX-03: solo portafogli attivi.
    @Test
    fun wallet_isRequiredAndMustBeActive() = runTest {
        val conto = wallet("Conto")
        val vecchio = wallet("Vecchio")
        val spesa = category("Spesa")
        add(10, spesa, vecchio)
        assertTrue(wallets.archive(vecchio))
        assertEquals(SaveMovementResult.WALLET_INVALID, repository.save(null, draft(10, spesa, null)).result)
        assertEquals(SaveMovementResult.WALLET_INVALID, repository.save(null, draft(10, spesa, vecchio)).result)
        assertEquals(SaveMovementResult.SAVED, repository.save(null, draft(10, spesa, conto)).result)
    }

    // RB-WAL-05: le transazioni di un portafoglio archiviato non si modificano né si cancellano.
    @Test
    fun movementsOfAnArchivedWallet_areReadOnly() = runTest {
        val conto = wallet("Conto")
        val vecchio = wallet("Vecchio", balance = 100_00)
        val spesa = category("Spesa")
        val id = add(10_00, spesa, vecchio)
        wallets.archive(vecchio)
        assertTrue(repository.get(id)!!.readOnly)
        assertEquals(SaveMovementResult.READ_ONLY, repository.save(id, draft(20_00, spesa, conto)).result)
        assertFalse(repository.delete(id))
        assertEquals(90_00L, balance(vecchio))
        wallets.reactivate(vecchio)
        assertFalse(repository.get(id)!!.readOnly)
        assertTrue(repository.delete(id))
        assertEquals(100_00L, balance(vecchio))
    }

    // RB-TRX-11: sposto un'uscita di 40,00 da "Conto" a "Contanti" → Conto +40,00, Contanti −40,00, totale invariato.
    @Test
    fun edit_movingToAnotherWallet_movesTheAmountBetweenBalances() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val contanti = wallet("Contanti", balance = 50_00)
        val spesa = category("Spesa")
        val id = add(40_00, spesa, conto)
        assertEquals(60_00L, balance(conto))
        val before = total(allWallets())

        assertEquals(SaveMovementResult.SAVED, repository.save(id, draft(40_00, spesa, contanti)).result)
        assertEquals(100_00L, balance(conto))
        assertEquals(10_00L, balance(contanti))
        assertEquals(before, total(allWallets()))
    }

    // RB-TRX-11: dopo modifica e cancellazione i saldi sono quelli che si avrebbero inserendo così dall'inizio.
    @Test
    fun edit_andDelete_keepBalancesExact() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val spesa = category("Spesa")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        val id = add(30_00, spesa, conto)
        assertEquals(70_00L, balance(conto))

        // Cambio importo e verso: da uscita di 30,00 a entrata di 12,34.
        repository.save(id, draft(12_34, stipendio, conto, MovementType.INCOME))
        assertEquals(112_34L, balance(conto))
        val item = list(conto).single()
        assertEquals(MovementType.INCOME, item.type)
        assertEquals("Stipendio", item.categoryName)

        assertTrue(repository.delete(id))
        assertEquals(100_00L, balance(conto))
        assertTrue(list(conto).isEmpty())
        assertNull(repository.get(id))
    }

    // RB-TRX-13: la descrizione si ripulisce al salvataggio.
    @Test
    fun description_isCleanedWhenSaving() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val id = add(10, spesa, conto, description = " bolletta  luce ")
        assertEquals("bolletta luce", repository.get(id)!!.description)
        val spaces = add(10, spesa, conto, description = "   ")
        assertEquals("", repository.get(spaces)!!.description)
    }

    // §5.3: per data dalla più recente; nello stesso giorno, dall'ultimo inserito. Il momento di
    // inserimento resta quello del primo salvataggio anche dopo una modifica (§5.2).
    @Test
    fun list_isOrderedByDateThenByInsertion() = runTest {
        val conto = wallet("Conto")
        val altro = wallet("Altro")
        val casa = category("Casa")
        val bollette = category("Bollette", parent = casa)
        val first = add(1, casa, conto, description = "primo", date = today)
        add(2, bollette, conto, description = "ieri", date = today.minusDays(1))
        add(3, casa, conto, description = "secondo", date = today)
        add(4, casa, conto, description = "futuro", date = today.plusDays(3))
        add(5, casa, altro, description = "altro portafoglio")

        assertEquals(listOf("futuro", "secondo", "primo", "ieri"), list(conto).map { it.description })
        // RB-CAT-09: la sottocategoria è scritta "Madre › Sottocategoria".
        assertEquals("Casa › Bollette", list(conto).last().categoryName)

        repository.save(first, draft(9, casa, conto, description = "primo modificato"), now = clock++)
        assertEquals(listOf("futuro", "secondo", "primo modificato", "ieri"), list(conto).map { it.description })
    }

    // RQ-05: l'elenco si legge a pezzi.
    @Test
    fun list_readsOnlyTheRequestedRows() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        repeat(7) { add(1, spesa, conto, description = "n$it") }
        assertEquals(listOf("n6", "n5", "n4"), repository.walletMovements(conto, today, 3).first().map { it.description })
        assertEquals(7, repository.walletMovements(conto, today, 100).first().size)
    }

    // RB-CAT-08: ultime uscite inserite su Spesa, Bar, Spesa, Benzina → Spesa, Bar, Benzina (dalla più
    // recente: Benzina, Spesa, Bar). Conta il momento dell'inserimento, non la data.
    @Test
    fun recentCategories_followInsertionOrder_withoutRepetitions() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val bar = category("Bar")
        val benzina = category("Benzina")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        assertTrue(repository.recentCategoryIds(CategoryType.EXPENSE).isEmpty())

        add(1, spesa, conto)
        add(1, bar, conto, date = today.plusDays(10))
        add(1, spesa, conto, date = today.minusDays(30))
        add(1, benzina, conto, date = today.minusDays(60))
        add(1, stipendio, conto, MovementType.INCOME)
        assertEquals(listOf(benzina, spesa, bar), repository.recentCategoryIds(CategoryType.EXPENSE))
        assertEquals(listOf(stipendio), repository.recentCategoryIds(CategoryType.INCOME))

        // Fino a 5.
        (1..6).forEach { add(1, category("Altra $it"), conto) }
        assertEquals(5, repository.recentCategoryIds(CategoryType.EXPENSE).size)
    }

    // RB-TRX-09: coppie senza ripetizioni, dalla più recente, dello stesso verso, esclusa quella in modifica.
    @Test
    fun descriptionUses_arePairsOfTheSameDirection_fromTheMostRecent() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val bar = category("Bar")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        add(1, spesa, conto, description = "Esselunga")
        val barId = add(1, bar, conto, description = "Esselunga")
        add(1, spesa, conto, description = "esselunga")
        add(1, spesa, conto, description = "Esselunga")
        add(1, spesa, conto) // senza descrizione: non conta
        add(1, stipendio, conto, MovementType.INCOME, description = "Esselunga buoni")

        assertEquals(
            listOf(DescriptionUse("Esselunga", spesa), DescriptionUse("esselunga", spesa), DescriptionUse("Esselunga", bar)),
            repository.descriptionUses(CategoryType.EXPENSE, excludeId = null),
        )
        assertEquals(
            listOf(DescriptionUse("Esselunga", spesa), DescriptionUse("esselunga", spesa)),
            repository.descriptionUses(CategoryType.EXPENSE, excludeId = barId),
        )
        assertEquals(
            listOf(DescriptionUse("Esselunga buoni", stipendio)),
            repository.descriptionUses(CategoryType.INCOME, excludeId = null),
        )
    }

    // RB-CAT-05: cancellando una categoria con transazioni, queste passano a un'altra e i saldi non cambiano.
    @Test
    fun deletingACategory_movesItsMovements() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val casa = category("Casa")
        val bollette = category("Bollette", parent = casa)
        repeat(3) { add(10_00, bollette, conto) }
        assertEquals(DeleteCategoryResult.NEEDS_TARGET, categories.delete(bollette))
        assertEquals(DeleteCategoryResult.DELETED, categories.delete(bollette, moveTo = casa))
        assertEquals(listOf("Casa", "Casa", "Casa"), list(conto).map { it.categoryName })
        assertEquals(70_00L, balance(conto))
    }

    // RB-WAL-06: un portafoglio con una transazione non si cancella più, ma si può archiviare.
    @Test
    fun walletWithMovements_cannotBeDeleted() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        assertFalse(wallets.archive(conto))
        add(1, spesa, conto, date = today.plusDays(5))
        assertFalse(wallets.delete(conto))
        assertTrue(wallets.archive(conto))
    }

    // --- Trasferimenti (tappa B5) ---

    private suspend fun transfer(
        amount: Long, from: Long, to: Long, description: String = "", date: LocalDate = today,
    ): Long {
        val saved = repository.save(
            null, MovementDraft(MovementType.TRANSFER, amount, description, null, from, to, date, ""), now = clock++,
        )
        assertEquals(SaveMovementResult.SAVED, saved.result)
        return saved.id!!
    }

    private fun transferDraft(amount: Long?, from: Long?, to: Long?) =
        MovementDraft(MovementType.TRANSFER, amount, "", null, from, to, today, "")

    // RB-TRF-02: Conto 1.000,00 e Contanti 50,00; 200,00 da Conto a Contanti → 800,00 e 250,00.
    // RB-TRF-03: contano entrambi nel totale → il totale non cambia.
    @Test
    fun transfer_movesTheAmountBetweenTheTwoBalances() = runTest {
        val conto = wallet("Conto", balance = 1_000_00)
        val contanti = wallet("Contanti", balance = 50_00)
        val before = total(allWallets())
        transfer(200_00, conto, contanti)
        assertEquals(800_00L, balance(conto))
        assertEquals(250_00L, balance(contanti))
        assertEquals(before, total(allWallets()))
    }

    // RB-TRF-03: 100,00 da Conto (conta) a Salvadanaio (non conta) → totale −100,00; al contrario, +50,00.
    @Test
    fun transfer_changesTheTotalOnlyWhenOneWalletDoesNotCount() = runTest {
        val conto = wallet("Conto", balance = 1_000_00)
        val salvadanaio = wallet("Salvadanaio", balance = 300_00, counts = false)
        assertEquals(1_000_00L, total(allWallets()))
        transfer(100_00, conto, salvadanaio)
        assertEquals(900_00L, total(allWallets()))
        transfer(50_00, salvadanaio, conto)
        assertEquals(950_00L, total(allWallets()))
        assertEquals(350_00L, balance(salvadanaio))
    }

    // RB-TRX-04 vale anche per i trasferimenti: uno futuro non tocca i saldi fino al suo giorno.
    @Test
    fun transfer_inTheFuture_doesNotCountYet() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val contanti = wallet("Contanti")
        transfer(40_00, conto, contanti, date = today.plusDays(2))
        assertEquals(100_00L, balance(conto))
        assertEquals(0L, balance(contanti))
        assertTrue(list(conto).single().future)
    }

    // RB-TRF-01: origine e destinazione obbligatorie, diverse e attive; importo come per le transazioni.
    @Test
    fun transfer_needsTwoDifferentActiveWallets() = runTest {
        val conto = wallet("Conto")
        val contanti = wallet("Contanti")
        val vecchio = wallet("Vecchio")
        add(1, category("Spesa"), vecchio)
        wallets.archive(vecchio)

        assertEquals(SaveMovementResult.AMOUNT_INVALID, repository.save(null, transferDraft(0, conto, contanti)).result)
        assertEquals(SaveMovementResult.AMOUNT_INVALID, repository.save(null, transferDraft(null, conto, contanti)).result)
        assertEquals(SaveMovementResult.WALLET_INVALID, repository.save(null, transferDraft(10, null, contanti)).result)
        assertEquals(SaveMovementResult.TO_WALLET_INVALID, repository.save(null, transferDraft(10, conto, null)).result)
        assertEquals(SaveMovementResult.TO_WALLET_INVALID, repository.save(null, transferDraft(10, conto, conto)).result)
        assertEquals(SaveMovementResult.WALLET_INVALID, repository.save(null, transferDraft(10, vecchio, conto)).result)
        assertEquals(SaveMovementResult.TO_WALLET_INVALID, repository.save(null, transferDraft(10, conto, vecchio)).result)
        assertEquals(SaveMovementResult.SAVED, repository.save(null, transferDraft(10, conto, contanti)).result)
    }

    // RB-TRF-05 e RB-TRF-06: una riga nella vista dell'origine ("A …", −) e una in quella della
    // destinazione ("Da …", +), nella posizione della sua data insieme alle transazioni.
    @Test
    fun transfer_appearsInBothWalletViews() = runTest {
        val conto = wallet("Conto BPM")
        val contanti = wallet("Contanti")
        val altro = wallet("Altro")
        val spesa = category("Spesa")
        add(5_00, spesa, conto, description = "ieri", date = today.minusDays(1))
        val id = transfer(200_00, conto, contanti, description = "Prelievo")
        add(3_00, spesa, contanti, description = "caffè")

        val fromSide = list(conto)
        assertEquals(listOf("Prelievo", "ieri"), fromSide.map { it.description })
        assertTrue(fromSide[0].isTransfer)
        assertEquals("Contanti", fromSide[0].otherWalletName)
        assertFalse(fromSide[0].incoming)
        assertFalse(fromSide[1].isTransfer)

        val toSide = list(contanti)
        assertEquals(listOf("caffè", "Prelievo"), toSide.map { it.description })
        assertEquals(id, toSide[1].id)
        assertEquals("Conto BPM", toSide[1].otherWalletName)
        assertTrue(toSide[1].incoming)
        assertEquals(200_00L, toSide[1].amount)

        assertTrue(list(altro).isEmpty())
    }

    // RB-TRF-09: un prelievo registrato come uscita di 200,00 dal Conto diventa un trasferimento
    // "Da Conto, A Contanti": il saldo del Conto resta uguale, quello dei Contanti sale di 200,00.
    @Test
    fun changingAnExpenseIntoATransfer_keepsTheOriginBalance() = runTest {
        val conto = wallet("Conto", balance = 1_000_00)
        val contanti = wallet("Contanti")
        val varie = category("Varie")
        val id = add(200_00, varie, conto, description = "Prelievo")
        assertEquals(800_00L, balance(conto))

        val saved = repository.save(
            id, MovementDraft(MovementType.TRANSFER, 200_00, "Prelievo", null, conto, contanti, today, ""),
        )
        assertEquals(SaveMovementResult.SAVED, saved.result)
        assertEquals(id, saved.id)
        assertEquals(800_00L, balance(conto))
        assertEquals(200_00L, balance(contanti))
        val stored = repository.get(id)!!
        assertEquals(MovementType.TRANSFER, stored.type)
        assertNull(stored.categoryId)
        assertEquals(contanti, stored.toWalletId)
        // La categoria non risulta più usata.
        assertTrue(repository.recentCategoryIds(CategoryType.EXPENSE).isEmpty())

        // E ritorno: da trasferimento a entrata sui Contanti (RB-TRF-09), come inserita così dall'inizio (RB-TRX-11).
        val stipendio = category("Stipendio", CategoryType.INCOME)
        repository.save(id, draft(200_00, stipendio, contanti, MovementType.INCOME))
        assertEquals(1_000_00L, balance(conto))
        assertEquals(200_00L, balance(contanti))
        assertNull(repository.get(id)!!.toWalletId)
        assertTrue(list(conto).isEmpty())
    }

    // RB-TRF-10: con origine o destinazione archiviata il trasferimento è di sola lettura, anche visto
    // dall'altro portafoglio; riattivando torna modificabile.
    @Test
    fun transferTouchingAnArchivedWallet_isReadOnly() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val vecchio = wallet("Vecchio")
        val terzo = wallet("Terzo")
        val id = transfer(30_00, conto, vecchio)
        assertTrue(wallets.archive(vecchio))

        assertTrue(repository.get(id)!!.readOnly)
        assertEquals(SaveMovementResult.READ_ONLY, repository.save(id, transferDraft(30_00, conto, terzo)).result)
        assertFalse(repository.delete(id))
        assertEquals(70_00L, balance(conto))

        wallets.reactivate(vecchio)
        assertFalse(repository.get(id)!!.readOnly)
        assertEquals(SaveMovementResult.SAVED, repository.save(id, transferDraft(30_00, conto, terzo)).result)
        assertEquals(0L, balance(vecchio))
        assertEquals(30_00L, balance(terzo))
        assertTrue(repository.delete(id))
        assertEquals(100_00L, balance(conto))
    }

    // RB-WAL-06: un portafoglio che è solo destinazione di un trasferimento ha movimenti: non si cancella.
    @Test
    fun walletThatOnlyReceivedATransfer_cannotBeDeleted() = runTest {
        val conto = wallet("Conto")
        val contanti = wallet("Contanti")
        val id = transfer(10_00, conto, contanti)
        assertFalse(wallets.delete(contanti))
        assertTrue(repository.delete(id))
        assertTrue(wallets.delete(contanti))
    }

    // RB-TRF-11: coppie descrizione · portafogli senza ripetizioni, dal più recente; solo trasferimenti;
    // esclusi quello in modifica e quelli che toccano un portafoglio archiviato.
    @Test
    fun transferUses_comeFromOtherTransfers_withoutArchivedWallets() = runTest {
        val conto = wallet("Conto")
        val contanti = wallet("Contanti")
        val vecchio = wallet("Vecchio")
        add(1, category("Varie"), conto, description = "Prelievo uscita")
        transfer(1, conto, contanti, description = "Prelievo")
        val paghetta = transfer(1, conto, vecchio, description = "Paghetta")
        transfer(1, contanti, conto, description = "Prelievo")
        transfer(1, conto, contanti, description = "Prelievo")
        transfer(1, conto, contanti)

        assertEquals(
            listOf(
                TransferUse("Prelievo", conto, contanti),
                TransferUse("Prelievo", contanti, conto),
                TransferUse("Paghetta", conto, vecchio),
            ),
            repository.transferUses(excludeId = null),
        )
        assertEquals(2, repository.transferUses(excludeId = paghetta).size)
        // I suggerimenti delle uscite non pescano dai trasferimenti.
        assertEquals(listOf("Prelievo uscita"), repository.descriptionUses(CategoryType.EXPENSE, null).map { it.description })

        wallets.archive(vecchio)
        assertEquals(
            listOf(TransferUse("Prelievo", conto, contanti), TransferUse("Prelievo", contanti, conto)),
            repository.transferUses(excludeId = null),
        )
    }
}
