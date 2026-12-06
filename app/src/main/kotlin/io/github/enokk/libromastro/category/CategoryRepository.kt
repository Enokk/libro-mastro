package io.github.enokk.libromastro.category

import androidx.room3.withWriteTransaction
import io.github.enokk.libromastro.data.db.CategoryEntity
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.CategoryWithUse
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.ui.catalog.ColorCatalog
import io.github.enokk.libromastro.wallet.cleanName
import io.github.enokk.libromastro.wallet.nameKey
import io.github.enokk.libromastro.wallet.proposeColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class SaveCategoryResult {
    SAVED,
    NAME_EMPTY,
    NAME_DUPLICATE,
    /** RB-CAT-03: il tipo di una categoria usata non si cambia. */
    TYPE_LOCKED,
    /** RB-CAT-02: la madre non è una principale dello stesso tipo, o la categoria ha sottocategorie. */
    PARENT_INVALID,
}

enum class DeleteCategoryResult {
    DELETED,
    /** RB-CAT-05, punto 1. */
    HAS_CHILDREN,
    /** RB-CAT-05, punto 3: ha transazioni e serve la categoria su cui spostarle. */
    NEEDS_TARGET,
    /** La categoria di destinazione non esiste, è la stessa o è di un altro tipo. */
    TARGET_INVALID,
}

/** Tutte le operazioni sulle categorie, con le regole RB-CAT del documento funzionale. */
class CategoryRepository(private val db: LibroMastroDatabase) {
    private val dao = db.categoryDao()

    fun categories(): Flow<List<Category>> = dao.observeWithUse().map { rows -> rows.map { it.toCategory() } }

    /** RB-CAT-07: il primo colore non ancora usato da un'altra principale dello stesso tipo. */
    suspend fun proposedColor(type: CategoryType): Int = proposeColor(ColorCatalog.ids, dao.mainColors(type))

    /** La categoria salvata con i dati di [draft]: serve a chi l'ha appena creata (SCH-CAT-05). */
    suspend fun idOf(draft: CategoryDraft): Long? = dao.findIdByName(draft.type, draft.parentId, nameKey(draft.name))

    /** Crea ([id] null) o modifica una categoria dopo i controlli di RB-CAT-01…04. */
    suspend fun save(id: Long?, draft: CategoryDraft): SaveCategoryResult = db.withWriteTransaction {
        val name = cleanName(draft.name)
        val key = nameKey(draft.name)
        if (name.isEmpty()) return@withWriteTransaction SaveCategoryResult.NAME_EMPTY

        val existing = id?.let { dao.getById(it) }
        val children = if (existing == null) 0 else dao.countChildren(existing.id)

        if (existing != null && existing.type != draft.type &&
            (children > 0 || dao.countMovements(existing.id) > 0)
        ) {
            return@withWriteTransaction SaveCategoryResult.TYPE_LOCKED
        }

        if (draft.parentId != null) {
            val parent = dao.getById(draft.parentId)
            val valid = parent != null && parent.parentId == null && parent.type == draft.type &&
                parent.id != existing?.id && children == 0
            if (!valid) return@withWriteTransaction SaveCategoryResult.PARENT_INVALID
        }

        val sameName = dao.findIdByName(draft.type, draft.parentId, key)
        if (sameName != null && sameName != existing?.id) return@withWriteTransaction SaveCategoryResult.NAME_DUPLICATE

        if (existing == null) {
            dao.insert(
                CategoryEntity(
                    name = name, nameKey = key, type = draft.type, parentId = draft.parentId,
                    icon = draft.icon, color = draft.colorId,
                ),
            )
        } else {
            dao.update(
                existing.copy(
                    name = name, nameKey = key, type = draft.type, parentId = draft.parentId,
                    icon = draft.icon, color = draft.colorId,
                ),
            )
        }
        SaveCategoryResult.SAVED
    }

    /**
     * RB-CAT-05. Senza transazioni cancella; con transazioni serve [moveTo], un'altra categoria
     * dello stesso tipo: le transazioni passano tutte a quella (anche quelle dei portafogli
     * archiviati) e i saldi non cambiano.
     */
    suspend fun delete(id: Long, moveTo: Long? = null): DeleteCategoryResult = db.withWriteTransaction {
        val category = dao.getById(id) ?: return@withWriteTransaction DeleteCategoryResult.DELETED
        if (dao.countChildren(id) > 0) return@withWriteTransaction DeleteCategoryResult.HAS_CHILDREN
        if (dao.countMovements(id) > 0) {
            if (moveTo == null) return@withWriteTransaction DeleteCategoryResult.NEEDS_TARGET
            val target = dao.getById(moveTo)
            if (target == null || target.id == id || target.type != category.type) {
                return@withWriteTransaction DeleteCategoryResult.TARGET_INVALID
            }
            dao.moveMovements(fromId = id, toId = moveTo)
        }
        dao.deleteById(id)
        DeleteCategoryResult.DELETED
    }
}

private fun CategoryWithUse.toCategory() = Category(
    id = category.id,
    name = category.name,
    type = category.type,
    parentId = category.parentId,
    icon = category.icon,
    colorId = category.color,
    movementCount = movementCount,
    childCount = childCount,
)
