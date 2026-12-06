package io.github.enokk.libromastro.wallet

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementEntity
import io.github.enokk.libromastro.data.db.MovementType
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Le regole RB-WAL e RB-GEN-03 provate sulla base dati vera (in memoria). */
@RunWith(AndroidJUnit4::class)
class WalletRepositoryTest {

    private val today = LocalDate.of(2026, 11, 26)
    private lateinit var db: LibroMastroDatabase
    private lateinit var repository: WalletRepository

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        repository = WalletRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun draft(name: String, balance: Long = 0, counts: Boolean = true, colorId: Int = 0) =
        WalletDraft(name = name, icon = null, colorId = colorId, initialBalance = balance, countsInTotal = counts, note = "")

    private suspend fun create(name: String, balance: Long = 0, counts: Boolean = true): Long {
        assertEquals(SaveWalletResult.SAVED, repository.save(null, draft(name, balance, counts)))
        return wallets().first { it.name == cleanName(name) }.id
    }

    private suspend fun wallets(): List<Wallet> = repository.wallets(today).first()

    private suspend fun wallet(id: Long): Wallet = wallets().first { it.id == id }

    private suspend fun movement(
        type: MovementType, amount: Long, walletId: Long, toWalletId: Long? = null, date: LocalDate = today,
    ) = db.movementDao().insert(
        MovementEntity(
            type = type, amount = amount, description = "", note = "", date = date.toEpochDay(),
            accrualDate = if (type == MovementType.REFUND) date.toEpochDay() else null,
            walletId = walletId, toWalletId = toWalletId, categoryId = null, createdAt = 0,
        ),
    )

    // RB-WAL-01
    @Test
    fun name_mustNotBeEmpty() = runTest {
        assertEquals(SaveWalletResult.NAME_EMPTY, repository.save(null, draft("   ")))
        assertTrue(wallets().isEmpty())
    }

    // RB-WAL-01: esiste "Conto BPM"; " conto bpm " viene rifiutato. Vale anche contro un archiviato.
    @Test
    fun name_mustBeUnique_ignoringCaseAndSpaces() = runTest {
        val id = create("Conto BPM")
        assertEquals(SaveWalletResult.NAME_DUPLICATE, repository.save(null, draft(" conto bpm ")))
        movement(MovementType.INCOME, 100, id)
        assertTrue(repository.archive(id))
        assertEquals(SaveWalletResult.NAME_DUPLICATE, repository.save(null, draft("CONTO BPM")))
    }

    @Test
    fun name_isSavedTrimmed_andAWalletCanKeepItsOwnName() = runTest {
        val id = create("  Contanti ")
        assertEquals("Contanti", wallet(id).name)
        assertEquals(SaveWalletResult.SAVED, repository.save(id, draft("contanti", balance = 500)))
        assertEquals("contanti", wallet(id).name)
        assertEquals(500L, wallet(id).balance)
    }

    // RB-GEN-03: saldo iniziale 100,00; entrata 50,00; uscita 30,00; trasferimento ricevuto 20,00 → 140,00.
    @Test
    fun balance_exampleFromTheDocument() = runTest {
        val conto = create("Conto", 10_000)
        val altro = create("Altro", 0)
        movement(MovementType.INCOME, 5_000, conto)
        movement(MovementType.EXPENSE, 3_000, conto)
        movement(MovementType.TRANSFER, 2_000, walletId = altro, toWalletId = conto)
        assertEquals(14_000L, wallet(conto).balance)
        assertEquals(-2_000L, wallet(altro).balance)
    }

    // RB-GEN-03: il rimborso fa salire il saldo come un'entrata.
    @Test
    fun balance_refundCountsAsPlus() = runTest {
        val conto = create("Conto", 1_000)
        movement(MovementType.REFUND, 700, conto)
        assertEquals(1_700L, wallet(conto).balance)
    }

    // RB-GEN-03: oggi 26/11, saldo 500,00; uscita di 80,00 con data 30/11 → 500,00 fino al 29/11, 420,00 dal 30/11.
    @Test
    fun balance_futureMovementsCountFromTheirDay() = runTest {
        create("Conto", 50_000)
        val id = wallets().single().id
        movement(MovementType.EXPENSE, 8_000, id, date = LocalDate.of(2026, 11, 30))
        val on = { day: Int -> LocalDate.of(2026, 11, day) }
        assertEquals(50_000L, repository.wallets(on(26)).first().single().balance)
        assertEquals(50_000L, repository.wallets(on(29)).first().single().balance)
        assertEquals(42_000L, repository.wallets(on(30)).first().single().balance)
    }

