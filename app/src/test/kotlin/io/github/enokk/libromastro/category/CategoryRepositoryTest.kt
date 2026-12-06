package io.github.enokk.libromastro.category

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.CategoryType.EXPENSE
import io.github.enokk.libromastro.data.db.CategoryType.INCOME
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementEntity
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.wallet.SaveWalletResult
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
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

/** Le regole RB-CAT provate sulla base dati vera (in memoria), con gli esempi del documento. */
@RunWith(AndroidJUnit4::class)
class CategoryRepositoryTest {

    private val today = LocalDate.of(2026, 11, 26)
    private lateinit var db: LibroMastroDatabase
    private lateinit var repository: CategoryRepository
    private lateinit var wallets: WalletRepository

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        repository = CategoryRepository(db)
        wallets = WalletRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun draft(name: String, type: CategoryType = EXPENSE, parentId: Long? = null, colorId: Int = 0) =
        CategoryDraft(name = name, type = type, parentId = parentId, icon = null, colorId = colorId)

    private suspend fun all(): List<Category> = repository.categories().first()

    private suspend fun category(id: Long): Category = all().first { it.id == id }

    private suspend fun create(name: String, type: CategoryType = EXPENSE, parentId: Long? = null, colorId: Int = 0): Long {
        assertEquals(SaveCategoryResult.SAVED, repository.save(null, draft(name, type, parentId, colorId)))
        return all().first { it.name == name && it.type == type && it.parentId == parentId }.id
    }

    private suspend fun wallet(name: String = "Conto", balance: Long = 0): Long {
        assertEquals(SaveWalletResult.SAVED, wallets.save(null, WalletDraft(name, null, 0, balance, true, "")))
        return wallets.wallets(today).first().first { it.name == name }.id
    }

    private suspend fun movement(categoryId: Long, walletId: Long, amount: Long = 100, type: MovementType = MovementType.EXPENSE) =
        db.movementDao().insert(
            MovementEntity(
                type = type, amount = amount, description = "", note = "", date = today.toEpochDay(),
                accrualDate = null, walletId = walletId, toWalletId = null, categoryId = categoryId, createdAt = 0,
            ),
        )

    // RB-CAT-01
    @Test
    fun name_mustNotBeEmpty_andIsSavedTrimmed() = runTest {
        assertEquals(SaveCategoryResult.NAME_EMPTY, repository.save(null, draft("   ")))
        val id = create("Casa").also { repository.save(it, draft("  Casa nuova ")) }
        assertEquals("Casa nuova", category(id).name)
    }

    // RB-CAT-01: due "Casa" tra le uscite no; "Regali" può esistere sia tra le uscite sia tra le entrate.
    @Test
    fun name_isUniqueAmongMainCategoriesOfTheSameType() = runTest {
        create("Casa")
        assertEquals(SaveCategoryResult.NAME_DUPLICATE, repository.save(null, draft(" casa ")))
        create("Regali", EXPENSE)
        create("Regali", INCOME)
    }

    // RB-CAT-01: "Altro" può esistere sia sotto "Casa" sia sotto "Auto", ma non due volte sotto "Casa".
    @Test
    fun name_isUniqueAmongSubcategoriesOfTheSameParent() = runTest {
        val casa = create("Casa")
        val auto = create("Auto")
        create("Altro", parentId = casa)
        create("Altro", parentId = auto)
        assertEquals(SaveCategoryResult.NAME_DUPLICATE, repository.save(null, draft("ALTRO", parentId = casa)))
        // Una sottocategoria può chiamarsi come una principale: sono gruppi diversi.
        create("Auto", parentId = casa)
    }

    @Test
    fun name_canBeKeptWhenEditing() = runTest {
        val id = create("Casa")
        assertEquals(SaveCategoryResult.SAVED, repository.save(id, draft("CASA", colorId = 3)))
        assertEquals(3, category(id).colorId)
    }

