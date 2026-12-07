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
    /** Manca il portafoglio (per un trasferimento: l'origine), o è archiviato (RB-TRX-03, RB-TRF-01). */
    WALLET_INVALID,
    /** Trasferimento: manca la destinazione, è archiviata o è uguale all'origine (RB-TRF-01). */
    TO_WALLET_INVALID,
    /** RB-WAL-05, RB-TRF-10: il movimento tocca un portafoglio archiviato. */
    READ_ONLY,
}

data class SavedMovement(val result: SaveMovementResult, val id: Long? = null)

/** Tutte le operazioni sui movimenti, con le regole RB-TRX, RB-TRF e RB-RMB del documento funzionale. */
class MovementRepository(private val db: LibroMastroDatabase) {
    private val dao = db.movementDao()

    /** I mesi che hanno movimenti in una vista, con il netto di ciascuno (RB-TRX-06, RB-TRX-07). */
    fun monthSummaries(view: MovementView, today: LocalDate, startDay: Int): Flow<List<MonthSummary>> {
        val rows = when (view) {
            is MovementView.OfWallet -> dao.observeWalletMonths(view.walletId, today.toEpochDay(), shift(startDay))
            MovementView.Total -> dao.observeTotalMonths(today.toEpochDay(), shift(startDay))
        }
        return rows.map { list -> list.map { MonthSummary(monthStartFromKey(it.monthKey, startDay), it.net) } }
    }

    /** Le righe dei mesi indicati (quelli aperti), nell'ordine dell'elenco. */
    fun monthMovements(
        view: MovementView, today: LocalDate, startDay: Int, months: Set<LocalDate>,
    ): Flow<List<MovementItem>> {
        val keys = months.map(::monthKey)
        val rows = when (view) {
            is MovementView.OfWallet -> dao.observeWalletRows(view.walletId, today.toEpochDay(), shift(startDay), keys)
            MovementView.Total -> dao.observeTotalRows(today.toEpochDay(), shift(startDay), keys)
        }
        return rows.map { list -> list.map { it.toItem(view, today, startDay) } }
    }

    /**
     * DF §14: tutti i movimenti, pronti per la ricerca. Le righe sono quelle della vista Totale (RB-RIC-06);
     * un trasferimento qui non ha segno, perché si guardano tutti i portafogli insieme.
     */
    fun searchEntries(today: LocalDate, startDay: Int): Flow<List<SearchEntry>> =
        dao.observeAllRows(today.toEpochDay(), shift(startDay)).map { list ->
            list.map { found ->
                val item = found.row.toItem(MovementView.Total, today, startDay)
                searchEntry(if (item.isTransfer) item.copy(sign = AmountSign.NONE) else item, found.note)
            }
        }

    /** Il mese dell'elenco in cui sta un movimento (per un rimborso: RB-RMB-01); null se non esiste più. */
    suspend fun monthOf(id: Long, today: LocalDate, startDay: Int): LocalDate? =
        dao.monthKeyOf(id, today.toEpochDay(), shift(startDay))?.let { monthStartFromKey(it, startDay) }

    private fun shift(startDay: Int) = "-${startDay - 1} days"

    suspend fun get(id: Long): Movement? {
        val entity = dao.getById(id) ?: return null
        return Movement(
            id = entity.id,
            type = entity.type,
            amount = entity.amount,
            description = entity.description,
            categoryId = entity.categoryId,
            walletId = entity.walletId,
            toWalletId = entity.toWalletId,
            date = LocalDate.ofEpochDay(entity.date),
            accrualDate = entity.accrualDate?.let(LocalDate::ofEpochDay),
            note = entity.note,
            readOnly = touchesArchivedWallet(entity),
        )
    }

    /** RB-WAL-05, RB-TRF-10: basta che uno dei portafogli del movimento sia archiviato. */
    private suspend fun touchesArchivedWallet(entity: MovementEntity): Boolean =
        listOfNotNull(entity.walletId, entity.toWalletId).any { db.walletDao().getById(it)?.archived == true }

    /** RB-TRX-09: da dove pescano i suggerimenti di una transazione di [type]. */
    suspend fun descriptionUses(type: CategoryType, excludeId: Long?): List<DescriptionUse> =
        type.toMovementType().let { dao.descriptionUses(it, it, excludeId ?: -1) }.map { DescriptionUse(it.description, it.categoryId) }

    /** RB-RMB-06: i suggerimenti di un rimborso pescano dalle uscite e dagli altri rimborsi insieme. */
    suspend fun refundDescriptionUses(excludeId: Long?): List<DescriptionUse> =
        dao.descriptionUses(MovementType.EXPENSE, MovementType.REFUND, excludeId ?: -1)
            .map { DescriptionUse(it.description, it.categoryId) }

    /** RB-TRF-11: da dove pescano i suggerimenti di un trasferimento. */
    suspend fun transferUses(excludeId: Long?): List<TransferUse> =
        dao.transferUses(excludeId ?: -1).map { TransferUse(it.description, it.fromWalletId, it.toWalletId) }

