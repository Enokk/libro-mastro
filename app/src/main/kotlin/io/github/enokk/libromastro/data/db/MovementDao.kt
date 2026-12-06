package io.github.enokk.libromastro.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

/** Una riga dell'elenco: il movimento con ciò che serve della sua categoria. */
data class MovementRow(
    val id: Long,
    val type: MovementType,
    val amount: Long,
    val description: String,
    val date: Long,
    @ColumnInfo(name = "category_name") val categoryName: String?,
    @ColumnInfo(name = "category_icon") val categoryIcon: String?,
    @ColumnInfo(name = "category_color") val categoryColor: Int?,
    @ColumnInfo(name = "parent_name") val parentName: String?,
    @ColumnInfo(name = "wallet_id") val walletId: Long,
    /** Per un trasferimento: i nomi di origine e destinazione. */
    @ColumnInfo(name = "from_name") val fromName: String?,
    @ColumnInfo(name = "to_name") val toName: String?,
)

/** Una descrizione già usata in un trasferimento, con la sua coppia di portafogli (RB-TRF-11). */
data class TransferUseRow(
    val description: String,
    @ColumnInfo(name = "wallet_id") val fromWalletId: Long,
    @ColumnInfo(name = "to_wallet_id") val toWalletId: Long,
)

/** Una descrizione già usata con una categoria (RB-TRX-09). */
data class DescriptionUseRow(
    val description: String,
    @ColumnInfo(name = "category_id") val categoryId: Long,
)

@Dao
interface MovementDao {
    @Insert
    suspend fun insert(movement: MovementEntity): Long

    @Update
    suspend fun update(movement: MovementEntity)

    @Query("DELETE FROM movements WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM movements WHERE id = :id")
    suspend fun getById(id: Long): MovementEntity?

    /*
     * Vista Portafoglio (RB-TRX-05, RB-TRF-05): i movimenti di un portafoglio, compresi i trasferimenti
     * in cui è origine o destinazione, per data dalla più recente e,
     * nello stesso giorno, dall'ultimo inserito (§5.3). Si leggono al più [limit] righe (RQ-05):
     * l'indice su portafoglio e data evita di scorrere tutta la tabella.
     */
    @Query(
        """
        SELECT m.id, m.type, m.amount, m.description, m.date,
            c.name AS category_name, c.icon AS category_icon, c.color AS category_color,
            p.name AS parent_name, m.wallet_id, f.name AS from_name, t.name AS to_name
        FROM movements m
        LEFT JOIN categories c ON c.id = m.category_id
        LEFT JOIN categories p ON p.id = c.parent_id
        LEFT JOIN wallets f ON f.id = m.wallet_id AND m.to_wallet_id IS NOT NULL
        LEFT JOIN wallets t ON t.id = m.to_wallet_id
        WHERE m.wallet_id = :walletId OR m.to_wallet_id = :walletId
        ORDER BY
            CASE WHEN m.type = 'REFUND' AND m.date <= :today THEN m.accrual_date ELSE m.date END DESC,
            m.created_at DESC, m.id DESC
        LIMIT :limit
        """,
    )
    fun observeForWallet(walletId: Long, today: Long, limit: Int): Flow<List<MovementRow>>

    /** RB-CAT-08: le categorie delle ultime transazioni inserite di un tipo, dalla più recente. */
    @Query(
        """
        SELECT category_id FROM movements
        WHERE type = :type AND category_id IS NOT NULL
        GROUP BY category_id
        ORDER BY MAX(created_at) DESC, MAX(id) DESC
        LIMIT :limit
        """,
    )
    suspend fun recentCategoryIds(type: MovementType, limit: Int): List<Long>

    /*
     * RB-TRX-09: le coppie descrizione · categoria delle transazioni di un tipo, senza ripetizioni
     * (due descrizioni sono uguali solo se scritte in modo identico), dalla più recente per
     * inserimento; esclusa la transazione in modifica.
     */
    @Query(
        """
        SELECT description, category_id FROM movements
        WHERE type IN (:type, :alsoType) AND description <> '' AND category_id IS NOT NULL AND id <> :excludeId
        GROUP BY description, category_id
        ORDER BY MAX(created_at) DESC, MAX(id) DESC
        """,
    )
    suspend fun descriptionUses(type: MovementType, alsoType: MovementType, excludeId: Long): List<DescriptionUseRow>

    /*
     * RB-TRF-11: le descrizioni degli altri trasferimenti con la loro coppia di portafogli, senza
     * ripetizioni, dalla più recente per inserimento; esclusi quelli che toccano un portafoglio archiviato.
     */
    @Query(
        """
        SELECT m.description, m.wallet_id, m.to_wallet_id FROM movements m
        WHERE m.type = 'TRANSFER' AND m.description <> '' AND m.to_wallet_id IS NOT NULL AND m.id <> :excludeId
            AND NOT EXISTS (
                SELECT 1 FROM wallets w WHERE w.archived AND (w.id = m.wallet_id OR w.id = m.to_wallet_id))
        GROUP BY m.description, m.wallet_id, m.to_wallet_id
        ORDER BY MAX(m.created_at) DESC, MAX(m.id) DESC
        """,
    )
    suspend fun transferUses(excludeId: Long): List<TransferUseRow>
}
