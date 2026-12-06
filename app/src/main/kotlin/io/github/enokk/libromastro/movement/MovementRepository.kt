package io.github.enokk.libromastro.movement

import androidx.room3.withWriteTransaction
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.MovementEntity
import io.github.enokk.libromastro.data.db.MovementRow
import io.github.enokk.libromastro.data.db.MovementType
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class SaveMovementResult {
    SAVED,
    /** RB-TRX-01. */
    AMOUNT_INVALID,
    /** Manca la categoria, o non è del tipo scelto come verso (RB-TRX-02). */
    CATEGORY_INVALID,
    /** Manca il portafoglio, o è archiviato (RB-TRX-03). */
    WALLET_INVALID,
    /** RB-WAL-05: la transazione sta su un portafoglio archiviato. */
    READ_ONLY,
}

data class SavedMovement(val result: SaveMovementResult, val id: Long? = null)

const val RECENT_CATEGORIES_MAX = 5

/** Tutte le operazioni sulle transazioni, con le regole RB-TRX del documento funzionale. */
class MovementRepository(private val db: LibroMastroDatabase) {
    private val dao = db.movementDao()

    /** I primi [limit] movimenti di un portafoglio, nell'ordine dell'elenco. */
    fun walletMovements(walletId: Long, today: LocalDate, limit: Int): Flow<List<MovementItem>> =
        dao.observeForWallet(walletId, limit).map { rows -> rows.map { it.toItem(today) } }

    suspend fun get(id: Long): Movement? {
        val entity = dao.getById(id) ?: return null
        val wallet = db.walletDao().getById(entity.walletId)
        return Movement(
            id = entity.id,
            type = entity.type,
            amount = entity.amount,
            description = entity.description,
            categoryId = entity.categoryId,
            walletId = entity.walletId,
            date = LocalDate.ofEpochDay(entity.date),
            note = entity.note,
            readOnly = wallet?.archived == true,
        )
    }

    /** RB-CAT-08. I rimborsi non contano: [type] è solo uscita o entrata. */
    suspend fun recentCategoryIds(type: CategoryType): List<Long> =
        dao.recentCategoryIds(type.toMovementType(), RECENT_CATEGORIES_MAX)

    /** RB-TRX-09: da dove pescano i suggerimenti di una transazione di [type]. */
    suspend fun descriptionUses(type: CategoryType, excludeId: Long?): List<DescriptionUse> =
        dao.descriptionUses(type.toMovementType(), excludeId ?: -1).map { DescriptionUse(it.description, it.categoryId) }

    /**
     * Crea ([id] null) o modifica una transazione dopo i controlli di RB-TRX-01…03.
     * Il momento di inserimento resta quello del primo salvataggio (§5.2).
     */
    suspend fun save(id: Long?, draft: MovementDraft, now: Long = System.currentTimeMillis()): SavedMovement =
        db.withWriteTransaction {
            val existing = id?.let { dao.getById(it) }
            if (existing != null && db.walletDao().getById(existing.walletId)?.archived == true) {
                return@withWriteTransaction SavedMovement(SaveMovementResult.READ_ONLY)
            }
            val amount = draft.amount
            if (amount == null || !isValidAmount(amount)) {
                return@withWriteTransaction SavedMovement(SaveMovementResult.AMOUNT_INVALID)
            }
            val categoryType = when (draft.type) {
                MovementType.EXPENSE -> CategoryType.EXPENSE
                MovementType.INCOME -> CategoryType.INCOME
                // Rimborsi e trasferimenti arrivano con le tappe B5 e B6.
                else -> return@withWriteTransaction SavedMovement(SaveMovementResult.CATEGORY_INVALID)
            }
            val category = draft.categoryId?.let { db.categoryDao().getById(it) }
            if (category == null || category.type != categoryType) {
                return@withWriteTransaction SavedMovement(SaveMovementResult.CATEGORY_INVALID)
            }
            val wallet = draft.walletId?.let { db.walletDao().getById(it) }
            if (wallet == null || wallet.archived) {
                return@withWriteTransaction SavedMovement(SaveMovementResult.WALLET_INVALID)
            }

            val description = cleanDescription(draft.description).take(MOVEMENT_DESCRIPTION_MAX)
            val note = draft.note.take(MOVEMENT_NOTE_MAX)
            val savedId = if (existing == null) {
                dao.insert(
                    MovementEntity(
                        type = draft.type, amount = amount, description = description, note = note,
                        date = draft.date.toEpochDay(), accrualDate = null, walletId = wallet.id,
                        toWalletId = null, categoryId = category.id, createdAt = now,
                    ),
                )
            } else {
                dao.update(
                    existing.copy(
                        type = draft.type, amount = amount, description = description, note = note,
                        date = draft.date.toEpochDay(), accrualDate = null, walletId = wallet.id,
                        toWalletId = null, categoryId = category.id,
                    ),
                )
                existing.id
            }
            SavedMovement(SaveMovementResult.SAVED, savedId)
        }

    /** Cancellazione definitiva (D-TRX-10); non vale per le transazioni di un portafoglio archiviato. */
    suspend fun delete(id: Long): Boolean = db.withWriteTransaction {
        val existing = dao.getById(id) ?: return@withWriteTransaction true
        if (db.walletDao().getById(existing.walletId)?.archived == true) return@withWriteTransaction false
        dao.deleteById(id)
        true
    }
}

private fun CategoryType.toMovementType() =
    if (this == CategoryType.EXPENSE) MovementType.EXPENSE else MovementType.INCOME

private fun MovementRow.toItem(today: LocalDate): MovementItem {
    val day = LocalDate.ofEpochDay(date)
    val name = categoryName.orEmpty()
    return MovementItem(
        id = id,
        type = type,
        amount = amount,
        description = description,
        date = day,
        categoryName = if (parentName == null) name else "$parentName › $name",
        categoryIcon = categoryIcon,
        categoryColorId = categoryColor ?: 0,
        future = day.isAfter(today),
    )
}
