package io.github.enokk.libromastro.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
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
    /** Il mese dell'elenco in cui sta la riga, come anno e mese del suo primo giorno. */
    @ColumnInfo(name = "month_key") val monthKey: String,
    /** Il portafoglio del movimento; per un trasferimento è l'origine. */
    @ColumnInfo(name = "wallet_name") val walletName: String,
    @ColumnInfo(name = "wallet_icon") val walletIcon: String?,
    @ColumnInfo(name = "wallet_color") val walletColor: Int,
    @ColumnInfo(name = "wallet_counts") val walletCounts: Boolean,
    /** Per un trasferimento: la destinazione. */
    @ColumnInfo(name = "to_name") val toName: String?,
    @ColumnInfo(name = "to_counts") val toCounts: Boolean?,
    /** RB-WAL-05, RB-TRF-10: il portafoglio, o uno dei due di un trasferimento, è archiviato. */
    val archived: Boolean,
)

/** Una riga per la ricerca (DF §14): il movimento con la sua nota, in cui pure si cerca. */
data class SearchRow(
    @Embedded val row: MovementRow,
    val note: String,
)

/** Il netto di un mese in una vista (RB-TRX-07, RB-TRF-04). */
data class MonthNetRow(
    @ColumnInfo(name = "month_key") val monthKey: String,
    val net: Long,
)

/*
 * RB-RMB-01: il giorno che decide mese e posizione di una riga. Per un rimborso arrivato è la
 * competenza; per ogni altro movimento, e per un rimborso ancora futuro, la data.
 */
private const val LIST_DAY = "(CASE WHEN m.type = 'REFUND' AND m.date <= :today THEN m.accrual_date ELSE m.date END)"

/*
 * RB-TRX-06: il mese di una riga, come anno e mese di calendario del suo primo giorno. [shift]
 * toglie (giorno d'inizio − 1) giorni: così il mese si ricava dalla data al momento della lettura
 * e cambiare il giorno d'inizio non riscrive nulla.
 */
private const val MONTH_KEY = "strftime('%Y-%m', $LIST_DAY * 86400, 'unixepoch', :shift)"

private const val ROW_COLUMNS = """
    m.id, m.type, m.amount, m.description, m.date, $MONTH_KEY AS month_key,
    c.name AS category_name, c.icon AS category_icon, c.color AS category_color, p.name AS parent_name,
    m.wallet_id, w.name AS wallet_name, w.icon AS wallet_icon, w.color AS wallet_color,
    w.counts_in_total AS wallet_counts, t.name AS to_name, t.counts_in_total AS to_counts,
    (w.archived OR COALESCE(t.archived, 0)) AS archived
"""

private const val ROW_JOINS = """
    FROM movements m
    JOIN wallets w ON w.id = m.wallet_id
    LEFT JOIN wallets t ON t.id = m.to_wallet_id
    LEFT JOIN categories c ON c.id = m.category_id
    LEFT JOIN categories p ON p.id = c.parent_id
"""

/** DF §5.3: per data dalla più recente; nello stesso giorno, dall'ultimo inserito. */
private const val ROW_ORDER = "ORDER BY $LIST_DAY DESC, m.created_at DESC, m.id DESC"

/** RB-TRX-05, RB-TRF-05: nella vista Totale, se almeno un portafoglio del movimento conta nel totale. */
private const val IN_TOTAL = "(w.counts_in_total OR (m.to_wallet_id IS NOT NULL AND t.counts_in_total))"

private const val OF_WALLET = "(m.wallet_id = :walletId OR m.to_wallet_id = :walletId)"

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
     * I mesi di un portafoglio con il loro netto (RB-TRX-07, RB-TRF-04): entrate − uscite + rimborsi,
     * più i trasferimenti ricevuti e meno quelli inviati; i movimenti futuri danno il mese ma non il netto.
     * Il netto si calcola nella base dati, senza leggere le righe (RQ-05).
     */
    @Query(
        """
        SELECT $MONTH_KEY AS month_key,
            SUM(CASE
                WHEN m.date > :today THEN 0
                WHEN m.type = 'TRANSFER' THEN (CASE WHEN m.to_wallet_id = :walletId THEN m.amount ELSE -m.amount END)
                WHEN m.type = 'EXPENSE' THEN -m.amount
                ELSE m.amount END) AS net
        FROM movements m
        WHERE $OF_WALLET
        GROUP BY month_key
        """,
    )
    fun observeWalletMonths(walletId: Long, today: Long, shift: String): Flow<List<MonthNetRow>>

    /*
     * I mesi della vista Totale con il loro netto. Un trasferimento conta zero se entrambi i
     * portafogli contano nel totale, in meno se conta solo l'origine, in più se conta solo la
     * destinazione (RB-TRF-03, RB-TRF-04).
     */
    @Query(
        """
        SELECT $MONTH_KEY AS month_key,
            SUM(CASE
                WHEN m.date > :today THEN 0
                WHEN m.type = 'TRANSFER' THEN (CASE
                    WHEN w.counts_in_total AND t.counts_in_total THEN 0
                    WHEN w.counts_in_total THEN -m.amount
                    ELSE m.amount END)
                WHEN m.type = 'EXPENSE' THEN -m.amount
                ELSE m.amount END) AS net
        FROM movements m
        JOIN wallets w ON w.id = m.wallet_id
        LEFT JOIN wallets t ON t.id = m.to_wallet_id
        WHERE $IN_TOTAL
        GROUP BY month_key
        """,
    )
    fun observeTotalMonths(today: Long, shift: String): Flow<List<MonthNetRow>>

    /** Le righe dei mesi aperti di un portafoglio (RB-TRX-05, RB-TRF-05): si leggono solo quelle (RQ-05). */
    @Query("SELECT $ROW_COLUMNS $ROW_JOINS WHERE $OF_WALLET AND $MONTH_KEY IN (:months) $ROW_ORDER")
    fun observeWalletRows(walletId: Long, today: Long, shift: String, months: List<String>): Flow<List<MovementRow>>

    /** Le righe dei mesi aperti della vista Totale. */
    @Query("SELECT $ROW_COLUMNS $ROW_JOINS WHERE $IN_TOTAL AND $MONTH_KEY IN (:months) $ROW_ORDER")
    fun observeTotalRows(today: Long, shift: String, months: List<String>): Flow<List<MovementRow>>

    /** RB-RIC-01, RB-RIC-05: tutti i movimenti di tutti i portafogli, per Data dalla più recente. */
    @Query("SELECT $ROW_COLUMNS, m.note AS note $ROW_JOINS ORDER BY m.date DESC, m.created_at DESC, m.id DESC")
    fun observeAllRows(today: Long, shift: String): Flow<List<SearchRow>>

    /** Il mese dell'elenco in cui sta un movimento. */
    @Query("SELECT $MONTH_KEY FROM movements m WHERE m.id = :id")
    suspend fun monthKeyOf(id: Long, today: Long, shift: String): String?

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
