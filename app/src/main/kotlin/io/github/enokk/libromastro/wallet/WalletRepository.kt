package io.github.enokk.libromastro.wallet

import androidx.room3.withWriteTransaction
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.data.db.WalletEntity
import io.github.enokk.libromastro.data.db.WalletWithBalance
import io.github.enokk.libromastro.ui.catalog.ColorCatalog
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class SaveWalletResult { SAVED, NAME_EMPTY, NAME_DUPLICATE }

/** Tutte le operazioni sui portafogli, con le regole RB-WAL del documento funzionale. */
class WalletRepository(private val db: LibroMastroDatabase) {
    private val dao = db.walletDao()

    /** Tutti i portafogli con il saldo a [today] (RB-GEN-03), nell'ordine scelto dall'utente. */
    fun wallets(today: LocalDate): Flow<List<Wallet>> =
        dao.observeWithBalances(today.toEpochDay()).map { rows -> rows.map { it.toWallet() } }

    /** RB-WAL-09. */
    suspend fun proposedColor(): Int = proposeColor(ColorCatalog.ids, dao.usedColors())

    /**
     * Crea ([id] null) o modifica un portafoglio, dopo i controlli sul nome (RB-WAL-01).
     * Un portafoglio nuovo va in fondo agli attivi (RB-WAL-04). Il saldo iniziale di un
     * portafoglio archiviato non cambia (RF-WAL-02).
     */
    suspend fun save(id: Long?, draft: WalletDraft): SaveWalletResult = db.withWriteTransaction {
        val name = cleanName(draft.name)
        val key = nameKey(draft.name)
        if (name.isEmpty()) return@withWriteTransaction SaveWalletResult.NAME_EMPTY
        val sameName = dao.findIdByNameKey(key)
        if (sameName != null && sameName != id) return@withWriteTransaction SaveWalletResult.NAME_DUPLICATE

        val existing = id?.let { dao.getById(it) }
        if (existing == null) {
            dao.insert(
                WalletEntity(
                    name = name,
                    nameKey = key,
                    icon = draft.icon,
                    color = draft.colorId,
                    initialBalance = draft.initialBalance,
                    countsInTotal = draft.countsInTotal,
                    note = draft.note,
                    archived = false,
                    position = dao.maxPosition() + 1,
                ),
            )
        } else {
            dao.update(
                existing.copy(
                    name = name,
                    nameKey = key,
                    icon = draft.icon,
                    color = draft.colorId,
                    initialBalance = if (existing.archived) existing.initialBalance else draft.initialBalance,
                    countsInTotal = draft.countsInTotal,
                    note = draft.note,
                ),
            )
        }
        SaveWalletResult.SAVED
    }

    /** RB-WAL-05: si archivia solo un portafoglio attivo che ha almeno un movimento. */
    suspend fun archive(id: Long): Boolean = db.withWriteTransaction {
        val wallet = dao.getById(id) ?: return@withWriteTransaction false
        if (wallet.archived || !dao.hasMovements(id)) return@withWriteTransaction false
        dao.setArchived(id, archived = true, position = wallet.position)
        true
    }

    /** RB-WAL-04: un portafoglio riattivato va in fondo agli attivi. */
    suspend fun reactivate(id: Long): Boolean = db.withWriteTransaction {
        val wallet = dao.getById(id) ?: return@withWriteTransaction false
        if (!wallet.archived) return@withWriteTransaction false
        dao.setArchived(id, archived = false, position = dao.maxPosition() + 1)
        true
    }

    /** RB-WAL-06: si cancella solo un portafoglio senza alcun movimento, nemmeno futuro. */
    suspend fun delete(id: Long): Boolean = db.withWriteTransaction {
        if (dao.hasMovements(id)) return@withWriteTransaction false
        dao.deleteById(id)
        true
    }

    /** RB-WAL-04: salva subito il nuovo ordine degli attivi. */
    suspend fun reorder(activeIdsInOrder: List<Long>) = db.withWriteTransaction {
        activeIdsInOrder.forEachIndexed { index, id -> dao.setPosition(id, index) }
    }
}

private fun WalletWithBalance.toWallet() = Wallet(
    id = wallet.id,
    name = wallet.name,
    icon = wallet.icon,
    colorId = wallet.color,
    initialBalance = wallet.initialBalance,
    countsInTotal = wallet.countsInTotal,
    note = wallet.note,
    archived = wallet.archived,
    balance = balance,
    hasMovements = hasMovements,
)
