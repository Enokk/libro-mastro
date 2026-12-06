package io.github.enokk.libromastro.movement

import android.content.Context
import androidx.room3.withWriteTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.enokk.libromastro.category.CategoryDraft
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementEntity
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import java.io.File
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * RQ-05: prepara una base dati con 10.000 movimenti, controlla che le letture usate dalle schermate
 * restino esatte e la copia in build/carico, da dove si carica su un telefono di prova per
 * verificare la fluidità dal vivo.
 */
@RunWith(AndroidJUnit4::class)
class LoadTest {

    private val today = LocalDate.of(2026, 12, 6)
    private val total = 10_000

    @Test
    fun tenThousandMovements() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LibroMastroDatabase.open(context)
        val wallets = WalletRepository(db)
        val categories = CategoryRepository(db)
        val repository = MovementRepository(db)
        val random = Random(42)

        val walletIds = listOf("Conto" to "account_balance", "Contanti" to "payments", "Carta" to "credit_card")
            .mapIndexed { index, (name, icon) ->
                wallets.save(null, WalletDraft(name, icon, index * 3, 1_000_00, true, ""))
                wallets.wallets(today).first().first { it.name == name }.id
            }

        suspend fun category(name: String, type: CategoryType, color: Int, parent: Long? = null): Long {
            val draft = CategoryDraft(name, type, parent, null, color)
            categories.save(null, draft)
            return categories.idOf(draft)!!
        }
        val expenseIds = mutableListOf<Long>()
        (1..10).forEach { main ->
            val mainId = category("Uscita $main", CategoryType.EXPENSE, main)
            expenseIds += mainId
            (1..3).forEach { sub -> expenseIds += category("Sotto $main.$sub", CategoryType.EXPENSE, main, mainId) }
        }
        val incomeIds = (1..4).map { category("Entrata $it", CategoryType.INCOME, it) }

        var sum = 0L
        db.withWriteTransaction {
            repeat(total) { index ->
                val income = index % 12 == 0
                val amount = random.nextLong(1, 200_00)
                // Sette movimenti su dieci stanno sul primo portafoglio.
                val wallet = if (random.nextInt(10) < 7) walletIds[0] else walletIds[1 + random.nextInt(2)]
                // Un movimento su quindici è un trasferimento verso un altro portafoglio.
                val transferTo = if (index % 15 == 7) walletIds.filter { it != wallet }.random(random) else null
                // Uno su venti un rimborso, con la competenza fino a due mesi prima della data.
                val refund = transferTo == null && !income && index % 20 == 3
                val day = today.minusDays(random.nextLong(0, 1_100))
                when {
                    transferTo != null -> {
                        if (wallet == walletIds[0]) sum -= amount
                        if (transferTo == walletIds[0]) sum += amount
                    }
                    wallet == walletIds[0] -> sum += if (income || refund) amount else -amount
                }
                db.movementDao().insert(
                    MovementEntity(
                        type = when {
                            transferTo != null -> MovementType.TRANSFER
                            income -> MovementType.INCOME
                            refund -> MovementType.REFUND
                            else -> MovementType.EXPENSE
                        },
                        amount = amount,
                        description = when {
                            index % 9 == 0 -> ""
                            transferTo != null -> "Giroconto ${random.nextInt(40)} di prova"
                            else -> "Negozio ${random.nextInt(400)} di prova"
                        },
                        note = "",
                        date = day.toEpochDay(),
                        accrualDate = if (refund) day.minusDays(random.nextLong(0, 60)).toEpochDay() else null,
                        walletId = wallet,
                        toWalletId = transferTo,
                        categoryId = when {
                            transferTo != null -> null
                            income -> incomeIds.random(random)
                            else -> expenseIds.random(random)
                        },
                        createdAt = index.toLong(),
                    ),
                )
            }
        }

        // Le letture delle schermate, su 10.000 movimenti.
        val started = System.nanoTime()
        val balance = wallets.wallets(today).first().first { it.id == walletIds[0] }.balance
        val view = MovementView.OfWallet(walletIds[0])
        val months = repository.monthSummaries(view, today, 1).first()
        val totalMonths = repository.monthSummaries(MovementView.Total, today, 1).first()
        // All'apertura è aperto il solo mese corrente; poi si provano tre mesi aperti insieme nella vista Totale.
        val firstPage = repository.monthMovements(view, today, 1, setOf(monthStart(today, 1))).first()
        val threeMonths = (0L..2L).map { monthStart(today, 1).minusMonths(it) }.toSet()
        val totalRows = repository.monthMovements(MovementView.Total, today, 1, threeMonths).first()
        // RB-TRX-06: cambiando il giorno d'inizio tutto si ricalcola dalla lettura.
        val shifted = repository.monthSummaries(MovementView.Total, today, 27).first()
        val recent = repository.recentCategoryIds(CategoryType.EXPENSE)
        val uses = repository.descriptionUses(CategoryType.EXPENSE, null)
        val found = suggestions("negozio 12", uses, categories.categories().first(), null)
        val refundFound = suggestions("negozio 12", repository.refundDescriptionUses(null), categories.categories().first(), null)
        val transferFound = transferSuggestions("giroconto", repository.transferUses(null), mapOf(walletIds[0] to "Conto", walletIds[1] to "Contanti", walletIds[2] to "Carta"), walletIds[0], null)
        val millis = (System.nanoTime() - started) / 1_000_000

        assertEquals(1_000_00L + sum, balance)
        assertTrue(firstPage.isNotEmpty())
        assertTrue(months.size >= 36)
        assertTrue(totalMonths.size >= 36)
        assertTrue(shifted.size >= 36)
        assertTrue(totalRows.size > firstPage.size)
        // RB-TRF-04: saldo di fine mese = saldo di inizio + netto, salvo i rimborsi di competenza diversa:
        // sommando tutti i mesi, i netti danno comunque la variazione totale del saldo.
        assertEquals(sum, months.sumOf { it.net })
        assertTrue(firstPage.filterNot { it.isRefund }.zipWithNext().all { (a, b) -> !a.date.isBefore(b.date) })
        assertEquals(5, recent.size)
        assertEquals(5, found.size)
        assertEquals(5, transferFound.size)
        assertEquals(5, refundFound.size)
        val deeper = repository.allMovements(view, today)
        println("RQ-05: mesi ${months.size}, righe del mese corrente ${firstPage.size}, righe di tre mesi nel Totale ${totalRows.size}, rimborsi ${deeper.count { it.isRefund }}")
        assertTrue(deeper.any { it.isRefund })
        assertTrue(firstPage.any { it.isTransfer })
        println("RQ-05: saldo, mesi con i netti, righe dei mesi aperti, usate di recente e suggerimenti su $total movimenti in $millis ms")
        assertTrue("Letture troppo lente: $millis ms", millis < 2_000)

        db.close()
        val source = context.getDatabasePath("libro-mastro.db")
        val target = File("build/carico").apply { mkdirs() }
        source.parentFile!!.listFiles { file -> file.name.startsWith("libro-mastro.db") }!!.forEach { file ->
            file.copyTo(File(target, file.name), overwrite = true)
        }
    }
}