    /**
     * Crea ([id] null) o modifica un movimento dopo i controlli di RB-TRX-01…03 e RB-TRF-01.
     * Il tipo può cambiare (RB-TRF-09); il momento di inserimento resta quello del primo
     * salvataggio (§5.2).
     */
    suspend fun save(id: Long?, draft: MovementDraft, now: Long = System.currentTimeMillis()): SavedMovement =
        db.withWriteTransaction {
            val existing = id?.let { dao.getById(it) }
            if (existing != null && touchesArchivedWallet(existing)) {
                return@withWriteTransaction SavedMovement(SaveMovementResult.READ_ONLY)
            }
            val amount = draft.amount
            if (amount == null || !isValidAmount(amount)) {
                return@withWriteTransaction SavedMovement(SaveMovementResult.AMOUNT_INVALID)
            }

            var categoryId: Long? = null
            var toWalletId: Long? = null
            when (draft.type) {
                MovementType.EXPENSE, MovementType.INCOME, MovementType.REFUND -> {
                    // RB-RMB-02: il rimborso ha una categoria di uscita.
                    val expected = if (draft.type == MovementType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                    val category = draft.categoryId?.let { db.categoryDao().getById(it) }
                    if (category == null || category.type != expected) {
                        return@withWriteTransaction SavedMovement(SaveMovementResult.CATEGORY_INVALID)
                    }
                    categoryId = category.id
                }
                MovementType.TRANSFER -> Unit
            }

            val wallet = draft.walletId?.let { db.walletDao().getById(it) }
            if (wallet == null || wallet.archived) {
                return@withWriteTransaction SavedMovement(SaveMovementResult.WALLET_INVALID)
            }
            if (draft.type == MovementType.TRANSFER) {
                val destination = draft.toWalletId?.let { db.walletDao().getById(it) }
                if (destination == null || destination.archived || destination.id == wallet.id) {
                    return@withWriteTransaction SavedMovement(SaveMovementResult.TO_WALLET_INVALID)
                }
                toWalletId = destination.id
            }

            val description = cleanDescription(draft.description).take(MOVEMENT_DESCRIPTION_MAX)
            val note = draft.note.take(MOVEMENT_NOTE_MAX)
            // RB-RMB-03: la competenza esiste solo per i rimborsi, ed è obbligatoria.
            val accrual = if (draft.type == MovementType.REFUND) (draft.accrualDate ?: draft.date).toEpochDay() else null
            val savedId = if (existing == null) {
                dao.insert(
                    MovementEntity(
                        type = draft.type, amount = amount, description = description, note = note,
                        date = draft.date.toEpochDay(), accrualDate = accrual, walletId = wallet.id,
                        toWalletId = toWalletId, categoryId = categoryId, createdAt = now,
                    ),
                )
            } else {
                dao.update(
                    existing.copy(
                        type = draft.type, amount = amount, description = description, note = note,
                        date = draft.date.toEpochDay(), accrualDate = accrual, walletId = wallet.id,
                        toWalletId = toWalletId, categoryId = categoryId,
                    ),
                )
                existing.id
            }
            SavedMovement(SaveMovementResult.SAVED, savedId)
        }

    /** Cancellazione definitiva (D-TRX-10); non vale per i movimenti che toccano un portafoglio archiviato. */
    suspend fun delete(id: Long): Boolean = db.withWriteTransaction {
        val existing = dao.getById(id) ?: return@withWriteTransaction true
        if (touchesArchivedWallet(existing)) return@withWriteTransaction false
        dao.deleteById(id)
        true
    }
}

private fun CategoryType.toMovementType() =
    if (this == CategoryType.EXPENSE) MovementType.EXPENSE else MovementType.INCOME

/** La vista decide segno e titolo di un trasferimento (RB-TRF-06). */
private fun MovementRow.toItem(view: MovementView, today: LocalDate, startDay: Int): MovementItem {
    val day = LocalDate.ofEpochDay(date)
    val name = categoryName.orEmpty()
    val transfer = type == MovementType.TRANSFER
    val isOrigin = view is MovementView.OfWallet && walletId == view.walletId
    val sign = when {
        !transfer -> if (type == MovementType.EXPENSE) AmountSign.MINUS else AmountSign.PLUS
        view is MovementView.OfWallet -> if (isOrigin) AmountSign.MINUS else AmountSign.PLUS
        // Vista Totale: senza segno se contano entrambi, "−" se conta solo l'origine, "+" se solo la destinazione.
        walletCounts && toCounts == true -> AmountSign.NONE
        walletCounts -> AmountSign.MINUS
        else -> AmountSign.PLUS
    }
    return MovementItem(
        id = id,
        type = type,
        amount = amount,
        description = description,
        date = day,
        categoryName = if (parentName == null) name else "$parentName › $name",
        categoryOwnName = name,
        categoryIcon = categoryIcon,
        categoryColorId = categoryColor ?: 0,
        otherWalletName = if (!transfer || view !is MovementView.OfWallet) null else if (isOrigin) toName else walletName,
        sign = sign,
        month = monthStartFromKey(monthKey, startDay),
        walletName = walletName,
        walletIcon = walletIcon,
        walletColorId = walletColor,
        toWalletName = toName,
        future = day.isAfter(today),
        archived = archived,
    )
}