    // RB-CAT-02: "Casa" ha "Bollette" → "Casa" non può essere messa sotto "Spese fisse".
    @Test
    fun hierarchy_categoryWithChildrenCannotBecomeASubcategory() = runTest {
        val casa = create("Casa")
        create("Bollette", parentId = casa)
        val fisse = create("Spese fisse")
        assertEquals(SaveCategoryResult.PARENT_INVALID, repository.save(casa, draft("Casa", parentId = fisse)))
        assertNull(category(casa).parentId)
    }

    // RB-CAT-02: massimo due livelli, madre e figlia dello stesso tipo, mai madre di sé stessa.
    @Test
    fun hierarchy_parentMustBeAMainCategoryOfTheSameType() = runTest {
        val casa = create("Casa")
        val bollette = create("Bollette", parentId = casa)
        val stipendio = create("Stipendio", INCOME)
        assertEquals(SaveCategoryResult.PARENT_INVALID, repository.save(null, draft("Luce", parentId = bollette)))
        assertEquals(SaveCategoryResult.PARENT_INVALID, repository.save(null, draft("Luce", parentId = stipendio)))
        assertEquals(SaveCategoryResult.PARENT_INVALID, repository.save(casa, draft("Casa", parentId = casa)))
        assertEquals(SaveCategoryResult.PARENT_INVALID, repository.save(null, draft("Luce", parentId = 999)))
    }

    // RB-CAT-03: "Rimborsi" (uscita) con 3 transazioni → il tipo non è modificabile.
    @Test
    fun type_cannotChangeWhenTheCategoryHasMovements() = runTest {
        val conto = wallet()
        val rimborsi = create("Rimborsi")
        repeat(3) { movement(rimborsi, conto) }
        assertTrue(category(rimborsi).typeLocked)
        assertEquals(SaveCategoryResult.TYPE_LOCKED, repository.save(rimborsi, draft("Rimborsi", INCOME)))
        assertEquals(EXPENSE, category(rimborsi).type)
    }

    // RB-CAT-03: nemmeno se ha sottocategorie; una categoria non usata può cambiare tipo.
    @Test
    fun type_cannotChangeWhenTheCategoryHasChildren_butCanWhenUnused() = runTest {
        val casa = create("Casa")
        val bollette = create("Bollette", parentId = casa)
        assertEquals(SaveCategoryResult.TYPE_LOCKED, repository.save(casa, draft("Casa", INCOME)))

        // Per una sottocategoria, cambiare tipo significa anche lasciare la madre.
        assertEquals(SaveCategoryResult.PARENT_INVALID, repository.save(bollette, draft("Bollette", INCOME, parentId = casa)))
        assertEquals(SaveCategoryResult.SAVED, repository.save(bollette, draft("Bollette", INCOME)))
        assertEquals(INCOME, category(bollette).type)
        assertNull(category(bollette).parentId)
    }

    // RB-CAT-04: una categoria senza sottocategorie cambia madre o diventa principale; le transazioni la seguono.
    @Test
    fun parent_canChange_andMovementsFollow() = runTest {
        val conto = wallet()
        val casa = create("Casa")
        val auto = create("Auto")
        val altro = create("Altro", parentId = casa)
        movement(altro, conto)

        assertEquals(SaveCategoryResult.SAVED, repository.save(altro, draft("Altro", parentId = auto)))
        assertEquals(auto, category(altro).parentId)
        assertEquals(1, category(altro).movementCount)

        assertEquals(SaveCategoryResult.SAVED, repository.save(altro, draft("Altro")))
        assertNull(category(altro).parentId)
        assertEquals(1, category(altro).movementCount)
    }

    // RB-CAT-04: il nome deve restare unico nel nuovo gruppo.
    @Test
    fun parent_changeIsRefusedWhenTheNameIsTakenInTheNewGroup() = runTest {
        val casa = create("Casa")
        val auto = create("Auto")
        create("Altro", parentId = casa)
        val altroAuto = create("Altro", parentId = auto)
        assertEquals(SaveCategoryResult.NAME_DUPLICATE, repository.save(altroAuto, draft("Altro", parentId = casa)))
    }

