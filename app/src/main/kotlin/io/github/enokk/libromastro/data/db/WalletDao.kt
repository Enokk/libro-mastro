package io.github.enokk.libromastro.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

/** Un portafoglio con il saldo calcolato dalla base dati. */
data class WalletWithBalance(
    @Embedded val wallet: WalletEntity,
    val balance: Long,
    @ColumnInfo(name = "has_movements") val hasMovements: Boolean,
)

@Dao
interface WalletDao {

    /*
     * RB-GEN-03: saldo = saldo iniziale + entrate + rimborsi − uscite + trasferimenti ricevuti
     * − trasferimenti inviati, contando i movimenti con data fino a oggi compreso.
     * "Ha movimenti" conta anche quelli futuri (RB-WAL-06).
     */
    @Query(
        """
        SELECT w.*,
            w.initial_balance
            + COALESCE((
                SELECT SUM(CASE WHEN m.type IN ('INCOME', 'REFUND') THEN m.amount ELSE -m.amount END)
                FROM movements m WHERE m.wallet_id = w.id AND m.date <= :today), 0)
            + COALESCE((
                SELECT SUM(m.amount)
                FROM movements m WHERE m.to_wallet_id = w.id AND m.date <= :today), 0)
            AS balance,
            EXISTS(SELECT 1 FROM movements m WHERE m.wallet_id = w.id OR m.to_wallet_id = w.id)
            AS has_movements
        FROM wallets w
        ORDER BY w.position, w.id
        """,
    )
    fun observeWithBalances(today: Long): Flow<List<WalletWithBalance>>

    @Query("SELECT * FROM wallets WHERE id = :id")
    suspend fun getById(id: Long): WalletEntity?

    @Query("SELECT id FROM wallets WHERE name_key = :nameKey")
    suspend fun findIdByNameKey(nameKey: String): Long?

    @Query("SELECT color FROM wallets")
    suspend fun usedColors(): List<Int>

    @Query("SELECT COALESCE(MAX(position), -1) FROM wallets")
    suspend fun maxPosition(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM movements WHERE wallet_id = :id OR to_wallet_id = :id)")
    suspend fun hasMovements(id: Long): Boolean

    @Insert
    suspend fun insert(wallet: WalletEntity): Long

    @Update
    suspend fun update(wallet: WalletEntity)

    @Query("UPDATE wallets SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    @Query("UPDATE wallets SET archived = :archived, position = :position WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, position: Int)

    @Query("DELETE FROM wallets WHERE id = :id")
    suspend fun deleteById(id: Long)
}