    // RB-WAL-07: saldo iniziale −150,00 e un'entrata di 200,00 → saldo 50,00.
    @Test
    fun initialBalance_canBeNegative_andCanBeCorrected() = runTest {
        val id = create("Conto", -15_000)
        movement(MovementType.INCOME, 20_000, id)
        assertEquals(5_000L, wallet(id).balance)
        repository.save(id, draft("Conto", balance = 0))
        assertEquals(20_000L, wallet(id).balance)
    }

    // RB-WAL-04: un portafoglio nuovo va in fondo agli attivi; il trascinamento salva il nuovo ordine.
    @Test
    fun order_newGoesLast_andReorderIsSaved() = runTest {
        val a = create("A")
        val b = create("B")
        val c = create("C")
        assertEquals(listOf("A", "B", "C"), activeWallets(wallets()).map { it.name })
        repository.reorder(listOf(c, a, b))
        assertEquals(listOf("C", "A", "B"), activeWallets(wallets()).map { it.name })
        create("D")
        assertEquals(listOf("C", "A", "B", "D"), activeWallets(wallets()).map { it.name })
    }

    // RB-WAL-06: appena creato, anche con un saldo iniziale → solo "Cancella"; con 1 solo trasferimento ricevuto → solo "Archivia".
    @Test
    fun deleteOrArchive_neverBoth() = runTest {
        val empty = create("Vuoto", 5_000)
        val origin = create("Origine")
        val destination = create("Destinazione")
        movement(MovementType.TRANSFER, 100, walletId = origin, toWalletId = destination)

        assertFalse(wallet(empty).hasMovements)
        assertFalse("senza movimenti non si archivia", repository.archive(empty))
        assertTrue(repository.delete(empty))
        assertTrue(wallets().none { it.id == empty })

        assertTrue(wallet(destination).hasMovements)
        assertFalse("con un movimento non si cancella", repository.delete(destination))
        assertTrue(repository.archive(destination))
        assertTrue(wallet(destination).archived)
    }

    // RB-WAL-06: basta un movimento futuro perché il portafoglio non sia più cancellabile.
    @Test
    fun delete_isBlockedByAFutureMovement() = runTest {
        val id = create("Conto")
        movement(MovementType.EXPENSE, 100, id, date = today.plusDays(10))
        assertFalse(repository.delete(id))
    }

    // RB-WAL-05: "Vecchio conto" ha saldo 20,00 e conta nel totale. Lo archivio → il totale non cambia.
    // Poi spengo "Conta nel totale" → il totale scende di 20,00 (RB-WAL-08: si può cambiare anche da archiviato).
    @Test
    fun archive_doesNotRemoveFromTotal_countsInTotalDoes() = runTest {
        create("Conto", 10_000)
        val old = create("Vecchio conto", 0)
        movement(MovementType.INCOME, 2_000, old)
        assertEquals(12_000L, total(wallets()))

        assertTrue(repository.archive(old))
        assertEquals(12_000L, total(wallets()))

        repository.save(old, draft("Vecchio conto", counts = false))
        assertEquals(10_000L, total(wallets()))
        assertEquals(2_000L, wallet(old).balance)
    }

    // RB-WAL-05 / RB-WAL-04: riattivo "Vecchio conto" → compare di nuovo, per ultimo.
    @Test
    fun reactivate_putsWalletLastAmongActive() = runTest {
        val old = create("Vecchio conto")
        create("B")
        create("C")
        movement(MovementType.INCOME, 100, old)
        repository.archive(old)
        assertEquals(listOf("B", "C"), activeWallets(wallets()).map { it.name })
        assertEquals(listOf("Vecchio conto"), archivedWallets(wallets()).map { it.name })

        assertTrue(repository.reactivate(old))
        assertEquals(listOf("B", "C", "Vecchio conto"), activeWallets(wallets()).map { it.name })
    }

    // RF-WAL-02: il saldo iniziale di un portafoglio archiviato non si modifica; il resto sì.
    @Test
    fun archivedWallet_keepsItsInitialBalance() = runTest {
        val id = create("Conto", 1_000)
        movement(MovementType.INCOME, 100, id)
        repository.archive(id)
        assertEquals(SaveWalletResult.SAVED, repository.save(id, draft("Conto rinominato", balance = 9_999)))
        assertEquals("Conto rinominato", wallet(id).name)
        assertEquals(1_000L, wallet(id).initialBalance)
    }

    // RB-WAL-09: il colore proposto è il primo non usato da un altro portafoglio, attivo o archiviato.
    @Test
    fun proposedColor_skipsColorsAlreadyUsed() = runTest {
        assertEquals(0, repository.proposedColor())
        repository.save(null, draft("A", colorId = 0))
        repository.save(null, draft("B", colorId = 1))
        assertEquals(2, repository.proposedColor())
    }
}
