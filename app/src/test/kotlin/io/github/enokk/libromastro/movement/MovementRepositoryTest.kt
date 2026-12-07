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

    private suspend fun list(walletId: Long): List<MovementItem> = listOn(walletId, today)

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
        // Le iniziali nel cerchio sono quelle della sola sottocategoria, come nell'elenco delle categorie (RB-WAL-03, RB-CAT-07).
        assertEquals("Bollette", list(conto).last().categoryOwnName)

        repository.save(first, draft(9, casa, conto, description = "primo modificato"), now = clock++)
        assertEquals(listOf("futuro", "secondo", "primo modificato", "ieri"), list(conto).map { it.description })
    }

    // RQ-05: si leggono solo le righe dei mesi richiesti (quelli aperti).
    @Test
    fun list_readsOnlyTheRequestedMonths() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        repeat(3) { add(1, spesa, conto, description = "nov$it") }
        repeat(2) { add(1, spesa, conto, description = "ott$it", date = LocalDate.of(2026, 10, 10)) }
        add(1, spesa, conto, description = "set", date = LocalDate.of(2026, 9, 10))
        val view = MovementView.OfWallet(conto)
        val november = LocalDate.of(2026, 11, 1)
        val october = LocalDate.of(2026, 10, 1)
        assertEquals(
            listOf("nov2", "nov1", "nov0"),
            repository.monthMovements(view, today, 1, setOf(november)).first().map { it.description },
        )
        assertEquals(
            listOf("nov2", "nov1", "nov0", "ott1", "ott0"),
            repository.monthMovements(view, today, 1, setOf(november, october)).first().map { it.description },
        )
        assertTrue(repository.monthMovements(view, today, 1, emptySet()).first().isEmpty())
        assertEquals(6, list(conto).size)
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

    // --- Rimborsi (tappa B6) ---

    private fun refundDraft(
        amount: Long?, categoryId: Long?, walletId: Long?, date: LocalDate = today, accrual: LocalDate? = null,
        description: String = "",
    ) = MovementDraft(MovementType.REFUND, amount, description, categoryId, walletId, null, date, "", accrual)

    private suspend fun refund(
        amount: Long, categoryId: Long, walletId: Long, date: LocalDate = today, accrual: LocalDate? = null,
        description: String = "",
    ): Long {
        val saved = repository.save(null, refundDraft(amount, categoryId, walletId, date, accrual, description), now = clock++)
        assertEquals(SaveMovementResult.SAVED, saved.result)
        return saved.id!!
    }

    private suspend fun listOn(walletId: Long, day: LocalDate): List<MovementItem> =
        repository.allMovements(MovementView.OfWallet(walletId), day)

    private suspend fun balanceOn(walletId: Long, day: LocalDate): Long =
        wallets.wallets(day).first().first { it.id == walletId }.balance

    // RB-RMB-01, D-RMB-03: il rimborso fa salire saldo e totale come un'entrata, pur con una categoria di uscita.
    @Test
    fun refund_raisesBalanceAndTotal() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val abbigliamento = category("Abbigliamento")
        add(70_00, abbigliamento, conto)
        refund(70_00, abbigliamento, conto)
        assertEquals(100_00L, balance(conto))
        assertEquals(100_00L, total(allWallets()))
        val row = list(conto).first()
        assertTrue(row.isRefund)
        assertTrue(row.incoming)
        assertEquals("Abbigliamento", row.categoryName)
    }

    // RB-RMB-01: conta la Data, non la Competenza. Rimborso di 80,00 con Data 15/3 e Competenza 10/10:
    // fino al 14/3 nessun saldo cambia, dal 15/3 il saldo sale di 80,00.
    @Test
    fun refund_entersTheBalanceOnItsDate_whateverTheAccrual() = runTest {
        val conto = wallet("Conto", balance = 500_00)
        val salute = category("Salute")
        val arrival = LocalDate.of(2027, 3, 15)
        refund(80_00, salute, conto, date = arrival, accrual = LocalDate.of(2026, 10, 10))
        assertEquals(500_00L, balance(conto))
        assertTrue(list(conto).single().future)
        assertEquals(500_00L, balanceOn(conto, arrival.minusDays(1)))
        assertEquals(580_00L, balanceOn(conto, arrival))
        assertFalse(listOn(conto, arrival).single().future)

        // Una competenza futura non rende futuro un rimborso già arrivato.
        val altro = wallet("Altro")
        refund(10_00, salute, altro, date = today, accrual = today.plusDays(30))
        assertEquals(10_00L, balance(altro))
        assertFalse(list(altro).single().future)
    }

    // RB-RMB-02: categoria obbligatoria e di uscita; importo e portafoglio come le altre transazioni (RB-RMB-07).
    @Test
    fun refund_needsAnExpenseCategory() = runTest {
        val conto = wallet("Conto")
        val vecchio = wallet("Vecchio")
        val spesa = category("Spesa")
        val sotto = category("Verdura", parent = spesa)
        val stipendio = category("Stipendio", CategoryType.INCOME)
        add(1, spesa, vecchio)
        wallets.archive(vecchio)

        assertEquals(SaveMovementResult.CATEGORY_INVALID, repository.save(null, refundDraft(10, null, conto)).result)
        assertEquals(SaveMovementResult.CATEGORY_INVALID, repository.save(null, refundDraft(10, stipendio, conto)).result)
        assertEquals(SaveMovementResult.AMOUNT_INVALID, repository.save(null, refundDraft(0, spesa, conto)).result)
        assertEquals(SaveMovementResult.WALLET_INVALID, repository.save(null, refundDraft(10, spesa, null)).result)
        assertEquals(SaveMovementResult.WALLET_INVALID, repository.save(null, refundDraft(10, spesa, vecchio)).result)
        assertEquals(SaveMovementResult.SAVED, repository.save(null, refundDraft(10, spesa, conto)).result)
        assertEquals(SaveMovementResult.SAVED, repository.save(null, refundDraft(10, sotto, conto)).result)
    }

    // RB-RMB-03: la competenza è obbligatoria (se non indicata vale la data), accetta ogni giorno,
    // e solo i rimborsi ce l'hanno.
    @Test
    fun accrual_belongsOnlyToRefunds() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val same = refund(10_00, spesa, conto)
        assertEquals(today, repository.get(same)!!.accrualDate)
        val before = refund(10_00, spesa, conto, accrual = LocalDate.of(2026, 10, 20))
        assertEquals(LocalDate.of(2026, 10, 20), repository.get(before)!!.accrualDate)
        val after = refund(10_00, spesa, conto, accrual = today.plusDays(40))
        assertEquals(today.plusDays(40), repository.get(after)!!.accrualDate)

        val expense = add(5_00, spesa, conto)
        assertNull(repository.get(expense)!!.accrualDate)
        // RB-RMB-04: lasciando Rimborso la competenza si perde.
        repository.save(before, draft(10_00, spesa, conto))
        assertNull(repository.get(before)!!.accrualDate)
    }

    // RB-RMB-05: spesa di 120,00 del 15/11 e rimborso di 50,00 con Competenza 15/11 ricevuto il 20/12
    // → la riga del rimborso sta subito sopra quella della spesa. Finché è futuro sta alla sua Data.
    @Test
    fun refund_isListedAtItsAccrual_onceArrived() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val nov15 = LocalDate.of(2026, 11, 15)
        val dec20 = LocalDate.of(2026, 12, 20)
        add(9_00, spesa, conto, description = "dopo", date = LocalDate.of(2026, 11, 20))
        add(120_00, spesa, conto, description = "spesa", date = nov15)
        add(7_00, spesa, conto, description = "prima", date = LocalDate.of(2026, 11, 10))
        refund(50_00, spesa, conto, date = dec20, accrual = nov15, description = "rimborso")

        // Il 26/11 il rimborso è futuro: sta in cima, alla sua Data.
        assertEquals(listOf("rimborso", "dopo", "spesa", "prima"), list(conto).map { it.description })
        assertTrue(list(conto).first().future)
        assertEquals(-136_00L, balance(conto))

        // Dal 20/12 passa alla posizione della Competenza, sopra la spesa dello stesso giorno (inserito dopo).
        val arrived = listOn(conto, dec20)
        assertEquals(listOf("dopo", "rimborso", "spesa", "prima"), arrived.map { it.description })
        assertFalse(arrived[1].future)
        // La riga riporta sempre il giorno in cui i soldi sono arrivati.
        assertEquals(dec20, arrived[1].date)
        assertEquals(-86_00L, balanceOn(conto, dec20))
    }

    // RB-RMB-03: cambiare la Competenza di un rimborso arrivato sposta la riga; saldo e totale non cambiano.
    @Test
    fun changingTheAccrual_movesTheRow_notTheBalance() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        add(1_00, spesa, conto, description = "novembre", date = LocalDate.of(2026, 11, 20))
        add(1_00, spesa, conto, description = "ottobre", date = LocalDate.of(2026, 10, 20))
        val id = refund(70_00, spesa, conto, description = "giacca")
        assertEquals(listOf("giacca", "novembre", "ottobre"), list(conto).map { it.description })
        val before = balance(conto)

        repository.save(id, refundDraft(70_00, spesa, conto, accrual = LocalDate.of(2026, 11, 1), description = "giacca"))
        assertEquals(listOf("novembre", "giacca", "ottobre"), list(conto).map { it.description })
        assertEquals(before, balance(conto))
    }

    // RB-RMB-04: un'uscita salvata di 20,00 in "Spesa" diventa Rimborso → la categoria resta "Spesa"
    // e il saldo sale di 40,00. Un'entrata di 35,00 diventa Rimborso → il saldo non cambia.
    @Test
    fun changingTypeToRefund_followsTheExamples() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val spesa = category("Spesa")
        val ristorante = category("Ristorante")
        val varie = category("Varie", CategoryType.INCOME)

        val expense = add(20_00, spesa, conto)
        assertEquals(80_00L, balance(conto))
        assertEquals(SaveMovementResult.SAVED, repository.save(expense, refundDraft(20_00, spesa, conto)).result)
        assertEquals(120_00L, balance(conto))
        assertEquals(spesa, repository.get(expense)!!.categoryId)
        assertEquals(MovementType.REFUND, repository.get(expense)!!.type)

        val income = add(35_00, varie, conto, MovementType.INCOME, date = today.minusDays(3))
        assertEquals(155_00L, balance(conto))
        // La categoria di entrata non vale per un rimborso: va scelta di nuovo.
        assertEquals(
            SaveMovementResult.CATEGORY_INVALID,
            repository.save(income, refundDraft(35_00, varie, conto, date = today.minusDays(3))).result,
        )
        repository.save(income, refundDraft(35_00, ristorante, conto, date = today.minusDays(3)))
        assertEquals(155_00L, balance(conto))
        assertEquals(today.minusDays(3), repository.get(income)!!.accrualDate)

        // Da Rimborso a Trasferimento: il portafoglio diventa la destinazione.
        val contanti = wallet("Contanti")
        repository.save(income, MovementDraft(MovementType.TRANSFER, 35_00, "", null, contanti, conto, today, ""))
        assertEquals(155_00L, balance(conto))
        assertEquals(-35_00L, balance(contanti))
        assertNull(repository.get(income)!!.accrualDate)
        assertNull(repository.get(income)!!.categoryId)
    }

    // RB-RMB-06: un rimborso pesca dalle uscite e dagli altri rimborsi, senza ripetizioni tra i due;
    // uscite ed entrate non pescano mai dai rimborsi (RB-TRX-09).
    @Test
    fun refundSuggestions_comeFromExpensesAndRefunds() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val salute = category("Salute")
        val stipendio = category("Stipendio", CategoryType.INCOME)
        add(1, spesa, conto, description = "Esselunga")
        add(1, stipendio, conto, MovementType.INCOME, description = "Essebi")
        val reso = refund(1, spesa, conto, description = "Reso Esselunga")
        refund(1, spesa, conto, description = "Esselunga")
        refund(1, salute, conto, description = "Assicurazione")

        assertEquals(
            listOf(
                DescriptionUse("Assicurazione", salute),
                DescriptionUse("Esselunga", spesa),
                DescriptionUse("Reso Esselunga", spesa),
            ),
            repository.refundDescriptionUses(excludeId = null),
        )
        assertEquals(2, repository.refundDescriptionUses(excludeId = reso).size)
        assertEquals(listOf(DescriptionUse("Esselunga", spesa)), repository.descriptionUses(CategoryType.EXPENSE, null))
        assertEquals(listOf(DescriptionUse("Essebi", stipendio)), repository.descriptionUses(CategoryType.INCOME, null))
    }

    // RB-RMB-07: "Bollette" ha 12 uscite e 1 rimborso → le transazioni sono 13 e si spostano tutte;
    // la categoria è "usata" anche con il solo rimborso; l'elenco "usate di recente" non lo conta (RB-CAT-08).
    @Test
    fun refund_countsAsAMovementOfItsCategory() = runTest {
        val conto = wallet("Conto", balance = 100_00)
        val casa = category("Casa")
        val bollette = category("Bollette")
        val soloRimborso = category("Solo rimborso")
        repeat(12) { add(1_00, bollette, conto) }
        refund(5_00, bollette, conto)
        refund(1_00, soloRimborso, conto)

        val all = categories.categories().first()
        assertEquals(13, all.first { it.id == bollette }.movementCount)
        assertTrue(all.first { it.id == soloRimborso }.typeLocked)
        assertEquals(listOf(bollette), repository.recentCategoryIds(CategoryType.EXPENSE))

        val before = balance(conto)
        assertEquals(DeleteCategoryResult.NEEDS_TARGET, categories.delete(bollette))
        assertEquals(DeleteCategoryResult.DELETED, categories.delete(bollette, moveTo = casa))
        assertEquals(13, categories.categories().first().first { it.id == casa }.movementCount)
        assertEquals(before, balance(conto))
        assertEquals(1, list(conto).count { it.isRefund && it.categoryName == "Casa" })
    }

    // RB-RMB-07, RB-WAL-05, RB-WAL-06: un portafoglio con un rimborso si archivia e non si cancella;
    // da archiviato il rimborso è in sola lettura.
    @Test
    fun refund_followsTheWalletRules() = runTest {
        val conto = wallet("Conto")
        val spesa = category("Spesa")
        val id = refund(10_00, spesa, conto)
        assertFalse(wallets.delete(conto))
        assertTrue(wallets.archive(conto))
        assertTrue(repository.get(id)!!.readOnly)
        assertEquals(SaveMovementResult.READ_ONLY, repository.save(id, refundDraft(20_00, spesa, conto)).result)
        assertFalse(repository.delete(id))
        wallets.reactivate(conto)
        assertTrue(repository.delete(id))
        assertTrue(wallets.delete(conto))
    }
}
