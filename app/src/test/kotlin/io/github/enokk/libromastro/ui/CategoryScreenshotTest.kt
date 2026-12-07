package io.github.enokk.libromastro.ui

import android.os.Looper
import org.robolectric.Shadows.shadowOf
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.enokk.libromastro.category.Category
import io.github.enokk.libromastro.category.CategoryDraft
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.category.categoryTree
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.CategoryType.EXPENSE
import io.github.enokk.libromastro.data.db.CategoryType.INCOME
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementEntity
import io.github.enokk.libromastro.data.db.MovementType
import io.github.enokk.libromastro.ui.category.CategoryFormScreen
import io.github.enokk.libromastro.ui.category.CategoryFormViewModel
import io.github.enokk.libromastro.ui.category.CategoryListScreen
import io.github.enokk.libromastro.ui.category.CategoryListState
import io.github.enokk.libromastro.ui.manage.ManageScreen
import io.github.enokk.libromastro.ui.theme.LibroMastroTheme
import io.github.enokk.libromastro.wallet.WalletDraft
import io.github.enokk.libromastro.wallet.WalletRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LIGHT = "w412dp-h915dp-port-notnight-420dpi"
private const val DARK = "w412dp-h915dp-port-night-420dpi"

/** Schermate di controllo delle categorie (tappa B3) e comportamento del modulo. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = LIGHT)
class CategoryScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: LibroMastroDatabase
    private lateinit var repository: CategoryRepository

    @Before
    fun setUp() {
        db = LibroMastroDatabase.inMemory(ApplicationProvider.getApplicationContext())
        repository = CategoryRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @OptIn(ExperimentalRoborazziApi::class)
    private fun shot(name: String) = captureScreenRoboImage("build/schermate/$name.png")

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { LibroMastroTheme { content() } }
        compose.waitForIdle()
    }

    private fun save(name: String, type: CategoryType, icon: String?, color: Int, parent: String? = null): Long = runBlocking {
        val parentId = parent?.let { p -> repository.categories().first().first { it.name == p && it.type == type }.id }
        repository.save(null, CategoryDraft(name, type, parentId, icon, color))
        repository.categories().first().first { it.name == name && it.type == type && it.parentId == parentId }.id
    }

    /** Categorie d'esempio; "Bollette" ha anche due transazioni. */
    private fun sampleCategories(): List<Category> = runBlocking {
        save("Casa", EXPENSE, "home", 0)
        val bollette = save("Bollette", EXPENSE, "receipt_long", 0, parent = "Casa")
        save("Affitto e spese di condominio dell'appartamento", EXPENSE, "key", 0, parent = "Casa")
        save("Spesa", EXPENSE, "shopping_cart", 3)
        save("auto", EXPENSE, "directions_car", 6)
        save("Benzina", EXPENSE, "local_gas_station", 6, parent = "auto")
        save("È ora di cena", EXPENSE, null, 1)
        save("Stipendio", INCOME, "badge", 3)
        save("Regali", INCOME, null, 9)

        val wallets = WalletRepository(db)
        wallets.save(null, WalletDraft("Conto", null, 0, 0, true, ""))
        val conto = wallets.wallets(LocalDate.now()).first().single().id
        repeat(2) {
            db.movementDao().insert(
                MovementEntity(
                    type = MovementType.EXPENSE, amount = 100, description = "", note = "", date = 0,
                    accrualDate = null, walletId = conto, toWalletId = null, categoryId = bollette, createdAt = 0,
                ),
            )
        }
        repository.categories().first()
    }

    private fun showList(categories: List<Category>, type: CategoryType = EXPENSE) = show {
        CategoryListScreen(
            state = CategoryListState(categoryTree(categories, EXPENSE), categoryTree(categories, INCOME)),
            onBack = {}, onNewCategory = {}, onOpenCategory = {}, initialType = type,
        )
    }

    private fun showForm(categoryId: Long?, type: CategoryType = EXPENSE): CategoryFormViewModel {
        val viewModel = CategoryFormViewModel(repository, categoryId, type)
        show { CategoryFormScreen(viewModel, onClose = {}) }
        compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); viewModel.loaded }
        compose.waitForIdle()
        return viewModel
    }

    private fun editForm(name: String): CategoryFormViewModel = showForm(sampleCategories().first { it.name == name }.id)

    @Test
    fun manage_light() { show { ManageScreen("1.0.0", 1, {}, {}, {}) }; shot("gestione-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun manage_dark() { show { ManageScreen("1.0.0", 27, {}, {}, {}) }; shot("gestione-scuro") }

    @Test
    fun list_empty_light() { showList(emptyList()); shot("categorie-vuoto-chiaro") }

    @Test
    fun list_expenses_light() { showList(sampleCategories()); shot("categorie-uscite-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun list_expenses_dark() { showList(sampleCategories()); shot("categorie-uscite-scuro") }

    @Test
    fun list_incomes_light() { showList(sampleCategories(), INCOME); shot("categorie-entrate-chiaro") }

    @Test
    fun form_new_light() { showForm(null); shot("categoria-nuova-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun form_new_dark() { showForm(null); shot("categoria-nuova-scuro") }

    // Sottocategoria con transazioni: tipo bloccato, madre modificabile.
    @Test
    fun form_usedSubcategory_light() { editForm("Bollette"); shot("categoria-sottocategoria-usata-chiaro") }

    // Principale con sottocategorie: tipo e madre bloccati, Cancella non disponibile.
    @Test
    fun form_mainWithChildren_light() { editForm("Casa"); shot("categoria-con-sottocategorie-chiaro") }

    @Test @Config(qualifiers = DARK)
    fun form_mainWithChildren_dark() { editForm("Casa"); shot("categoria-con-sottocategorie-scuro") }

    @Test
    fun form_duplicateName_light() {
        sampleCategories()
        showForm(null)
        compose.onNodeWithText("Nome").performTextInput("spesa")
        compose.onNodeWithText("Salva").performClick()
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(hasText("Esiste già una categoria con questo nome")).fetchSemanticsNodes().isNotEmpty()
        }
        shot("categoria-nome-doppio-chiaro")
    }

    @Test
    fun form_parentChoice_light() {
        sampleCategories()
        val viewModel = showForm(null)
        compose.onNodeWithContentDescription("Categoria madre: Nessuna (categoria principale)").performClick()
        compose.waitForIdle()
        shot("categoria-scelta-madre-chiaro")
        // Il tocco su una riga sceglie e chiude il pannello; riaprendolo la scelta è evidenziata.
        compose.onNodeWithText("Casa").performClick()
        compose.waitForIdle()
        assertEquals("Casa", viewModel.parentName)
        compose.onNodeWithContentDescription("Categoria madre: Casa").performClick()
        compose.waitForIdle()
        shot("categoria-scelta-madre-scelta-chiaro")
    }

    @Test
    fun form_moveAndDelete_light() {
        editForm("Bollette")
        compose.onNodeWithText("Cancella").performScrollTo().performClick()
        compose.waitForIdle()
        shot("categoria-sposta-e-cancella-chiaro")
        // Finché non si sceglie una categoria non si può confermare; il tocco su una riga la sceglie.
        compose.onNodeWithText("Sposta e cancella").assertIsNotEnabled()
        compose.onNodeWithText("Spesa").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sposta e cancella").assertIsEnabled()
        shot("categoria-sposta-e-cancella-scelta-chiaro")
    }

    @Test
    fun form_deleteConfirm_light() {
        editForm("Spesa")
        compose.onNodeWithText("Cancella").performScrollTo().performClick()
        compose.waitForIdle()
        shot("categoria-conferma-cancella-chiaro")
    }

    private fun CategoryFormViewModel.settle(expectedColor: Int) {
        // Il colore proposto arriva dalla base dati: si lascia lavorare la coda principale finché arriva.
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            colorId == expectedColor
        }
    }

    // RB-CAT-07: una nuova sottocategoria nasce con il colore della madre; tornare a "Nessuna"
    // o cambiare tipo rimette il colore proposto.
    @Test
    fun newCategory_colorFollowsParentUntilChosenByHand() {
        val all = sampleCategories()
        val casa = all.first { it.name == "Casa" } // rossa (0)
        val auto = all.first { it.name == "auto" } // blu (6)
        val viewModel = showForm(null)
        // Uscite principali usano 0, 3, 6, 1 → proposto 2.
        assertEquals(2, viewModel.colorId)
        assertFalse(viewModel.isDirty)

        compose.runOnUiThread { viewModel.onParentChange(auto.id) }
        viewModel.settle(6)
        compose.runOnUiThread { viewModel.onParentChange(casa.id) }
        viewModel.settle(0)
        compose.runOnUiThread { viewModel.onParentChange(null) }
        viewModel.settle(2)

        // Cambiando tipo la madre si azzera e il colore è quello proposto per le entrate (3 e 9 usati → 0).
        compose.runOnUiThread { viewModel.onParentChange(auto.id) }
        viewModel.settle(6)
        compose.runOnUiThread { viewModel.onTypeChange(INCOME) }
        viewModel.settle(0)
        assertNull(viewModel.parentId)
    }

    // RB-CAT-07: in una nuova categoria scelgo a mano il blu e poi la madre "Casa", che è rossa → resta blu.
    @Test
    fun newCategory_colorChosenByHandIsNeverReplaced() {
        val casa = sampleCategories().first { it.name == "Casa" }
        val viewModel = showForm(null)
        compose.runOnUiThread {
            viewModel.onIconAndColorChosen(null, 6)
            viewModel.onParentChange(casa.id)
        }
        compose.waitForIdle()
        assertEquals(6, viewModel.colorId)
        compose.runOnUiThread { viewModel.onParentChange(null) }
        compose.waitForIdle()
        assertEquals(6, viewModel.colorId)
    }

    // RB-CAT-07: in modifica di una categoria già salvata, cambiare madre non cambia il colore.
    @Test
    fun savedCategory_keepsItsColorWhenTheParentChanges() {
        val all = sampleCategories()
        val auto = all.first { it.name == "auto" }
        val viewModel = showForm(all.first { it.name == "Bollette" }.id)
        compose.runOnUiThread { viewModel.onParentChange(auto.id) }
        compose.waitForIdle()
        assertEquals(0, viewModel.colorId)
        compose.runOnUiThread { viewModel.onParentChange(null) }
        compose.waitForIdle()
        assertEquals(0, viewModel.colorId)
    }

    // RB-CAT-02 / RB-CAT-03: i blocchi del modulo.
    @Test
    fun form_locksTypeAndParentWhenUsed() {
        val all = sampleCategories()
        val casa = showForm(all.first { it.name == "Casa" }.id)
        compose.runOnUiThread {
            casa.onTypeChange(INCOME)
            casa.onParentChange(all.first { it.name == "Spesa" }.id)
        }
        assertEquals(EXPENSE, casa.type)
        assertNull(casa.parentId)
        // Le madri possibili non comprendono la categoria stessa.
        assertFalse(casa.possibleParents.any { it.name == "Casa" })
    }
}
