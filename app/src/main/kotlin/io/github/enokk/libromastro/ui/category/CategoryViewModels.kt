package io.github.enokk.libromastro.ui.category

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.enokk.libromastro.category.CATEGORY_NAME_MAX
import io.github.enokk.libromastro.category.Category
import io.github.enokk.libromastro.category.CategoryDraft
import io.github.enokk.libromastro.category.CategoryNode
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.category.DeleteCategoryResult
import io.github.enokk.libromastro.category.SaveCategoryResult
import io.github.enokk.libromastro.category.categoryTree
import io.github.enokk.libromastro.category.fullName
import io.github.enokk.libromastro.data.db.CategoryType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Ciò che mostra SCH-CAT-01: una lista per scheda. */
data class CategoryListState(
    val expenses: List<CategoryNode>,
    val incomes: List<CategoryNode>,
)

class CategoryListViewModel(repository: CategoryRepository) : ViewModel() {
    /** null finché i dati non sono stati letti. */
    val state: StateFlow<CategoryListState?> = repository.categories()
        .map { CategoryListState(categoryTree(it, CategoryType.EXPENSE), categoryTree(it, CategoryType.INCOME)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Una categoria su cui spostare le transazioni; [indented] = sottocategoria, mostrata sotto la sua madre. */
data class MoveTarget(val category: Category, val indented: Boolean)

/**
 * Stato del modulo SCH-CAT-03. [categoryId] null = nuova categoria, del tipo [initialType]
 * (quello della scheda da cui si crea).
 */
class CategoryFormViewModel(
    private val repository: CategoryRepository,
    private val categoryId: Long?,
    initialType: CategoryType,
    /** SCH-CAT-03: aperto dalla scelta della categoria di un movimento, il tipo non si cambia. */
    val typeFixed: Boolean = false,
) : ViewModel() {

    /** La categoria appena creata, per chi ha aperto il modulo da SCH-CAT-05. */
    var savedId by mutableStateOf<Long?>(null)
        private set

    var loaded by mutableStateOf(false)
        private set
    var closed by mutableStateOf(false)
        private set

    val isNew: Boolean get() = categoryId == null

    var name by mutableStateOf("")
        private set
    var nameError by mutableStateOf<SaveCategoryResult?>(null)
        private set
    var icon by mutableStateOf<String?>(null)
        private set
    var colorId by mutableStateOf(0)
        private set
    var type by mutableStateOf(initialType)
        private set
    var parentId by mutableStateOf<Long?>(null)
        private set

    /** RB-CAT-03: il tipo non si cambia se la categoria ha transazioni o sottocategorie. */
    var typeLocked by mutableStateOf(false)
        private set
    var childCount by mutableStateOf(0)
        private set
    var movementCount by mutableStateOf(0)
        private set

    private var all by mutableStateOf<List<Category>>(emptyList())
    private var savedType = initialType
    private var initial: CategoryDraft? = null

    /** RB-CAT-07: un colore scelto a mano non viene mai sostituito. */
    private var colorChosenByHand = false

    /** RB-CAT-02: una categoria con sottocategorie non può avere una madre. */
    val parentLocked: Boolean get() = childCount > 0

    /** Le madri possibili: le principali dello stesso tipo, esclusa quella in modifica, in ordine alfabetico. */
    val possibleParents: List<Category>
        get() = categoryTree(all, type).map { it.main }.filter { it.id != categoryId }

    val parentName: String? get() = parentId?.let { id -> all.find { it.id == id }?.name }

    /** RB-CAT-05: le altre categorie dello stesso tipo, su cui spostare le transazioni. */
    val moveTargets: List<MoveTarget>
        get() = categoryTree(all, savedType)
            .flatMap { node -> listOf(MoveTarget(node.main, indented = false)) + node.children.map { MoveTarget(it, indented = true) } }
            .filter { it.category.id != categoryId }

    init {
        viewModelScope.launch {
            all = repository.categories().first()
            val category = categoryId?.let { id -> all.find { it.id == id } }
            if (category == null) {
                colorId = repository.proposedColor(type)
            } else {
                name = category.name
                icon = category.icon
                colorId = category.colorId
                type = category.type
                savedType = category.type
                parentId = category.parentId
                typeLocked = category.typeLocked
                childCount = category.childCount
                movementCount = category.movementCount
            }
            initial = draft()
            loaded = true
        }
    }

    /** True se nel modulo c'è qualcosa di diverso da ciò che è salvato. */
    val isDirty: Boolean get() = loaded && draft() != initial

    fun onNameChange(value: String) {
        name = value.take(CATEGORY_NAME_MAX)
        nameError = null
    }

    /** Cambiando il tipo la madre si azzera (SCH-CAT-03). */
    fun onTypeChange(value: CategoryType) {
        if (typeLocked || typeFixed || value == type) return
        type = value
        parentId = null
        nameError = null
        proposeColorAgain()
    }

    fun onParentChange(value: Long?) {
        if (parentLocked) return
        parentId = value
        nameError = null
        val parent = value?.let { id -> all.find { it.id == id } }
        if (parent == null) proposeColorAgain() else if (followsProposal) colorId = parent.colorId
    }

    fun onIconAndColorChosen(newIcon: String?, newColorId: Int) {
        if (newColorId != colorId) colorChosenByHand = true
        icon = newIcon
        colorId = newColorId
    }

    /**
     * RB-CAT-07: solo in una categoria nuova, e finché il colore non è stato scelto a mano,
     * il colore segue la madre o torna a quello proposto.
     */
    private val followsProposal: Boolean get() = isNew && !colorChosenByHand

    private fun proposeColorAgain() {
        if (!followsProposal) return
        val forType = type
        viewModelScope.launch {
            val proposed = repository.proposedColor(forType)
            val before = draft()
            if (followsProposal && type == forType && parentId == null) {
                colorId = proposed
                // Il colore proposto non è una modifica dell'utente.
                if (before == initial) initial = draft()
            }
        }
    }

    fun save() = act {
        val result = repository.save(categoryId, draft())
        nameError = result.takeIf { it != SaveCategoryResult.SAVED }
        if (result == SaveCategoryResult.SAVED && isNew) savedId = repository.idOf(draft())
        result == SaveCategoryResult.SAVED
    }

    /** RB-CAT-05; [moveTo] è la categoria su cui spostare le transazioni, se ce ne sono. */
    fun delete(moveTo: Long? = null) = act {
        categoryId == null || repository.delete(categoryId, moveTo) == DeleteCategoryResult.DELETED
    }

    /** Esegue [action] e chiude il modulo se riesce; con un errore si resta nel modulo. */
    private fun act(action: suspend () -> Boolean) {
        viewModelScope.launch { if (action()) closed = true }
    }

    private fun draft() = CategoryDraft(name = name, type = type, parentId = parentId, icon = icon, colorId = colorId)
}
