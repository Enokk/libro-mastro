package io.github.enokk.libromastro.category

import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.CategoryType.EXPENSE
import io.github.enokk.libromastro.data.db.CategoryType.INCOME
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryRulesTest {

    private var nextId = 1L

    private fun category(name: String, type: CategoryType = EXPENSE, parent: Category? = null) = Category(
        id = nextId++, name = name, type = type, parentId = parent?.id, icon = null, colorId = 0,
        movementCount = 0, childCount = 0,
    )

    // RB-CAT-06: "auto", "Casa", "È ora di cena", "Spesa".
    @Test
    fun order_isAlphabetical_ignoringCaseAndAccents() {
        val all = listOf(category("Spesa"), category("È ora di cena"), category("Casa"), category("auto"))
        assertEquals(listOf("auto", "Casa", "È ora di cena", "Spesa"), categoryTree(all, EXPENSE).map { it.main.name })
    }

    // RB-CAT-06: sotto ciascuna principale le sue sottocategorie, anch'esse in ordine; un tipo per volta.
    @Test
    fun tree_putsSubcategoriesUnderTheirParent_andKeepsTypesApart() {
        val casa = category("Casa")
        val auto = category("Auto")
        val stipendio = category("Stipendio", INCOME)
        val all = listOf(
            casa, auto, stipendio,
            category("Manutenzione", parent = casa), category("bollette", parent = casa), category("Benzina", parent = auto),
        )
        val tree = categoryTree(all, EXPENSE)
        assertEquals(listOf("Auto", "Casa"), tree.map { it.main.name })
        assertEquals(listOf("Benzina"), tree[0].children.map { it.name })
        assertEquals(listOf("bollette", "Manutenzione"), tree[1].children.map { it.name })
        assertEquals(listOf("Stipendio"), categoryTree(all, INCOME).map { it.main.name })
    }

    // RB-CAT-09: "Casa › Bollette".
    @Test
    fun fullName_ofASubcategoryIncludesTheParent() {
        val casa = category("Casa")
        val bollette = category("Bollette", parent = casa)
        val all = listOf(casa, bollette)
        assertEquals("Casa › Bollette", fullName(bollette, all))
        assertEquals("Casa", fullName(casa, all))
    }
}