    // RB-CAT-05, punto 1: con sottocategorie la cancellazione non è disponibile.
    @Test
    fun delete_isRefusedWhileThereAreSubcategories() = runTest {
        val casa = create("Casa")
        val bollette = create("Bollette", parentId = casa)
        assertEquals(1, category(casa).childCount)
        assertEquals(DeleteCategoryResult.HAS_CHILDREN, repository.delete(casa))
        assertEquals(DeleteCategoryResult.DELETED, repository.delete(bollette))
        assertEquals(DeleteCategoryResult.DELETED, repository.delete(casa))
        assertTrue(all().isEmpty())
    }

    // RB-CAT-05: "Bollette" ha 12 transazioni → scelgo "Casa" → le 12 passano a "Casa", "Bollette" sparisce, i saldi non cambiano.
    @Test
    fun delete_movesMovementsToTheChosenCategory_andBalancesDoNotChange() = runTest {
        val conto = wallet(balance = 100_000)
        val casa = create("Casa")
        val bollette = create("Bollette", parentId = casa)
        repeat(12) { movement(bollette, conto, amount = 1_000) }
        val balanceBefore = wallets.wallets(today).first().single().balance
        assertEquals(88_000L, balanceBefore)

        assertEquals(DeleteCategoryResult.NEEDS_TARGET, repository.delete(bollette))
        assertEquals(12, category(bollette).movementCount)

        assertEquals(DeleteCategoryResult.DELETED, repository.delete(bollette, moveTo = casa))
        assertTrue(all().none { it.id == bollette })
        assertEquals(12, category(casa).movementCount)
        assertEquals(balanceBefore, wallets.wallets(today).first().single().balance)
    }

    // RB-CAT-05: la destinazione deve essere un'altra categoria dello stesso tipo.
    @Test
    fun delete_refusesAWrongTarget() = runTest {
        val conto = wallet()
        val spesa = create("Spesa")
        val stipendio = create("Stipendio", INCOME)
        movement(spesa, conto)
        assertEquals(DeleteCategoryResult.TARGET_INVALID, repository.delete(spesa, moveTo = stipendio))
        assertEquals(DeleteCategoryResult.TARGET_INVALID, repository.delete(spesa, moveTo = spesa))
        assertEquals(DeleteCategoryResult.TARGET_INVALID, repository.delete(spesa, moveTo = 999))
        assertEquals(1, category(spesa).movementCount)
    }

    // RB-CAT-05: lo spostamento riguarda anche le transazioni dei portafogli archiviati.
    @Test
    fun delete_alsoMovesMovementsOfArchivedWallets() = runTest {
        val vecchio = wallet("Vecchio conto")
        val spesa = create("Spesa")
        val altro = create("Altro")
        movement(spesa, vecchio)
        assertTrue(wallets.archive(vecchio))
        assertEquals(DeleteCategoryResult.DELETED, repository.delete(spesa, moveTo = altro))
        assertEquals(1, category(altro).movementCount)
    }

    // RB-CAT-07: il primo colore non ancora usato da un'altra principale dello stesso tipo.
    @Test
    fun proposedColor_looksOnlyAtMainCategoriesOfTheSameType() = runTest {
        assertEquals(0, repository.proposedColor(EXPENSE))
        val casa = create("Casa", colorId = 0)
        create("Auto", colorId = 1)
        create("Bollette", parentId = casa, colorId = 2) // una sottocategoria non conta
        assertEquals(2, repository.proposedColor(EXPENSE))
        assertEquals(0, repository.proposedColor(INCOME))
    }

    // RB-CAT-07: cambiare il colore della madre non tocca le sottocategorie.
    @Test
    fun color_ofTheParentDoesNotTouchSubcategories() = runTest {
        val casa = create("Casa", colorId = 0)
        val bollette = create("Bollette", parentId = casa, colorId = 0)
        repository.save(casa, draft("Casa", colorId = 5))
        assertEquals(5, category(casa).colorId)
        assertEquals(0, category(bollette).colorId)
        assertFalse(category(bollette).isMain)
    }
}
