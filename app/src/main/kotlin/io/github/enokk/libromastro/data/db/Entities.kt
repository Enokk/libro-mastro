package io.github.enokk.libromastro.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/*
 * Struttura dei dati di tutto il core, progettata alla tappa B2 per i quattro tipi di movimento
 * e per 10.000 movimenti (RQ-05): importi in centesimi interi (RB-GEN-01), date come giorni
 * dall'epoca, indici sulle colonne usate da saldi ed elenchi. Saldi, totale e netti non si
 * salvano mai: si calcolano dai movimenti (RB-GEN-03).
 */

/** Portafoglio (DF §3.2). */
@Entity(
    tableName = "wallets",
    indices = [Index(value = ["name_key"], unique = true)],
)
data class WalletEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Nome in minuscolo: rende unico il nome senza distinguere maiuscole e minuscole (RB-WAL-01). */
    @ColumnInfo(name = "name_key") val nameKey: String,
    /** Chiave dell'icona nella raccolta; null = iniziali (RB-WAL-03). */
    val icon: String?,
    /** Identificativo del colore nella raccolta. */
    val color: Int,
    /** In centesimi, può essere negativo (RB-WAL-07). */
    @ColumnInfo(name = "initial_balance") val initialBalance: Long,
    @ColumnInfo(name = "counts_in_total") val countsInTotal: Boolean,
    val note: String,
    val archived: Boolean,
    /** Ordine scelto dall'utente tra gli attivi (RB-WAL-04). */
    val position: Int,
)

enum class CategoryType { EXPENSE, INCOME }

/** Categoria (DF §4.2). Le schermate arrivano alla tappa B3. */
@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["parent_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index(value = ["type", "parent_id", "name_key"]), Index(value = ["parent_id"])],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "name_key") val nameKey: String,
    val type: CategoryType,
    /** null = categoria principale; altrimenti la madre (RB-CAT-02). */
    @ColumnInfo(name = "parent_id") val parentId: Long?,
    val icon: String?,
    val color: Int,
)

enum class MovementType { EXPENSE, INCOME, REFUND, TRANSFER }

/**
 * Movimento: uscita, entrata, rimborso o trasferimento, in un dato solo (D-TRF-01, D-RMB-01).
 * Le schermate arrivano dalla tappa B4.
 */
@Entity(
    tableName = "movements",
    foreignKeys = [
        ForeignKey(
            entity = WalletEntity::class,
            parentColumns = ["id"],
            childColumns = ["wallet_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = WalletEntity::class,
            parentColumns = ["id"],
            childColumns = ["to_wallet_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["wallet_id", "date"]),
        Index(value = ["to_wallet_id", "date"]),
        Index(value = ["category_id"]),
        Index(value = ["date"]),
    ],
)
data class MovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: MovementType,
    /** In centesimi, sempre positivo (RB-GEN-02). */
    val amount: Long,
    val description: String,
    val note: String,
    /** Giorno dall'epoca. Decide saldo e totale (RB-GEN-03). */
    val date: Long,
    /** Competenza, solo per i rimborsi: decide mese e netto (RB-RMB-01). */
    @ColumnInfo(name = "accrual_date") val accrualDate: Long?,
    /** Portafoglio del movimento; per un trasferimento è l'origine. */
    @ColumnInfo(name = "wallet_id") val walletId: Long,
    /** Destinazione, solo per i trasferimenti. */
    @ColumnInfo(name = "to_wallet_id") val toWalletId: Long?,
    /** Categoria; assente per i trasferimenti. */
    @ColumnInfo(name = "category_id") val categoryId: Long?,
    /** Momento del primo inserimento, in millisecondi: ordine nello stesso giorno (§5.2). */
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
