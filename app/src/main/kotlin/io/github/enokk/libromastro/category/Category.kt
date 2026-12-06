package io.github.enokk.libromastro.category

import io.github.enokk.libromastro.data.db.CategoryType
import java.text.Collator
import java.util.Locale

/** Categoria come la vedono le schermate (DF §4.2), con quanto è usata. */
data class Category(
    val id: Long,
    val name: String,
    val type: CategoryType,
    /** null = categoria principale. */
    val parentId: Long?,
    val icon: String?,
    val colorId: Int,
    val movementCount: Int,
    val childCount: Int,
) {
    val isMain: Boolean get() = parentId == null

    /** RB-CAT-03: usata = ha transazioni o sottocategorie. */
    val typeLocked: Boolean get() = movementCount > 0 || childCount > 0
}

/** I dati che si inseriscono nel modulo (SCH-CAT-03). */
data class CategoryDraft(
    val name: String,
    val type: CategoryType,
    val parentId: Long?,
    val icon: String?,
    val colorId: Int,
)

const val CATEGORY_NAME_MAX = 40

/** Una categoria principale con le sue sottocategorie, già in ordine. */
data class CategoryNode(val main: Category, val children: List<Category>)

private val ITALIAN_COLLATOR: Collator =
    Collator.getInstance(Locale.ITALIAN).apply { strength = Collator.PRIMARY }

private val BY_NAME: Comparator<Category> = compareBy(ITALIAN_COLLATOR) { it.name }

/**
 * RB-CAT-06: le categorie di un tipo in ordine alfabetico, senza distinguere maiuscole,
 * minuscole e accenti; sotto ogni principale le sue sottocategorie.
 */
fun categoryTree(categories: List<Category>, type: CategoryType): List<CategoryNode> {
    val ofType = categories.filter { it.type == type }
    val children = ofType.filter { !it.isMain }.groupBy { it.parentId }
    return ofType.filter { it.isMain }.sortedWith(BY_NAME).map { main ->
        CategoryNode(main, children[main.id].orEmpty().sortedWith(BY_NAME))
    }
}

/** RB-CAT-09: fuori dall'elenco ad albero una sottocategoria è scritta "Madre › Sottocategoria". */
fun fullName(category: Category, all: List<Category>): String {
    val parent = category.parentId?.let { id -> all.find { it.id == id } } ?: return category.name
    return "${parent.name} › ${category.name}"
}
