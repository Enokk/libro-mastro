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
     * Vista Portafoglio (RB-TRX-05): i movimenti di un portafoglio, per data dalla più recente e,
     * nello stesso giorno, dall'ultimo inserito (§5.3). Si leggono al più [limit] righe (RQ-05):
     * l'indice su portafoglio e data evita di scorrere tutta la tabella.
     */
    @Query(
        """
        SELECT m.id, m.type, m.amount, m.description, m.date,
            c.name AS category_name, c.icon AS category_icon, c.color AS category_color,
            p.name AS parent_name
        FROM movements m
        LEFT JOIN categories c ON c.id = m.category_id
        LEFT JOIN categories p ON p.id = c.parent_id
        WHERE m.wallet_id = :walletId
        ORDER BY m.date DESC, m.created_at DESC, m.id DESC
        LIMIT :limit
        """,
    )
    fun observeForWallet(walletId: Long, limit: Int): Flow<List<MovementRow>>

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
        WHERE type = :type AND description <> '' AND category_id IS NOT NULL AND id <> :excludeId
        GROUP BY description, category_id
        ORDER BY MAX(created_at) DESC, MAX(id) DESC
        """,
    )
    suspend fun descriptionUses(type: MovementType, excludeId: Long): List<DescriptionUseRow>
}
